"""Release the frozen AIROOM worker using Cloudflare version/deployment endpoints."""
import hashlib
import json
import os
import re
import sys
import sqlite3
import tarfile
import time
import uuid
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import HTTPRedirectHandler, Request, build_opener

ROOT = Path(__file__).resolve().parent
CANDIDATE = os.environ["GITHUB_SHA"]
PRODUCTION = "teach-room"
MODULE_HASHES = {
    "worker-v1.5.mjs": "9823364a878d9a4bf6eebf45e716c6ec927afa92b6d87887505675947250328b",
    "teach-room-legacy.mjs": "26bd0d85328cf1444e53baec363c29cbc32f61dae6ee7cdde3aa0fe1c7419546",
}
UUID = re.compile(r"[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
WORKER_NAME = re.compile(r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
RECEIPT_DIR = Path(os.environ.get("RUNNER_TEMP", ".")) / "airoom"


class ReleaseError(Exception):
    """A release precondition or subsequent verification failed."""


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


HTTP = build_opener(NoRedirect())


def require(condition, message):
    if not condition:
        raise ReleaseError(message)


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def canonical(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":")).encode()


def api_json(url, destination, headers=None, data=None):
    request = Request(url, headers=headers or {}, data=data)
    try:
        with HTTP.open(request, timeout=12) as response:
            result = json.load(response)
        require(isinstance(result, dict), f"{destination}: expected a JSON object")
        return result
    except HTTPError as error:
        codes = []
        try:
            codes = [e["code"] for e in json.loads(error.read(8192)).get("errors", [])
                     if type(e.get("code")) is int]
        except (AttributeError, TypeError, ValueError):
            pass
        raise ReleaseError(f"{destination}: HTTP {error.code}; API codes {codes}") from None
    except (URLError, TimeoutError, ValueError):
        raise ReleaseError(f"{destination}: connection or response failed; inspect state before retry") from None


def identifier(value):
    require(isinstance(value, str) and UUID.fullmatch(value), "Cloudflare returned an invalid version or deployment ID")
    return value


class Worker:
    def __init__(self, name, account, token):
        require(bool(WORKER_NAME.fullmatch(name)), "Invalid Worker name")
        self.name = name
        self.origin = f"https://api.cloudflare.com/client/v4/accounts/{account}/workers/scripts/{name}"
        self.token = token

    def call(self, path, data=None, media=None):
        headers = {"Authorization": "Bearer " + self.token, "Accept": "application/json"}
        if data is not None:
            headers["Content-Type"] = media or "application/json"
            if not media:
                data = canonical(data)
        result = api_json(self.origin + path, self.name + path.split("?")[0], headers, data)
        require(result.get("success") is True, "Cloudflare API did not confirm success")
        return result["result"]

    def active(self):
        deployment = self.call("/deployments")["deployments"][0]
        versions = deployment["versions"]
        require(len(versions) == 1 and versions[0]["percentage"] == 100,
                "Existing traffic is split; this workflow only changes a confirmed 100% deployment")
        return {"deployment": identifier(deployment["id"]),
                "version": identifier(versions[0]["version_id"])}

    def latest(self):
        return identifier(self.call("/versions")["items"][0]["id"])

    def config(self, version):
        row = self.call("/versions/" + identifier(version))
        require(row["id"] == version, "Cloudflare returned a different version")
        resources = row["resources"]
        return {"bindings": sorted(resources["bindings"], key=lambda b: b["name"]),
                "runtime": resources["script_runtime"]}

    def routing_settings(self):
        return {"settings": self.call("/script-settings"), "subdomain": self.call("/subdomain")}

    def deploy(self, version, expected, message):
        require(self.active() == expected, "Active deployment changed; stopped before traffic change")
        result = self.call("/deployments", {
            "strategy": "percentage",
            "versions": [{"version_id": identifier(version), "percentage": 100}],
            "annotations": {"workers/message": message},
        })
        active = self.active()
        require(active == {"deployment": identifier(result["id"]), "version": version},
                "Cloudflare did not confirm the requested traffic state")
        print(f"{self.name} active version: {active['version']}")


def frozen_modules():
    with tarfile.open(ROOT / "80f1bee-stage-workers.tar.gz", "r:gz") as archive:
        require(archive.getnames() == list(MODULE_HASHES), "Frozen archive modules changed")
        modules = {}
        for name, expected in MODULE_HASHES.items():
            member = archive.getmember(name)
            require(member.isfile() and 0 < member.size < 8_000_000, "Invalid frozen archive member")
            data = archive.extractfile(member).read()
            require(sha256(data) == expected, "Frozen module hash mismatch: " + name)
            modules[name] = data
    return modules


def multipart(metadata, modules):
    # Same named multipart parts as the previous verified AIROOM rollout.
    boundary = uuid.uuid4().hex
    parts = [f'--{boundary}\r\nContent-Disposition: form-data; name="metadata"\r\n'
             'Content-Type: application/json\r\n\r\n'.encode() + canonical(metadata) + b"\r\n"]
    for name, content in modules.items():
        header = (f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"; filename="{name}"\r\n'
                  "Content-Type: application/javascript+module\r\n\r\n")
        parts.append(header.encode() + content + b"\r\n")
    parts.append(f"--{boundary}--\r\n".encode())
    return b"".join(parts), "multipart/form-data; boundary=" + boundary


def compat(config):
    runtime = config["runtime"]
    date = runtime["compatibility_date"][:10]
    require(re.fullmatch(r"\d{4}-\d{2}-\d{2}", date), "Cloudflare compatibility date is missing")
    return date, runtime.get("compatibility_flags") or []


def d1_id(binding):
    return identifier(binding.get("id") or binding.get("database_id"))


def config_hash(config):
    return sha256(canonical(config))


def upload(worker, base, config, modules, job):
    require(worker.active() == base and worker.latest() == base["version"],
            "Active version and latest upload differ; cannot safely inherit bindings")
    settings = worker.call("/settings")
    runtime = config["runtime"]
    require(not settings.get("assets") and not any(b["type"] == "assets" for b in config["bindings"]),
            "Existing Worker assets need a separate release procedure")
    require(all(e.get("type") == "worker" for e in (runtime.get("exports") or {}).values()),
            "Existing non-Worker exports need a separate release procedure")
    date, flags = compat(config)
    metadata = {
        "main_module": "worker-v1.5.mjs",
        "annotations": {"workers/commit_sha": CANDIDATE, "workers/message": f"AIROOM 1.6 {job}"},
        "bindings": [{"type": "inherit", "name": row["name"]} for row in config["bindings"]],
        "compatibility_date": date,
        "compatibility_flags": flags,
    }
    for key in ("limits", "usage_model"):
        if runtime.get(key) is not None:
            metadata[key] = runtime[key]
    for key in ("cache_options", "placement", "observability"):
        if settings.get(key) is not None:
            metadata[key] = settings[key]
    data, media = multipart(metadata, modules)
    require(worker.active() == base and worker.latest() == base["version"],
            "Worker changed while preparing upload")
    version = identifier(worker.call("/versions?bindings_inherit=strict", data, media)["id"])
    require(config_hash(worker.config(version)) == config_hash(config),
            "Uploaded runtime or bindings differ from the active version")
    require(worker.active() == base and worker.latest() == version,
            "Unexpected traffic or draft change after version upload")
    print(f"{worker.name} uploaded version: {version}")
    return version


def isolation_setup(prod_config, test_config, worker, account, token):
    require(worker.name != PRODUCTION, "Isolation must use a different existing Worker")
    require(compat(test_config) == compat(prod_config), "Isolation compatibility date or flags differ from production")
    prod_db = {d1_id(b) for b in prod_config["bindings"] if b["type"] == "d1"}
    test = {b["name"]: b for b in test_config["bindings"]}
    require(test.get("DB", {}).get("type") == "d1" and prod_db and d1_id(test["DB"]) not in prod_db,
            "Isolation must bind its own D1 database as DB")
    require(test.get("ROOM_TOKEN", {}).get("type") == "secret_text", "Isolation needs its own ROOM_TOKEN")
    require(all(b["type"] in {"d1", "plain_text", "json", "secret_text"} and
                (b["type"] != "d1" or b["name"] == "DB") and
                not b["name"].endswith("_API_KEY") and not b["name"].startswith("AIROOM_R8")
                for b in test.values()), "Isolation must have no model keys, r8, or other resource bindings")
    origin = os.getenv("AIROOM_ISOLATION_URL", "").rstrip("/")
    require(re.fullmatch(r"https://" + re.escape(worker.name) + r"\.[a-z0-9-]{1,63}\.workers\.dev", origin),
            "Set AIROOM_ISOLATION_URL to the isolated Worker's workers.dev origin")
    require(worker.call("/subdomain").get("enabled") is True, "The isolated workers.dev route is unavailable")
    # Account subdomain lookups can be unavailable to a per-Worker Editor.
    # When available, also validate the host's account component.
    headers = {"Authorization": "Bearer " + token}
    url = f"https://api.cloudflare.com/client/v4/accounts/{account}/workers/subdomain"
    try:
        subdomain = api_json(url, "Account subdomain", headers).get("result", {}).get("subdomain")
    except ReleaseError as exc:
        if "HTTP 403" not in str(exc):
            raise
    else:
        require(subdomain and origin == f"https://{worker.name}.{subdomain}.workers.dev",
                "Isolation URL does not match the Cloudflare account's workers.dev subdomain")
    room_token = os.getenv("AIROOM_ISOLATION_ROOM_TOKEN", "")
    require(re.fullmatch(r"[\x21-\x7e]{1,512}", room_token), "Set the isolated ROOM_TOKEN GitHub Secret")
    return origin, room_token


def smoke(origin, room_token):
    from playwright.sync_api import sync_playwright
    try:
        with sync_playwright() as p:
            browser = p.chromium.launch(channel="chrome")
            page = browser.new_page(viewport={"width": 412, "height": 915})
            def navigate(path):
                res = page.goto(origin+path, wait_until="domcontentloaded", timeout=20000)
                ray = res.headers.get("cf-ray","unknown") if res else "unknown"
                require(res and res.ok and page.url.startswith(origin+"/"), f"Stage {path}: HTTP {res.status if res else 'unknown'} Ray {ray}")
                print("Verified",origin+path)
            navigate("/")
            navigate("/studio/")
            page.locator("#sentence").wait_for(state="attached")
            def browser_json(url, description, headers=None, data=None):
                result = page.evaluate("""async ({url,headers,body})=>{
                    const r=await fetch(url,{method:body?'POST':'GET',headers,body,redirect:'error'});
                    return {ok:r.ok,status:r.status,ray:r.headers.get('cf-ray'),value:r.ok?await r.json():null};
                }""",{"url":url,"headers":headers or {},"body":data.decode() if data else None})
                require(result["ok"], f"{description}: HTTP {result['status']} Ray {result['ray']}")
                return result["value"]
            check_search(origin,room_token,browser_json)
            panel=page.locator("#developerPanel")
            panel.locator(":scope > summary").click()
            page.get_by_text("雲端工作室",exact=True).click()
            page.locator("#cloudCode").fill(room_token)
            page.get_by_role("button",name="連線",exact=True).click()
            page.get_by_text(re.compile("雲端已連線")).first.wait_for()
            require("Claude 研究未啟用" in page.locator("#cloudState").text_content(),"Incorrect stage provider status")
            require(page.locator("#geminiSettings").count()==0,"Legacy Gemini settings still present")
            for name in ["風暴籠罩","風暴壟罩"]:
                req={"id":str(uuid.uuid4()),"expires":int(time.time()*1000)+1700000,"text":name+" 2D以內","realm":"tw","league":"巫影密會","noAI":True}
                reply=browser_json(origin+"/api/studio/resolve","Stage item lookup",{"Content-Type":"application/json"},canonical(req))
                args=reply.get("reply",{}).get("args",{})
                require(args.get("item",{}).get("name")=="風暴籠罩" and args.get("price",{}).get("max")==2 and reply["inference"]["requests"]==0,"Stage name lookup failed")
            payload={"fields":{"equipment":"風暴壟罩"},"realm":"tw","league":"巫影密會","persist":False}
            fields=browser_json(origin+"/api/studio/classify","Stage classified lookup",{"Content-Type":"application/json"},canonical(payload))
            require(fields["reply"]["args"]["item"]["name"]=="風暴籠罩" and fields["inference"]["requests"]==0,"Classified typo lookup failed")
            req={"id":str(uuid.uuid4()),"expires":int(time.time()*1000)+1700000,"text":"戒指 待確認黑話八九","realm":"tw","league":"巫影密會","autoResearch":True,"noAI":False}
            unknown=browser_json(origin+"/api/studio/resolve","Stage local fallback",{"Content-Type":"application/json"},canonical(req))
            require(unknown["status"]=="needs_input" and unknown["inference"]["requests"]==0 and "Gemini" not in str(unknown),"Local fallback failed")
            print("Stage verified exact name, typo, classified lookup and Claude-disabled local clarification.")
            panel.locator(":scope > summary").click()
            values={"#sentence":"失落同心", **{"#classified [name="+key+"]":value for key,value in
                    {"equipment":"火袍","implicit":"力量20%","stat":" 血100 ","status":"6L 未複製"}.items()}}
            for selector,value in values.items(): page.locator(selector).fill(value)
            def drafts():
                for selector,value in values.items():
                    require(page.locator(selector).input_value()==value,"Changed draft: "+selector)
            page.locator("#submit").click()
            page.locator("#newSearch").wait_for()
            drafts()
            page.locator("#newSearch").click()
            drafts()
            with page.expect_response(lambda r:r.url==origin+"/api/studio/classify" and r.request.method=="POST") as res:
                page.locator("#classified [type=submit]").click()
            require(res.value.ok,"Stage classified request failed")
            page.wait_for_function("!document.querySelector('#classified [type=submit]').disabled")
            drafts()
            print("Five drafts preserved after quick search, reset, classified response and render.")
    except Exception as error:
        raise ReleaseError(str(error)) from None

def check_search(origin, room_token, api_json):
    state = api_json(origin + "/api/studio/status", "Isolated AIROOM status")
    require(state.get("studioBuild") == "1.7.1" and state.get("claudeConfigured") is False
            and state.get("gptConfigured") is False, "Isolated v1.6 must report both paid providers disabled")

    def search(text):
        headers = {"Authorization": "Bearer " + room_token, "Content-Type": "application/json",
                   "X-Nonce": str(uuid.uuid4()), "X-Time": str(int(time.time()))}
        task = {"id": str(uuid.uuid4()), "text": text, "realm": "tw", "league": "巫影密會",
                "expires": int(time.time() * 1000) + 1_700_000, "noAI": True}
        result = api_json(origin + "/api/studio/app_resolve", "Isolated free search", headers, canonical(task))
        inference = result.get("inference", {})
        require(inference.get("requests") == 0 and inference.get("costUsd") == 0,
                "Isolated search did not confirm zero paid use")
        return result

    found = search("戒指、80血 35總抗 17混抗，2D以內")
    args = found.get("reply", {}).get("args", {})
    require(found.get("status") == "local" and found["reply"]["action"] == "trade_search"
            and args.get("category") == "accessory.ring"
            and args.get("price") == {"currency": "divine", "max": 2}
            and args.get("stats") == [
                {"id": "pseudo.pseudo_total_life", "min": 80, "max": None},
                {"id": "pseudo.pseudo_total_resistance", "min": 35, "max": None},
                {"id": "pseudo.pseudo_total_chaos_resistance", "min": 17, "max": None},
            ], "Isolated compound search produced different trade conditions")
    unknown = search("戒指 盈餘生命90")
    require(unknown.get("reply", {}).get("action") == "clarify",
            "Isolated unknown condition did not request clarification")
    print("Workers acceptance: v1.6, local compound search, clarification, 0 paid requests.")


def backup_isolated_database(account, token, config):
    database = d1_id(next(b for b in config["bindings"] if b["name"]=="DB"))
    base_url = f"https://api.cloudflare.com/client/v4/accounts/{account}/d1/database/{database}"
    bookmark = api_json(base_url+"/time_travel/bookmark","Stage D1 recovery point",{"Authorization":"Bearer "+token})["result"]["bookmark"]
    require(isinstance(bookmark,str) and re.fullmatch(r"[A-Za-z0-9_:.\-]{1,256}",bookmark), "Invalid stage recovery point")
    with open(os.environ["GITHUB_STEP_SUMMARY"],"a") as summary:
        summary.write(f"Stage D1 recovery bookmark before deployment: `{bookmark}`\n")
    endpoint = base_url+"/export"
    headers = {"Authorization": "Bearer " + token, "Content-Type": "application/json"}
    payload = {"output_format": "polling"}
    for _ in range(45):
        result = api_json(endpoint, "Stage D1 export", headers, canonical(payload))["result"]
        if result.get("status") == "complete":
            url = result["result"]["signed_url"]
            require(url.startswith("https://"), "Invalid D1 export URL")
            with HTTP.open(url, timeout=30) as response:
                dump = response.read()
            with sqlite3.connect(":memory:") as db:
                db.executescript(dump.decode())
                require(db.execute("PRAGMA integrity_check").fetchone()==("ok",), "D1 restore check failed")
            RECEIPT_DIR.mkdir(parents=True, exist_ok=True)
            (RECEIPT_DIR / "stage-backup.sql").write_bytes(dump)
            (RECEIPT_DIR / "stage-backup.sha256").write_text(sha256(dump)+"  stage-backup.sql\n")
            return
        require(result.get("status")!="error" and result.get("at_bookmark"), "D1 export failed")
        payload["current_bookmark"]=result["at_bookmark"]
        time.sleep(1)
    raise ReleaseError("D1 export timed out")


def stage(prod, account, token, modules):
    require(os.getenv("FREE_CONFIRMED") == "true", "Confirm the isolation account uses Workers Free before staging")
    prod_routing = prod.routing_settings()
    require(prod_routing["subdomain"].get("previews_enabled") is False,
            "Production version previews are enabled or unconfirmed; this workflow does not change them")
    base = prod.active()
    require(os.getenv("AIROOM_ISOLATION_WORKER") == "teach-room-stage", "Unexpected staging Worker")
    prod_config = prod.config(base["version"])
    stage_worker = Worker(os.getenv("AIROOM_ISOLATION_WORKER", ""), account, token)
    stage_base = stage_worker.active()
    stage_config = stage_worker.config(stage_base["version"])
    origin, room_token = isolation_setup(prod_config, stage_config, stage_worker, account, token)
    if os.getenv("BACKUP_ONLY")=="1":
        backup_isolated_database(account, token, stage_config)
        return "Isolated database backup restored and checked locally."
    backup=RECEIPT_DIR / "stage-backup.sql"
    require(backup.is_file() and (RECEIPT_DIR / "stage-backup.sha256").read_text().split()[0]==sha256(backup.read_bytes()), "Missing verified stage backup")
    prior = "57498ab8-f191-41f9-9df6-c58e2b482f0d"
    if stage_worker.latest()==prior and stage_worker.config(prior)==stage_config:
        stage_version=prior
    else:
        stage_version = upload(stage_worker, stage_base, stage_config, modules, "isolated acceptance")
    try:
        stage_worker.deploy(stage_version, stage_base, "AIROOM 1.6 isolated acceptance")
        smoke(origin, room_token)
    except (ReleaseError, KeyError, TypeError, ValueError):
        active = stage_worker.active()
        if active["version"] == stage_version:
            stage_worker.deploy(stage_base["version"], active, "AIROOM 1.6 restore isolated baseline after failure")
        raise
    require(prod.routing_settings() == prod_routing, "Production routing or Worker settings changed during acceptance")
    model = next((b.get("text") for b in prod_config["bindings"] if b["name"]=="ANTHROPIC_MODEL"), None)
    receipt = {"candidate": CANDIDATE, "modules": MODULE_HASHES, "operation": "isolated-only",
               "isolated_version": stage_version, "url": origin + "/studio/", "model": model,
               "paid_requests": 0, "run_id": os.environ["GITHUB_RUN_ID"]}
    RECEIPT_DIR.mkdir(parents=True, exist_ok=True)
    (RECEIPT_DIR / "stage.json").write_text(json.dumps(receipt, indent=2) + "\n")
    return f"Isolated stage passed: {origin}/studio/. Production model binding: {model}."


def apply_production(prod, account, operation):
    require(os.getenv("CONFIRMED") == "true", "Confirm production traffic changes before continuing")
    receipt = json.loads((RECEIPT_DIR / "stage.json").read_text())
    require(receipt["operation"] == "stage" and receipt["candidate"] == CANDIDATE
            and receipt["run_id"] == os.environ["STAGE_RUN_ID"] and receipt["modules"] == MODULE_HASHES
            and receipt["production"] == prod.name and receipt["target_hash"] == sha256(account.encode())
            and receipt["free_confirmed"] is True and receipt["free_checks_passed"] is True
            and receipt["paid_requests"] == 0, "Invalid or incompatible stage acceptance receipt")
    baseline = receipt["production_baseline"]
    version = identifier(receipt["production_candidate"])
    require(all(config_hash(prod.config(v)) == receipt["config_hash"] for v in (baseline["version"], version)),
            "Production runtime or bindings differ from stage")
    require(config_hash(prod.routing_settings()) == receipt["routing_hash"],
            "Production routing or Worker settings differ from stage")
    current = prod.active()
    if operation == "promote":
        require(current == baseline and prod.latest() == version, "Active or latest production version changed after stage")
        prod.deploy(version, current, "AIROOM 1.6 promote accepted 096319a")
        return f"Promoted {version}. Rollback stage Run ID: {receipt['run_id']}."
    require(current["version"] == version, "Different version already serves production; rollback stopped")
    prod.deploy(baseline["version"], current, "AIROOM 1.6 rollback to prior version")
    return f"Rolled back to {baseline['version']}. D1 and resource bindings preserved."


def main():
    operation = os.environ["OPERATION"]
    require(operation == "stage", "This review branch only accepts isolated staging")
    account = os.getenv("CLOUDFLARE_ACCOUNT_ID", "")
    token = os.getenv("CLOUDFLARE_API_TOKEN", "")
    require(re.fullmatch(r"[a-f0-9]{32}", account) and re.fullmatch(r"[A-Za-z0-9_-]{30,150}", token),
            "Set CLOUDFLARE_ACCOUNT_ID and CLOUDFLARE_API_TOKEN in repository secrets")
    prod = Worker(PRODUCTION, account, token)
    modules = frozen_modules()
    result = stage(prod, account, token, modules) if operation == "stage" else apply_production(prod, account, operation)
    print(result)
    summary = os.getenv("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as output:
            output.write(result + "\n")


if __name__ == "__main__":
    try:
        main()
    except (ReleaseError, KeyError, IndexError, TypeError, OSError, ValueError, tarfile.TarError) as error:
        # Never echo a malformed response, a secret, or arbitrary receipt text.
        print(str(error) if isinstance(error, ReleaseError) else "Release inputs or response structure were invalid.", file=sys.stderr)
        raise SystemExit(1)
