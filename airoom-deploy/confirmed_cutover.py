"""Apply the explicitly approved frozen candidate and perform read-only production checks."""
import json
import os
import re
import subprocess
import sys
import tempfile
import time
import uuid
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import Request

import release

ACCOUNT = "845dbd356a34eede95ab8e63992fd186"
PRODUCTION_URL = "https://teach-room.asd8534140.workers.dev"
STAGE_RUN = os.getenv("STAGE_RUN_ID") or os.environ["GITHUB_RUN_ID"]
ISOLATION_URL = "https://teach-room-stage.asd8534140.workers.dev"
USER_AGENT = "AIROOM-Release-Acceptance/1.7.1"


def public(path, *, no_ai_unauthenticated_probe=False, origin=PRODUCTION_URL):
    headers = {"User-Agent": USER_AGENT, "Cache-Control": "no-cache, no-store", "Accept-Encoding": "identity"}
    data = None
    if no_ai_unauthenticated_probe:
        headers["Content-Type"] = "application/json"
        data = b'{"noAI":true}'
    request = Request(origin + path + "?verify=" + uuid.uuid4().hex, headers=headers, data=data)
    try:
        with release.HTTP.open(request, timeout=12) as reply:
            release.require(reply.geturl() == request.full_url, "Unexpected production redirect: " + path)
            body = reply.read(2_000_001)
            release.require(len(body) <= 2_000_000, "Oversized production response: " + path)
            return reply.status, body
    except HTTPError as error:
        return error.code, error.read(4096)
    except (URLError, TimeoutError):
        raise release.ReleaseError("Production response unavailable: " + path) from None


def status():
    code, raw = public("/api/studio/status")
    release.require(code == 200, "Production status did not return HTTP 200")
    state = json.loads(raw)
    release.require(isinstance(state, dict) and isinstance(state.get("studioBuild"), str)
                    and isinstance(state.get("claudeConfigured"), bool)
                    and isinstance(state.get("gptConfigured"), bool), "Invalid production status payload")
    return state


def auth_checks():
    guards = {}
    for route, post in (("/api/messages", False), ("/api/rulepack", False), ("/api/studio/app_resolve", True)):
        code, data = public(route, no_ai_unauthenticated_probe=post)
        try:
            error = json.loads(data).get("error")
        except (ValueError, AttributeError):
            error = None
        release.require(code == 401 and error == "未授權", "Production sign-in protection changed: " + route)
        guards[route] = code
    return guards


def check_served_ui(entry, origin=PRODUCTION_URL):
    assets = json.loads(entry.decode().rsplit("const STUDIO_ASSETS = ", 1)[1].strip().removesuffix(";"))
    with tempfile.TemporaryDirectory() as folder:
        for name, expected in assets.items():
            release.require(re.fullmatch(r"[a-z0-9-]+\.(?:js|css|html)", name), "Invalid frozen asset path")
            content = expected.encode("utf-8")
            for attempt in range(9):
                code, actual = public("/studio/" + name, origin=origin)
                if code == 200 and actual == content:
                    break
                if attempt == 0:
                    mismatch = next((i for i, (left, right) in enumerate(zip(actual, content)) if left != right),
                                    min(len(actual), len(content)))
                    print(f"Waiting for {name}: HTTP {code}, first byte difference {mismatch}, "
                          f"length {len(actual)}/{len(content)}, "
                          f"SHA-256 {release.sha256(actual)}/{release.sha256(content)}.", flush=True)
                if attempt < 8:
                    time.sleep(3)
            release.require(code == 200 and actual == content, "Served UI mismatch: " + name)
            (Path(folder) / name).write_bytes(actual)
        try:
            subprocess.run(["node", str(release.ROOT / "check_served_assets.cjs"), folder],
                           check=True, capture_output=True, timeout=10)
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, OSError):
            raise release.ReleaseError("Served scripts failed offline trade or Chronicle checks") from None
    print(f"All {len(assets)} files at {origin} match the frozen candidate; offline trade and Chronicle checks passed.", flush=True)
    return len(assets)


def wait_build(expected):
    for attempt in range(13):
        current = status()
        if current["studioBuild"] == expected:
            return current
        if attempt < 12:
            time.sleep(3)
    raise release.ReleaseError("Production URL has not reached the expected version")


def wait_gemini(expected):
    deadline = time.monotonic() + 150
    last = object()
    while time.monotonic() < deadline:
        current = status().get("geminiConfigured")
        if type(current) is bool and current == expected:
            return current
        if current != last:
            label = str(current).lower() if type(current) is bool else "field unavailable"
            print(f"Waiting for production Gemini status: {label}.", flush=True)
            last = current
        time.sleep(4)
    raise release.ReleaseError("The public runtime Gemini setting disagrees with the inherited binding")


