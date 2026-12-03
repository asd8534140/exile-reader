#!/usr/bin/env python3
"""Fail-closed persistence for paid training results (Issue #32 incident + ChatGPT's six-point spec, 2026-11-26).

What is saved and where
  * bot-owned data files only (raw-*.jsonl, usage.jsonl, specs-*.jsonl) + manifest.json, never files people edit by hand;
  * two independent remote copies: the dedicated data branch (bot is its only writer) and the dev branch;
  * every save is a FRESH shallow clone → copy → commit → push (rejected push = new clone, retry);
  * a save only counts after ANOTHER fresh clone of each branch reproduces the local manifest exactly:
    per-file line count + SHA-256, the SHA-256 of the sorted request-id set, and the money total from usage.jsonl.
    Line counts alone are not accepted. A clean tree, a successful commit or a push exit code prove nothing.
manifest.json is written next to the data; `verify_remote()` rebuilds a manifest from a clone and compares it.
CLI:  --selftest | --final | --restore | --save | --verify
Test hooks (never set in CI): TRAIN_REMOTE_URL=<file:// bare repo>, TRAIN_DATA_BRANCH, TRAIN_DEV_BRANCH.
"""
import hashlib, json, os, shutil, subprocess, sys, tempfile, time

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.environ.get("TRAIN_DATA_DIR", os.path.join(HERE, "data"))
DEV_BRANCH = os.environ.get("TRAIN_DEV_BRANCH", "claude/exile-appraiser-android-59eiil")
DATA_BRANCH = os.environ.get("TRAIN_DATA_BRANCH", "claude/training-data")
REL = "android-reader/tools/train/data"
OWNED_PREFIX = ("raw-", "specs-", "usage")
LOCAL_BACKUP = os.environ.get("TRAIN_EMERGENCY_DIR", os.path.join(HERE, "out", "emergency"))

def owned(name):
    return name.endswith(".jsonl") and name.startswith(OWNED_PREFIX) or name == "selftest.jsonl"

def _url():
    forced = os.environ.get("TRAIN_REMOTE_URL")
    if forced:
        return forced
    repo, tok = os.environ.get("GITHUB_REPOSITORY"), os.environ.get("GITHUB_TOKEN")
    if not repo or not tok:
        return None
    return f"https://x-access-token:{tok}@github.com/{repo}.git"

def _git(args, cwd, check=True):
    return subprocess.run(["git", "-c", "user.name=github-actions[bot]", "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com",
                           "-c", "commit.gpgsign=false"] + args, cwd=cwd, check=check, capture_output=True, text=True)

