"""Initialize the owner-created isolated D1 and run the unmodified v1.6 stage gate."""
import json
import os
import re
import secrets
import subprocess
import sys
import time

import release
from confirmed_cutover import public

ACCOUNT = "845dbd356a34eede95ab8e63992fd186"
DATABASE = "c423bfa0-eab0-4bfb-b698-8fc6129b3200"
WORKER_NAME = "teach-room-stage"
ORIGIN = "https://teach-room-stage.asd8534140.workers.dev"
INIT_PATH = "/__airoom_stage_initialize"
EXPECTED_TABLES = {
    "nonces", "rate", "rules", "prices", "ledger",
    "airoom_v15_meta", "airoom_v15_knowledge", "airoom_v15_jobs", "airoom_v15_tasks", "airoom_classified_terms",
}
BOOTSTRAP = """export default {
  async fetch(request, env) {
    const send = (value, status = 200) => Response.json(value, {
      status, headers: {"Cache-Control": "no-store"}
    });
    const url = new URL(request.url);
    if (url.origin !== ORIGIN || url.pathname !== INIT_PATH)
      return send({error: "missing"}, 404);
    if (request.method === "GET") return send({setup: REVISION});
    if (request.method !== "POST") return send({error: "missing"}, 404);
    const encode = new TextEncoder();
    const hash = async value => new Uint8Array(await crypto.subtle.digest("SHA-256", encode.encode(value)));
    const expected = await hash("Bearer " + env.ROOM_TOKEN);
    const actual = await hash(request.headers.get("Authorization") || "");
    let diff = 0;
    for (let i = 0; i < expected.length; i++) diff |= expected[i] ^ actual[i];
    if (diff) return send({error: "unauthorized"}, 401);
    const schema = await env.DB.prepare(
      "SELECT name FROM sqlite_schema WHERE type='table' AND name NOT GLOB 'sqlite_*' AND name NOT GLOB '_cf_*' AND name NOT GLOB 'd1_*'"
    ).all();
    if (schema.results.some(row => !TABLES.includes(row.name))) return send({error: "unexpected tables"}, 409);
    await env.DB.batch(SQL.map(statement => env.DB.prepare(statement)));
    const ledger = await env.DB.prepare("SELECT COUNT(*) AS count FROM ledger").first();
    return send({ready: true, ledgerRows: ledger.count});
  }
};
"""


def bootstrap_module(revision):
    sql = (release.ROOT / "isolated-schema.sql").read_text()
    statements = [x.strip() for x in sql.split(";") if x.strip()]
    constants = {"ORIGIN": ORIGIN, "INIT_PATH": INIT_PATH, "REVISION": revision,
                 "TABLES": sorted(EXPECTED_TABLES), "SQL": statements}
    return ("".join(f"const {key} = {json.dumps(value)};\n" for key, value in constants.items()) + BOOTSTRAP).encode()


def stage_setup(prod, stage, room_token):
    release.require(prod.name == "teach-room" and stage.name == WORKER_NAME and stage.name != prod.name,
                    "Stage target is not the dedicated isolated Worker")
    start = prod.active()
    release.require(prod.latest() == release.expected_latest(prod, start), "Unexpected production draft; no stage setup")
    release.require(prod.routing_settings()["subdomain"].get("previews_enabled") is False,
                    "Production version previews must stay disabled")
    production = prod.config(start["version"])
    databases = {release.d1_id(row) for row in production["bindings"] if row["type"] == "d1"}
    release.require(databases and DATABASE not in databases, "Test D1 is missing or belongs to production")

    previous = stage.active()
    latest = stage.config(stage.latest())
    current = stage.config(previous["version"])
    for config in (current, latest):
        allowed = all(
            (row["name"] == "DB" and row["type"] == "d1" and release.d1_id(row) == DATABASE)
            or (row["name"] == "ROOM_TOKEN" and row["type"] == "secret_text")
            for row in config["bindings"]
        )
        release.require(allowed, "Stage has other bindings; no resources changed")
    release.require(stage.call("/subdomain").get("enabled") is True, "Stage needs its existing workers.dev route")
    release.require(not stage.call("/settings").get("assets"), "Stage static assets need separate setup")

    date, flags = release.compat(production)
    metadata = {"main_module": "stage-bootstrap.mjs", "compatibility_date": date, "compatibility_flags": flags,
                "annotations": {"workers/message": "AIROOM isolated test database initialization"},
                "bindings": [{"type": "d1", "name": "DB", "id": DATABASE},
                             {"type": "secret_text", "name": "ROOM_TOKEN", "text": room_token}]}
    revision = secrets.token_hex(12)
    payload, mime = release.multipart(metadata, {"stage-bootstrap.mjs": bootstrap_module(revision)})
    initialized = release.identifier(stage.call("/versions", payload, mime)["id"])
    settings = stage.config(initialized)
    bindings = {row["name"]: row for row in settings["bindings"]}
    release.require(set(bindings) == {"DB", "ROOM_TOKEN"} and release.d1_id(bindings["DB"]) == DATABASE
                    and bindings["ROOM_TOKEN"]["type"] == "secret_text"
                    and release.compat(settings) == (date, flags), "Cloudflare did not apply the planned isolated bindings")
    stage.deploy(initialized, previous, "AIROOM isolated database setup")

    wait_for_edge(INIT_PATH, "Isolated initializer", "setup", revision)
    deadline = time.monotonic() + 115
    while True:
        try:
            state = release.api_json(ORIGIN + INIT_PATH, "Initialize isolated D1",
                                     {"Authorization": "Bearer " + room_token, "Content-Type": "application/json"},
                                     b"{}")
            break
        except release.ReleaseError as error:
            if time.monotonic() >= deadline or not any(f"HTTP {code}" in str(error) for code in (401, 404)):
                raise
            time.sleep(4)
    release.require(state == {"ready": True, "ledgerRows": 0}, "Isolated D1 failed the empty-ledger check")
    print("Dedicated isolated database initialized; production D1 was not queried or modified.")