def main():
    release.HTTP.addheaders = [("User-Agent", USER_AGENT)]
    account = os.getenv("CLOUDFLARE_ACCOUNT_ID") or ACCOUNT
    token = os.getenv("CLOUDFLARE_API_TOKEN", "")
    release.require(account == ACCOUNT and re.fullmatch(r"[A-Za-z0-9_-]{30,150}", token),
                    "Existing Cloudflare deployment secret or account did not match")
    modules = release.frozen_modules()
    receipt = json.loads((release.RECEIPT_DIR / "stage.json").read_text())
    CANDIDATE_VERSION = release.identifier(receipt["production_candidate"])
    release.require(receipt["run_id"] == STAGE_RUN and receipt["candidate"] == release.CANDIDATE,
                    "The isolated receipt does not match the approved Cloudflare candidate")
    release.identifier(receipt["production_baseline"]["version"])
    release.require(receipt["free_checks_passed"] is True and receipt["paid_requests"] == 0
                    and isinstance(receipt["gemini_bound"], bool),
                    "The receipt did not verify the pinned candidate in isolation")
    prod = release.Worker(release.PRODUCTION, account, token)
    baseline = prod.active()
    latest = prod.latest()
    if STAGE_RUN != os.environ["GITHUB_RUN_ID"] and baseline != receipt["production_baseline"]:
        # Redeploying the previous Worker to roll back creates a new deployment
        # ID for the same version. Keep the current ID as the compare-and-swap target.
        release.require(baseline["version"] == receipt["production_baseline"]["version"]
                        and latest == CANDIDATE_VERSION
                        and release.config_hash(prod.config(baseline["version"])) == receipt["config_hash"]
                        and release.config_hash(prod.routing_settings()) == receipt["routing_hash"],
                        f"Recovery candidate differs from the receipt: active {baseline['version']}, latest {latest}")
        receipt["production_baseline"] = baseline
        (release.RECEIPT_DIR / "stage.json").write_text(json.dumps(receipt, indent=2) + "\n")
        print(f"Reusing isolated acceptance after rollback to {baseline['version']}.", flush=True)
    release.require(baseline == receipt["production_baseline"] and latest == CANDIDATE_VERSION,
                    f"Production version changed before cutover: active {baseline['version']}, latest {latest}")
    stage = release.Worker("teach-room-stage", account, token)
    release.require(stage.active()["version"] == receipt["isolated_version"],
                    "The accepted isolated Worker version changed")
    check_served_ui(modules["worker-v1.5.mjs"], ISOLATION_URL)
    code, old_root = public("/")
    release.require(code == 200 and b"<html" in old_root.lower(), "Existing classroom page is unavailable; no cutover")
    previous = status()
    release.require(previous["studioBuild"] == "1.7.0", "Public production does not report the verified baseline")
    prior_auth = auth_checks()
    print(f"Baseline verified: {baseline['version']} (build {previous['studioBuild']}).")
    try:
        result = release.apply_production(prod, account, "promote")
    except release.ReleaseError:
        if prod.active()["version"] != CANDIDATE_VERSION:
            raise
        result = "Candidate is active; verifying an ambiguous deployment API response"
    print(result)
    cutover = prod.active()
    release.require(cutover["version"] == CANDIDATE_VERSION, "Candidate is not serving all traffic")

    try:
        current = wait_build(release.BUILD)
        release.require(all(current[k] == previous[k] for k in ("claudeConfigured", "gptConfigured")),
                        "Paid provider configuration changed")
        code, new_root = public("/")
        release.require(code == 200 and new_root == old_root, "Original classroom page changed")
        release.require(auth_checks() == prior_auth, "Production authentication changed")
        checked = check_served_ui(modules["worker-v1.5.mjs"])
        gemini_loaded = wait_gemini(receipt["gemini_bound"])
        release.require(prod.active() == cutover, "Production changed during verification")
        release.require(release.config_hash(prod.config(CANDIDATE_VERSION)) == receipt["config_hash"]
                        and release.config_hash(prod.routing_settings()) == receipt["routing_hash"],
                        "Production runtime, bindings or routing changed")
    except (release.ReleaseError, ValueError, KeyError, TypeError, OSError) as error:
        if prod.active() == cutover:
            print(release.apply_production(prod, account, "rollback"))
            wait_build(previous["studioBuild"])
            print("Production rollback verified at the public URL.")
        else:
            print("Production changed externally; no automatic rollback was attempted.")
        raise release.ReleaseError("Post-cutover acceptance failed: " + (
            str(error) if isinstance(error, release.ReleaseError) else "invalid production response"
        )) from None

    report = [
        f"Production AIROOM v1.7.1: {CANDIDATE_VERSION} (100%)",
        f"Cloudflare deployment: {cutover['deployment']}",
        f"Rollback version: {baseline['version']}",
        "Production GEMINI_API_KEY: " + ("runtime confirmed" if gemini_loaded else "not configured"),
        f"Stage acceptance: {STAGE_RUN}",
        f"Production checks: version, original classroom, access controls, {checked} exact UI files, trade and Chronicle.",
        "Verified unchanged production binding and routing fingerprints. This run made zero model requests.",
    ]
    print("\n".join(report))
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as summary:
        summary.write("\n".join(f"- {row}" for row in report) + "\n")


if __name__ == "__main__":
    try:
        main()
    except (release.ReleaseError, KeyError, IndexError, TypeError, OSError, ValueError) as error:
        print(str(error) if isinstance(error, release.ReleaseError) else "Invalid production verification data.", file=sys.stderr)
        raise SystemExit(1)
