#!/usr/bin/env python3
"""Zero-cost fault injection for the paid-training persistence (ChatGPT's spec, Issue #32).
A local bare git repo plays GitHub, a fake client plays the API (it counts every "paid" call).  Scenarios:
  T1 normal run: both branches verified (hash, id set, money), calls == usage lines
  T2 push rejected mid-run (pre-receive hook): the run stops, ZERO new API calls after the failed save, emergency copy exists
  T3 remote verification mismatch: same stop, zero new calls
  T4 runner killed mid-batch → fresh runner restores from the verified remote → saved requests are not paid again;
     exposure = at most the one in-flight batch (<= BATCH requests)
  T5 tampered data branch: restore refuses it
  T6 budget cap: never exceeded, worst case of the next batch is reserved
Run:  python3 test_faults.py      (needs only git + python3; prints PASS / raises)
"""
import json, os, shutil, subprocess, sys, tempfile, textwrap

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
DEV = "claude/exile-appraiser-android-59eiil"
DATAB = "claude/training-data"
REL = "android-reader/tools/train/data"

def sh(*a, cwd=None, check=True):
    return subprocess.run(a, cwd=cwd, check=check, capture_output=True, text=True)

def new_remote(tmp):
    bare = os.path.join(tmp, "remote.git")
    sh("git", "init", "-q", "--bare", "-b", DEV, bare)
    w = os.path.join(tmp, "seed")
    sh("git", "clone", "-q", bare, w)
    os.makedirs(os.path.join(w, REL))
    open(os.path.join(w, REL, "ledger.tsv"), "w").write("hand-edited\n")
    sh("git", "add", "-A", cwd=w)
    sh("git", "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "seed", cwd=w)
    sh("git", "push", "-q", "origin", f"HEAD:{DEV}", cwd=w)
    return bare

class Resp:
    def __init__(self, n, tin=500, tout=800):
        self.id = f"msg_{n}"; self.stop_reason = "end_turn"
        self.usage = type("U", (), {"input_tokens": tin, "output_tokens": tout})()
        self.content = [type("B", (), {"type": "text", "text": json.dumps({"stats": [], "n": n})})()]

class FakeClient:
    def __init__(self, die_at=None, log=None):
        self.calls, self.keys, self.die_at, self.log = 0, [], die_at, log
        self.messages = self
    def create(self, **kw):
        self.calls += 1
        key = kw["messages"][0]["content"]
        self.keys.append(key)
        if self.log: open(self.log, "a").write(key + "\n")
        if self.die_at and self.calls >= self.die_at:
            os._exit(9)   # the runner dies in the middle of a batch
        return Resp(self.calls)

def jobs(n, prefix="job"):
    return [{"key": f"{prefix}-{i:03d}", "prompt": f"{prefix}-{i:03d}", "meta": {"i": i}, "est_out": 800} for i in range(n)]

def env(tmp, name, remote):
    d = os.path.join(tmp, name)
    os.makedirs(d, exist_ok=True)
    e = dict(os.environ, TRAIN_DATA_DIR=d, TRAIN_REMOTE_URL="file://" + remote, CHECKPOINT="1", TRAIN_EMERGENCY_DIR=os.path.join(tmp, name + "-emergency"))
    return d, e

def load_modules(e):
    os.environ.update({k: e[k] for k in ("TRAIN_DATA_DIR", "TRAIN_REMOTE_URL", "CHECKPOINT", "TRAIN_EMERGENCY_DIR")})
    for m in ("common", "checkpoint"):
        sys.modules.pop(m, None)
    import common, checkpoint
    return common, checkpoint

def clone_manifest(remote, branch, ck):
    d = tempfile.mkdtemp()
    sh("git", "clone", "-q", "-b", branch, "file://" + remote, d)
    try:
        return ck.manifest(os.path.join(d, REL)), open(os.path.join(d, REL, "ledger.tsv")).read() if os.path.exists(os.path.join(d, REL, "ledger.tsv")) else None
    finally:
        shutil.rmtree(d, ignore_errors=True)

def t1(tmp):
    remote = new_remote(tmp); d, e = env(tmp, "t1", remote); common, ck = load_modules(e)
    c = FakeClient()
    common.run_jobs("t1", jobs(45), os.path.join(d, "raw-t1.jsonl"), c, "claude-haiku-5-5", {}, 30.0)
    local = ck.manifest(d)
    for b in (DATAB, DEV):
        m, ledger = clone_manifest(remote, b, ck)
        assert m == local, f"{b}: remote manifest differs from local"
    assert c.calls == 45 and local["n_ids"] == 45 and ck.manifest_lines(os.path.join(d, "usage.jsonl")) == 45
    assert ledger == "hand-edited\n", "hand-edited files on the dev branch must never be touched"
    print("T1 ok: 45 calls · both branches verified (sha256, id set, money) · hand-edited ledger untouched ·", local["usd"], "USD")

def t2(tmp):
    remote = new_remote(tmp); d, e = env(tmp, "t2", remote); common, ck = load_modules(e)
    hook = os.path.join(remote, "hooks", "pre-receive")
    open(hook, "w").write("#!/bin/sh\nif [ -f %s/REJECT ]; then echo rejected >&2; exit 1; fi\nexit 0\n" % tmp); os.chmod(hook, 0o755)
    c = FakeClient()
    state = {"batches": 0}
    orig = common.persist
    def persist(msg):
        state["batches"] += 1
        if state["batches"] == 3: open(os.path.join(tmp, "REJECT"), "w").write("x")
        return orig(msg)
    try:
        common.run_jobs("t2", jobs(100), os.path.join(d, "raw-t2.jsonl"), c, "claude-haiku-5-5", {}, 30.0, persist_fn=persist)
        raise AssertionError("the run should have stopped")
    except SystemExit as stop:
        assert "NO further paid requests" in str(stop)
    assert c.calls == 60, f"calls after the failed save must be zero: {c.calls}"
    assert os.path.isdir(e["TRAIN_EMERGENCY_DIR"]) and os.listdir(e["TRAIN_EMERGENCY_DIR"]), "emergency copy missing"
    os.remove(os.path.join(tmp, "REJECT"))
    print("T2 ok: push rejected at batch 3 → stopped, 60 calls total (0 after the failed save), emergency copy kept")

def t3(tmp):
    remote = new_remote(tmp); d, e = env(tmp, "t3", remote); common, ck = load_modules(e)
    c = FakeClient()
    real = ck.verify_remote
    n = {"v": 0}
    def bad(branch, m):
        n["v"] += 1
        return (False, "injected mismatch") if n["v"] >= 5 else real(branch, m)
    ck.verify_remote = bad
    try:
        common.run_jobs("t3", jobs(100), os.path.join(d, "raw-t3.jsonl"), c, "claude-haiku-5-5", {}, 30.0)
        raise AssertionError("the run should have stopped")
    except SystemExit:
        pass
    assert c.calls == 60, f"calls must stop with the failed batch (60): {c.calls}"
    print(f"T3 ok: injected verify mismatch → stopped after {c.calls} calls (the failing batch), none afterwards")

def t4(tmp):
    remote = new_remote(tmp); d, e = env(tmp, "t4a", remote)
    log = os.path.join(tmp, "paid.log")
    code = textwrap.dedent(f"""
        import os, sys
        sys.path.insert(0, {HERE!r})
        import common, test_faults as T
        c = T.FakeClient(die_at=45, log={log!r})
        common.run_jobs("t4", T.jobs(100), os.path.join({d!r}, "raw-t4.jsonl"), c, "claude-haiku-5-5", {{}}, 30.0)
    """)
    r = subprocess.run([sys.executable, "-c", code], env=e, capture_output=True, text=True)
    assert r.returncode == 9, r.stderr[-300:]
    first = [l.strip() for l in open(log)]
    assert 41 <= len(first) <= 60, len(first)   # threads race at the kill: the in-flight batch had issued this many calls
    # fresh runner: empty data dir, restore from the verified remote, resume
    d2, e2 = env(tmp, "t4b", remote)
    common, ck = load_modules(e2)
    assert ck.restore()
    saved = ck.manifest(d2)["n_ids"]
    assert saved == 40, f"the two completed batches must be restored: {saved}"
    c2 = FakeClient(log=log)
    common.run_jobs("t4", jobs(100), os.path.join(d2, "raw-t4.jsonl"), c2, "claude-haiku-5-5", {}, 30.0)
    allpaid = [l.strip() for l in open(log)]
    dup = len(allpaid) - len(set(allpaid))
    assert c2.calls == 60 and dup == len(first) - 40 <= 20, (c2.calls, dup, len(first))
    assert not set(c2.keys) & set(first[:40]), "a saved request was paid for again"
    m, _ = clone_manifest(remote, DATAB, ck)
    assert m["n_ids"] == 100
    print(f"T4 ok: runner killed in batch 3 → fresh runner restored 40 verified ids, re-paid only the in-flight batch ({dup} repeated of 20 max), final 100 ids verified")

def t5(tmp):
    remote = new_remote(tmp); d, e = env(tmp, "t5", remote); common, ck = load_modules(e)
    common.run_jobs("t5", jobs(25), os.path.join(d, "raw-t5.jsonl"), FakeClient(), "claude-haiku-5-5", {}, 30.0)
    w = tempfile.mkdtemp(); sh("git", "clone", "-q", "-b", DATAB, "file://" + remote, w)
    p = os.path.join(w, REL, "raw-t5.jsonl"); open(p, "a").write('{"key": "forged", "reply": "x"}\n')
    sh("git", "add", "-A", cwd=w); sh("git", "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "tamper", cwd=w); sh("git", "push", "-q", "origin", "HEAD:" + DATAB, cwd=w)
    d2, e2 = env(tmp, "t5b", remote); common2, ck2 = load_modules(e2)
    assert ck2.restore() is False, "a tampered data branch must be refused"
    print("T5 ok: tampered data branch (manifest ≠ files) refused by restore")

def t6(tmp):
    remote = new_remote(tmp); d, e = env(tmp, "t6", remote); common, ck = load_modules(e)
    c = FakeClient()
    _, stopped = common.run_jobs("t6", jobs(100), os.path.join(d, "raw-t6.jsonl"), c, "claude-haiku-5-5", {}, 0.03)
    spent = common.spent_total()
    assert stopped and spent <= 0.03, (stopped, spent)
    print(f"T6 ok: cap $0.03 → stopped after {c.calls} calls, spent ${spent:.4f}")

if __name__ == "__main__":
    tmp = tempfile.mkdtemp(prefix="faults-")
    try:
        for t in (t1, t2, t3, t4, t5, t6):
            os.makedirs(os.path.join(tmp, t.__name__))
            t(os.path.join(tmp, t.__name__))
        print("PASS: persistence fault injection (6 scenarios, 0 API cost)")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