def wait_for_edge(path, label, key, expected):
    for attempt in range(10):
        try:
            if release.api_json(ORIGIN + path, label).get(key) == expected:
                return
        except release.ReleaseError as error:
            if not any(f"HTTP {code}" in str(error) for code in (401, 404)):
                # The previous Worker can require authentication on an unknown path.
                raise
        if attempt < 9:
            time.sleep(3)
    raise release.ReleaseError(f"{label}: the requested version has not reached the test URL")


def main():
    release.HTTP.addheaders = [("User-Agent", "AIROOM-Stage-Acceptance/1.7.1")]
    configured = os.getenv("CLOUDFLARE_ACCOUNT_ID") or ACCOUNT
    token = os.getenv("CLOUDFLARE_API_TOKEN", "")
    release.require(configured == ACCOUNT and re.fullmatch(r"[A-Za-z0-9_-]{30,150}", token),
                    "Cloudflare account or existing deployment secret did not match the stage setup")
    modules = release.frozen_modules()
    room_token = secrets.token_urlsafe(40)
    print("::add-mask::" + room_token)
    prod = release.Worker(release.PRODUCTION, ACCOUNT, token)
    stage = release.Worker(WORKER_NAME, ACCOUNT, token)
    baseline = prod.active()
    if baseline["version"] != release.LIVE_BASELINE:
        # A dashboard binding change can create a new version of the same code.
        for asset, digest in (
            ("core.js", "770c138f4af3fdc5dc8c47be57661b3856df2c096a5a2f66a57236205c4aae3b"),
            ("studio.js", "896539740a37dbfa4db735d7e6aba3407c8e79f80d44b883656c9c2886a4ebba"),
        ):
            code, content = public("/studio/" + asset)
            release.require(code == 200 and release.sha256(content) == digest,
                            "The active production code is not the expected prior release")
        release.require(prod.active() == baseline, "Production changed during baseline verification")
        release.LIVE_BASELINE = baseline["version"]
    present = release.gemini_bound(prod.config(baseline["version"]))
    print("Production GEMINI_API_KEY binding: " + ("present" if present else "absent"), flush=True)
    stage_setup(prod, stage, room_token)
    os.environ.update(
        FREE_CONFIRMED="true", AIROOM_ISOLATION_WORKER=WORKER_NAME, AIROOM_ISOLATION_URL=ORIGIN,
        AIROOM_ISOLATION_ROOM_TOKEN=room_token,
    )
    smoke = release.smoke
    assets = json.loads(modules["worker-v1.5.mjs"].decode().rsplit("const STUDIO_ASSETS = ", 1)[1].strip().removesuffix(";"))
    expected_core = assets["core.js"].encode()
    verified_core = release.sha256(expected_core)

    def smoke_after_propagation(origin, secret):
        deadline = time.monotonic() + 145
        last_response = None
        while time.monotonic() < deadline:
            # The previous isolated deployment can use an older
            # isolated token. Verify the frozen code before authenticated tests.
            try:
                code, core = public("/studio/core.js", origin=origin)
                if code != 200 or core != expected_core:
                    response = (code, len(core), release.sha256(core))
                    if response != last_response:
                        print(f"Isolated edge returned HTTP {code}, {len(core)} bytes, "
                              f"SHA-256 {response[2]}; expecting {verified_core}.", flush=True)
                        last_response = response
                    time.sleep(4)
                    continue
                smoke(origin, secret)
                browser_env = {**os.environ, "AIROOM_TEST_ORIGIN": origin, "AIROOM_TEST_CODE": secret}
                browser_env.pop("CLOUDFLARE_API_TOKEN", None)
                browser_env.pop("CLOUDFLARE_ACCOUNT_ID", None)
                try:
                    subprocess.run(["node", os.environ["AIROOM_BROWSER_TEST"]], env=browser_env, timeout=85, check=True)
                except (OSError, subprocess.SubprocessError):
                    raise release.ReleaseError("The isolated mobile browser follow-up test failed") from None
                return
            except release.ReleaseError as error:
                if not any(f"HTTP {code}" in str(error) for code in (401, 404)):
                    raise
                print("Authenticated isolated route is still propagating.", flush=True)
                time.sleep(4)
        raise release.ReleaseError("Isolated edge did not settle on the candidate before the deadline")

    release.smoke = smoke_after_propagation
    summary = release.stage(prod, ACCOUNT, token, modules)
    print(summary)
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as output:
        output.write(summary + "\n")


if __name__ == "__main__":
    try:
        main()
    except (release.ReleaseError, KeyError, IndexError, TypeError, OSError, ValueError) as error:
        print(str(error) if isinstance(error, release.ReleaseError) else "Invalid response or setup input.", file=sys.stderr)
        raise SystemExit(1)