def _sha(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()

def manifest(directory):
    """{files: {name: {lines, sha256}}, ids_sha256, ids, usd}. Request ids come from every owned .jsonl's "key" field."""
    files, ids, usd = {}, [], 0.0
    if os.path.isdir(directory):
        for n in sorted(os.listdir(directory)):
            p = os.path.join(directory, n)
            if not (os.path.isfile(p) and owned(n)):
                continue
            lines = 0
            with open(p, "rb") as f:
                for raw in f:
                    if not raw.strip():
                        continue
                    lines += 1
                    try:
                        o = json.loads(raw)
                    except ValueError:
                        continue
                    if n != "usage.jsonl" and "key" in o and n.startswith("raw-"):
                        ids.append(n + ":" + str(o["key"]))
                    if n == "usage.jsonl":
                        usd += float(o.get("usd", 0))
            files[n] = {"lines": lines, "sha256": _sha(p)}
    ids.sort()
    return {"files": files, "n_ids": len(ids), "ids_sha256": hashlib.sha256("\n".join(ids).encode()).hexdigest(), "usd": round(usd, 6)}

def write_manifest():
    m = manifest(DATA)
    with open(os.path.join(DATA, "manifest.json"), "w", encoding="utf-8") as f:
        json.dump(m, f, indent=1, sort_keys=True)
    return m

def _clone(branch, create_from=None):
    url = _url()
    if not url:
        raise RuntimeError("no remote configured (GITHUB_REPOSITORY / GITHUB_TOKEN)")
    d = tempfile.mkdtemp(prefix="ckpt-")
    r = _git(["clone", "-q", "--depth", "1", "-b", branch, url, d], cwd=tempfile.gettempdir(), check=False)
    if r.returncode != 0:
        if create_from is None:
            shutil.rmtree(d, ignore_errors=True)
            raise RuntimeError(f"clone of {branch} failed: {r.stderr.strip()[:200]}")
        shutil.rmtree(d, ignore_errors=True)
        d = tempfile.mkdtemp(prefix="ckpt-")
        _git(["clone", "-q", "--depth", "1", "-b", create_from, url, d], cwd=tempfile.gettempdir())
        _git(["checkout", "-q", "-B", branch], cwd=d)
    return d

def _push_branch(branch, message, m, create_from=None, tries=5):
    last = ""
    for attempt in range(tries):
        d = _clone(branch, create_from)
        try:
            target = os.path.join(d, REL)
            os.makedirs(target, exist_ok=True)
            for n in os.listdir(DATA):
                p = os.path.join(DATA, n)
                if os.path.isfile(p) and (owned(n) or n == "manifest.json"):
                    shutil.copy2(p, os.path.join(target, n))
            _git(["add", REL], cwd=d)
            if _git(["diff", "--cached", "--quiet"], cwd=d, check=False).returncode != 0:
                _git(["commit", "-qm", message], cwd=d)
            r = _git(["push", "-q", "origin", f"HEAD:{branch}"], cwd=d, check=False)
            if r.returncode == 0:
                return True, ""
            last = r.stderr.strip()[:300]
        finally:
            shutil.rmtree(d, ignore_errors=True)
        time.sleep(2 + attempt * 2)
    return False, f"push to {branch} rejected {tries}×: {last}"

def verify_remote(branch, m):
    """A fresh clone of `branch` must reproduce manifest `m` exactly (hashes, id set, money)."""
    d = _clone(branch)
    try:
        remote = manifest(os.path.join(d, REL))
    finally:
        shutil.rmtree(d, ignore_errors=True)
    if remote == m:
        return True, ""
    bad = [n for n in set(m["files"]) | set(remote["files"]) if m["files"].get(n) != remote["files"].get(n)]
    return False, f"remote {branch} differs: files {bad[:6]} · ids {m['n_ids']} vs {remote['n_ids']} · usd {m['usd']} vs {remote['usd']}"

def save_verified(message="Search training checkpoint", branches=None):
    """Save + verify on BOTH branches. Returns (ok, detail). Never raises; callers must stop paid calls when ok is False."""
    branches = branches or [(DATA_BRANCH, DEV_BRANCH), (DEV_BRANCH, None)]
    m = write_manifest()
    try:
        for branch, base in branches:
            ok, why = _push_branch(branch, message, m, create_from=base)
            if not ok:
                return False, why
            ok, why = verify_remote(branch, m)
            if not ok:
                # one more attempt: a racing writer may have won the push; a fresh clone + push is idempotent
                ok, why2 = _push_branch(branch, message, m, create_from=base)
                if ok:
                    ok, why = verify_remote(branch, m)
                if not ok:
                    return False, why
    except Exception as e:
        return False, f"{type(e).__name__}: {e}"
    return True, f"verified on {', '.join(b for b, _ in branches)} · {len(m['files'])} files · {m['n_ids']} ids · ${m['usd']:.4f} · ids sha {m['ids_sha256'][:12]}"

def emergency_backup(reason):
    """Last resort when the remote refuses: keep a timestamped copy on the runner (the workflow uploads it as an artifact)."""
    os.makedirs(LOCAL_BACKUP, exist_ok=True)
    dst = os.path.join(LOCAL_BACKUP, time.strftime("%Y%m%d-%H%M%S"))
    shutil.copytree(DATA, dst, ignore=shutil.ignore_patterns("*.tmp"))
    with open(os.path.join(dst, "WHY.txt"), "w") as f:
        f.write(reason + "\n")
    return dst

def restore():
    """Start of a run: rebuild the done-set from the VERIFIED data branch (its manifest must match its own files), overlaying
    the working copy. Never lowers what the working copy already has (line-count wise per file)."""
    try:
        d = _clone(DATA_BRANCH)
    except Exception as e:
        print("restore: no data branch yet or unreachable:", str(e)[:120])
        return True
    try:
        src = os.path.join(d, REL)
        mpath = os.path.join(src, "manifest.json")
        if not os.path.exists(mpath):
            print("restore: data branch has no manifest.json yet"); return True
        claimed = json.load(open(mpath))
        actual = manifest(src)
        if claimed != actual:
            print("restore: data branch manifest does NOT match its files — refusing to use it", file=sys.stderr)
            return False
        os.makedirs(DATA, exist_ok=True)
        for n in claimed["files"]:
            s, t = os.path.join(src, n), os.path.join(DATA, n)
            local_lines = manifest_lines(t)
            if local_lines < claimed["files"][n]["lines"] or not os.path.exists(t):
                shutil.copy2(s, t)
        print(f"restore: {len(claimed['files'])} files, {claimed['n_ids']} request ids, ${claimed['usd']:.4f} from the verified data branch")
        return True
    finally:
        shutil.rmtree(d, ignore_errors=True)

def manifest_lines(path):
    if not os.path.exists(path):
        return -1
    with open(path, "rb") as f:
        return sum(1 for l in f if l.strip())

def selftest():
    os.makedirs(DATA, exist_ok=True)
    with open(os.path.join(DATA, "selftest.jsonl"), "w") as f:
        f.write(json.dumps({"key": f"selftest-{int(time.time())}", "t": int(time.time())}) + "\n")
    ok, why = save_verified("Search training: checkpoint self-test")
    print("checkpoint selftest:", "OK — " + why if ok else "FAILED — " + why)
    return ok

if __name__ == "__main__":
    if "--selftest" in sys.argv:
        sys.exit(0 if selftest() else 1)
    if "--restore" in sys.argv:
        sys.exit(0 if restore() else 1)
    if "--final" in sys.argv:
        ok, why = save_verified("Search training results (final save)")
        print("final save:", ("VERIFIED — " + why) if ok else ("NOT VERIFIED — " + why))
        if not ok:
            print("emergency copy:", emergency_backup(why))
        sys.exit(0 if ok else 1)
    ok, why = save_verified()
    print(ok, why)
    sys.exit(0 if ok else 1)
