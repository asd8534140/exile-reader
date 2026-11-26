#!/usr/bin/env python3
"""Saving paid results to the GitHub branch, in a way that cannot silently lose them (Issue #32 incident 2026-11-26:
a `git pull --rebase` inside the working tree failed mid-way, every later checkpoint failed, the final step saw a clean
tree and said "nothing new", and ~US$2.5 of replies vanished with the runner).

Rules of this module:
* never touch the job's own working tree or git state;
* every save is a FRESH shallow clone of the branch, the data files are copied in, committed and pushed
  (retry with a new clone on a rejected push);
* a save is only reported OK after a second fresh clone shows the same line counts for every data file;
* `--selftest` writes and verifies a tiny file the same way (run before any paid call);
* `--final` saves and verifies, and exits non-zero when the remote does not match — the job turns red instead of quiet.
"""
import os, shutil, subprocess, sys, tempfile, time

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "data")
BRANCH = os.environ.get("TRAIN_BRANCH", "claude/exile-appraiser-android-59eiil")
REL = "android-reader/tools/train/data"

def _url():
    repo, tok = os.environ.get("GITHUB_REPOSITORY"), os.environ.get("GITHUB_TOKEN")
    if not repo or not tok:
        return None
    return f"https://x-access-token:{tok}@github.com/{repo}.git"

def _git(args, cwd, check=True):
    return subprocess.run(["git", "-c", "user.name=github-actions[bot]", "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com"] + args,
                          cwd=cwd, check=check, capture_output=True, text=True)

def _lines(path):
    with open(path, "rb") as f:
        return sum(1 for _ in f)

def _clone():
    url = _url()
    if not url:
        raise RuntimeError("no GITHUB_REPOSITORY / GITHUB_TOKEN")
    d = tempfile.mkdtemp(prefix="ckpt-")
    _git(["clone", "-q", "--depth", "1", "-b", BRANCH, url, d], cwd=tempfile.gettempdir())
    return d

def counts(directory):
    out = {}
    if os.path.isdir(directory):
        for n in sorted(os.listdir(directory)):
            p = os.path.join(directory, n)
            if os.path.isfile(p) and n.endswith(".jsonl"):
                out[n] = _lines(p)
    return out

def save(message="Search training checkpoint", tries=5):
    """Copy data/ into a fresh clone, commit, push, verify with another fresh clone. Returns True only when verified."""
    for attempt in range(tries):
        d = _clone()
        try:
            target = os.path.join(d, REL)
            os.makedirs(target, exist_ok=True)
            for n in os.listdir(DATA):
                p = os.path.join(DATA, n)
                if os.path.isfile(p):
                    shutil.copy2(p, os.path.join(target, n))
            _git(["add", REL], cwd=d)
            if _git(["diff", "--cached", "--quiet"], cwd=d, check=False).returncode != 0:
                _git(["commit", "-qm", message], cwd=d)
                r = _git(["push", "-q", "origin", f"HEAD:{BRANCH}"], cwd=d, check=False)
                if r.returncode != 0:
                    print("checkpoint push rejected, retrying:", r.stderr.strip()[:200], file=sys.stderr)
                    time.sleep(3 + attempt * 3)
                    continue
        finally:
            shutil.rmtree(d, ignore_errors=True)
        # verify from the remote itself
        v = _clone()
        try:
            remote = counts(os.path.join(v, REL))
        finally:
            shutil.rmtree(v, ignore_errors=True)
        local = counts(DATA)
        bad = {k: (n, remote.get(k)) for k, n in local.items() if remote.get(k) != n}
        if not bad:
            return True
        print("checkpoint verify mismatch (local, remote):", bad, file=sys.stderr)
        time.sleep(3)
    return False

def selftest():
    marker = os.path.join(DATA, "selftest.jsonl")
    os.makedirs(DATA, exist_ok=True)
    with open(marker, "w") as f:
        f.write('{"t": %d}\n' % int(time.time()))
    ok = save("Search training: checkpoint self-test")
    print("checkpoint selftest:", "OK" if ok else "FAILED")
    return ok

if __name__ == "__main__":
    if "--selftest" in sys.argv:
        sys.exit(0 if selftest() else 1)
    if "--final" in sys.argv:
        ok = save("Search training results (final save)")
        print("final save:", "verified on the remote" if ok else "NOT VERIFIED — do not trust this run's results to be on the branch")
        sys.exit(0 if ok else 1)
    sys.exit(0 if save() else 1)
