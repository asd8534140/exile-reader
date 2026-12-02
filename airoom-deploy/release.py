"""Release the frozen AIROOM worker using Cloudflare version/deployment endpoints."""
import hashlib
import json
import os
import re
import sys
import tarfile
import time
import uuid
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import HTTPRedirectHandler, Request, build_opener

ROOT = Path(__file__).resolve().parent
CANDIDATE = "9911244ed6d092ceae89baf0156f6f6f5ed43963"
BUILD = "1.7.1"
LIVE_BASELINE = "8ba5ed74-4f80-4623-88e2-8ba9988f6ad0"
PRODUCTION = "teach-room"
MODULE_HASHES = {
    "worker-v1.5.mjs": os.environ.get("AIROOM_WORKER_SHA256", ""),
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
    with tarfile.open(os.environ["AIROOM_BUNDLE"], "r:gz") as archive:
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


def gemini_bound(config):
    return any(binding["name"] == "GEMINI_API_KEY" and binding["type"] in ("secret_text", "plain_text")
               for binding in config["bindings"])


def expected_latest(worker, base):
    if worker.name != PRODUCTION:
        return base["version"]
    require(base["version"] == LIVE_BASELINE, "Unexpected active production version")
    return LIVE_BASELINE


def upload(worker, base, config, modules, job):
    latest = expected_latest(worker, base)
    require(worker.active() == base and worker.latest() == latest,
            "Unexpected production draft or new activity; stopped before binding inheritance")
    settings = worker.call("/settings")
    runtime = config["runtime"]
    require(not settings.get("assets") and not any(b["type"] == "assets" for b in config["bindings"]),
            "Existing Worker assets need a separate release procedure")
    require(all(e.get("type") == "worker" for e in (runtime.get("exports") or {}).values()),
            "Existing non-Worker exports need a separate release procedure")
    date, flags = compat(config)
    metadata = {
        "main_module": "worker-v1.5.mjs",
        "annotations": {"workers/commit_sha": CANDIDATE, "workers/message": f"AIROOM 1.7.1 {job}"},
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
    require(worker.active() == base and worker.latest() == latest,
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
    state = api_json(origin + "/api/studio/status", "Isolated AIROOM status")
    require(state.get("studioBuild") == BUILD and state.get("claudeConfigured") is False
            and state.get("gptConfigured") is False and state.get("geminiConfigured") is False,
            "Isolated v1.7.1 must report all external providers disabled")

    def request(operation, task):
        headers = {"Authorization": "Bearer " + room_token, "Content-Type": "application/json",
                   "X-Nonce": str(uuid.uuid4()), "X-Time": str(int(time.time()))}
        result = api_json(origin + "/api/studio/app_" + operation, "Isolated free " + operation,
                          headers, canonical({**task, "noAI": True}))
        inference = result.get("inference", {})
        require(inference.get("requests") == 0 and inference.get("costUsd") == 0,
                "Isolated request did not confirm zero paid use")
        return result

    def search(text):
        return request("resolve", {"id": str(uuid.uuid4()), "text": text, "realm": "tw", "league": "巫影密會",
                                   "expires": int(time.time() * 1000) + 1_700_000})

    found = search("3D內100血40總抗20混抗戒指")
    args = found.get("reply", {}).get("args", {})
    require(found.get("status") == "local" and found["reply"]["action"] == "trade_search"
            and args.get("category") == "accessory.ring"
            and args.get("price") == {"currency": "divine", "max": 3}
            and args.get("stats") == [
                {"id": "pseudo.pseudo_total_life", "min": 100, "max": None},
                {"id": "pseudo.pseudo_total_resistance", "min": 40, "max": None},
                {"id": "pseudo.pseudo_total_chaos_resistance", "min": 20, "max": None},
            ], "Isolated compound search produced different trade conditions")
    elemental = search("生命80 混抗20 全抗70 紫晶戒指")
    args = elemental.get("reply", {}).get("args", {})
    require(elemental.get("status") == "local" and args.get("item", {}).get("type") == "紫晶戒指"
            and {r["id"]: r["min"] for r in args["stats"]} == {
                "pseudo.pseudo_total_life": 80, "pseudo.pseudo_total_chaos_resistance": 20,
                "pseudo.pseudo_total_elemental_resistance": 70},
            "Isolated elemental-resistance search produced different trade conditions")
    for text, base in (("+1幽魂的魔符", "食腐蟲后魔符"), ("+1藍球的魔符", "反芻鳥魔符")):
        talisman = search(text)
        require(talisman.get("status") == "local" and talisman["reply"]["action"] == "trade_search"
                and talisman["reply"]["args"].get("item") == {"type": base},
                "Verified talisman failed local parsing")
    stat = "explicit.stat_1200678966"
    bow = search("250趴 箭袋弓")
    require(bow.get("status") == "local" and not bow.get("trace", {}).get("unknown")
            and bow["reply"]["args"]["item"].get("name") == "鰥寡之托" and bow["reply"]["args"]["stats"] == [
        {"id": stat, "min": 250, "max": None}], "Isolated Widowhail lower bound changed")
    pending = search("245、箭袋弓")
    require(pending.get("status") == "needs_input", "Isolated Widowhail unit question did not open")
    task_id = pending["reply"]["id"]
    answered = request("answer", {"id": task_id, "questionId": pending["question"]["id"],
                                 "answer": "我是指剛好245%的意思"})
    require(answered.get("status") == "done" and answered["reply"]["id"] == task_id
            and answered["reply"]["args"]["stats"] == [{"id": stat, "min": 245, "max": 245}],
            "Isolated Widowhail clarification did not preserve the task and exact bounds")
    charge = {"id": "implicit.stat_227523295", "min": 1, "max": None}
    lost = search("失落同心 最大爆球")
    require(lost.get("status") == "local" and lost["reply"]["args"]["stats"] == [charge],
            "Lost Unity did not use its eligible Vaal charge implicit")
    spelling = search("失落同心 晚燈藍質")
    if spelling.get("status") == "needs_input":
        request_id = spelling["reply"]["id"]
        confirmed = request("answer", {"id": request_id, "questionId": spelling["question"]["id"],
                                       "answer": "最大暴擊球"})
        require(confirmed.get("status") == "done" and confirmed["reply"]["id"] == request_id
                and confirmed["inference"].get("learned", {}).get("t") == "晚燈藍質",
                "Formal local answer did not persist its verified alias")
    replayed = search("失落同心 晚燈藍質1")
    require(replayed.get("status") == "local" and replayed["reply"]["args"]["stats"] == [charge],
            "The existing D1 alias did not replay locally")
    for text, expected in (
        ("21等 20品 啟蒙", {"item": {"type": "啟蒙輔助"}, "stats": [], "gem": {"level": 21, "quality": 20}}),
        ("8天賦 大型星團珠寶 弓類傷害", {"item": {"type": "巨型星團珠寶"}, "stats": [
            {"id": "enchant.stat_3086156145", "min": 8, "max": 8},
            {"id": "enchant.stat_3948993189|4", "min": None, "max": None}]}),
        ("獵首 瓦出力量", {"item": {"name": "獵首", "type": "皮革腰帶"}, "stats": [
            {"id": "implicit.stat_734614379", "min": 1, "max": None}], "corrupted": True}),
    ):
        outcome = search(text)
        require(outcome.get("status") == "local" and outcome["reply"]["action"] == "trade_search"
                and outcome["reply"]["args"] == expected,
                "The item catalogue produced unexpected local conditions for " + text)
    def floor(stat, bound):
        return {"id": stat, "min": bound, "max": None}

    def option(stat):
        return floor(stat, None)

    life = "pseudo.pseudo_total_life"
    ele = "pseudo.pseudo_total_elemental_resistance"
    chaos = "pseudo.pseudo_total_chaos_resistance"
    speed = "pseudo.pseudo_increased_movement_speed"
    for text, expected in (
        ("血90 全抗80 混抗25 跑速30 異色鞋", {"item": {"type": "異色鞋"},
            "stats": [floor(life, 90), floor(ele, 80), floor(chaos, 25), floor(speed, 30)]}),
        ("中型星團 召喚物生命", {"item": {"type": "中型星團珠寶"},
            "stats": [option("enchant.stat_3948993189|30")]}),
        ("小型星團 火焰抗性", {"item": {"type": "小型星團珠寶"},
            "stats": [option("enchant.stat_3948993189|46")]}),
        ("法血 4水", {"item": "mageblood", "variant": "normal", "rolls": [
            {"id": "explicit.stat_2651470813", "min": 4, "max": 4}]}),
        ("護甲底子鞋 30跑", {"category": "armour.boots", "stats": [floor(speed, 30)],
            "defences": {"ar": {"min": 1}}}),
        ("護甲鞋 30跑", {"category": "armour.boots", "stats": [floor(speed, 30)],
            "defences": {"ar": {"min": 1}}}),
        ("血100全抗90混沌抗25紫晶戒指", {"item": {"type": "紫晶戒指"},
            "stats": [floor(life, 100), floor(ele, 90), floor(chaos, 25)]}),
        ("三項 憎恨基礎暴率 紀律擊回", {"item": {"name": "看守之眼", "type": "三相珠寶"},
            "stats": [option("explicit.stat_2753985507"), option("explicit.stat_3765507527")]}),
        ("藍王對碰 屍骨盟約", {"item": {"name": "禁忌血肉", "type": "鈷藍珠寶"},
            "stats": [option("explicit.stat_2460506030|23572")]}),
        ("紅王對碰 屍骨盟約", {"item": {"name": "禁忌烈焰", "type": "赤紅珠寶"},
            "stats": [option("explicit.stat_1190333629|23572")]}),
        ("對碰 屍骨盟約", {"category": "jewel", "stats": [], "pair": 23572}),
        ("三球鞋", {"item": {"name": "芮勒蓋許的急躁", "type": "儀式短靴"}, "stats": []}),
        ("大CI", {"item": {"name": "薛朗的護身長袍", "type": "秘術長衣"}, "stats": []}),
    ):
        outcome = search(text)
        require(outcome.get("status") == "local" and outcome["reply"]["args"] == expected,
                "The locked parser produced unexpected conditions for " + text)
    socket = search("插槽內+1火袍 不要複製")
    require(socket["status"] == "local" and socket["reply"]["args"] == {
        "item": {"name": "烈炎之袍", "type": "學者之袍"}, "corrupted": True, "mirrored": False,
        "stats": [floor("implicit.stat_2843100721", 1)]},
        "Socket roll or mirrored filter did not compile on the free local Worker")
    uncorrupted = search("達拉 未汙染")
    require(uncorrupted["status"] == "local" and uncorrupted["reply"]["args"] == {
        "item": {"name": "達拉的罪刑", "type": "賢者之袍"}, "corrupted": False, "stats": []},
        "Uncorrupted filter did not compile on the free local Worker")
    unknown = search("戒指 盈餘生命90")
    require(unknown.get("reply", {}).get("action") == "clarify",
            "Isolated unknown condition did not request clarification")
    print("Workers acceptance: v1.7.1, all eight revised cases, defence bases, joined numbers, Watcher and Forbidden jewel options, zero model requests.")


def stage(prod, account, token, modules):
    require(os.getenv("FREE_CONFIRMED") == "true", "Confirm the isolation account uses Workers Free before staging")
    prod_routing = prod.routing_settings()
    require(prod_routing["subdomain"].get("previews_enabled") is False,
            "Production version previews are enabled or unconfirmed; this workflow does not change them")
    base = prod.active()
    require(prod.latest() == expected_latest(prod, base), "Unexpected existing production draft")
    prod_config = prod.config(base["version"])
    stage_worker = Worker(os.getenv("AIROOM_ISOLATION_WORKER", ""), account, token)
    stage_base = stage_worker.active()
    stage_config = stage_worker.config(stage_base["version"])
    origin, room_token = isolation_setup(prod_config, stage_config, stage_worker, account, token)
    stage_version = upload(stage_worker, stage_base, stage_config, modules, "isolated acceptance")
    try:
        stage_worker.deploy(stage_version, stage_base, "AIROOM 1.7.1 isolated acceptance")
        smoke(origin, room_token)
    except (ReleaseError, KeyError, TypeError, ValueError):
        active = stage_worker.active()
        if active["version"] == stage_version:
            stage_worker.deploy(stage_base["version"], active, "AIROOM 1.7.1 restore isolated baseline after failure")
        raise
    require(prod.routing_settings() == prod_routing, "Production routing or Worker settings changed during acceptance")
    version = upload(prod, base, prod_config, modules, "candidate after isolated acceptance")
    require(prod.routing_settings() == prod_routing, "Production routing or Worker settings changed during upload")
    receipt = {"candidate": CANDIDATE, "modules": MODULE_HASHES, "operation": "stage",
               "run_id": os.environ["GITHUB_RUN_ID"], "target_hash": sha256(account.encode()),
               "production": prod.name, "production_baseline": base, "production_candidate": version,
               "config_hash": config_hash(prod_config), "routing_hash": config_hash(prod_routing),
               "gemini_bound": gemini_bound(prod_config),
               "isolated_version": stage_version,
               "free_confirmed": True, "free_checks_passed": True, "paid_requests": 0}
    RECEIPT_DIR.mkdir(parents=True, exist_ok=True)
    (RECEIPT_DIR / "stage.json").write_text(json.dumps(receipt, indent=2) + "\n")
    return f"Stage passed. Run ID: {receipt['run_id']}. Candidate: {version}. Production traffic unchanged."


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
        prod.deploy(version, current, "AIROOM 1.7.1 promote accepted " + CANDIDATE[:7])
        return f"Promoted {version}. Rollback stage Run ID: {receipt['run_id']}."
    require(current["version"] == version, "Different version already serves production; rollback stopped")
    prod.deploy(baseline["version"], current, "AIROOM 1.7.1 rollback to prior version")
    return f"Rolled back to {baseline['version']}. D1 and resource bindings preserved."


def main():
    operation = os.environ["OPERATION"]
    require(operation in {"stage", "promote", "rollback"}, "Unsupported operation")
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
