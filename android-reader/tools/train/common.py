"""Shared pieces of the smart-search training tools (Issue #13 / #32).

* ONE budget for everything paid: data/usage.jsonl is an append-only log (one line per API call, written the moment the
  reply arrives) and the cap is a TOTAL over that log + the round-1 raw files + data/ledger.tsv ("lost" spend).
  Default cap US$30 (user decision 2026-11-26, includes what round 1 spent). The cap is a limit, not a target.
* Every call is saved immediately (flush); a checkpoint commit/push can run every N calls so an interrupted job loses nothing.
* Resume: callers skip keys that already have a saved reply, so nothing is paid for twice.
"""
import json, os, subprocess, sys, threading, time

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "data")
OUT = os.path.join(HERE, "out")
ASSETS = os.path.join(HERE, "..", "..", "assets", "itemdb")
PRICES = {"claude-haiku-5-5": (0.10, 0.50), "claude-sonnet-5-5": (2.00, 10.00)}   # USD per million tokens
DEFAULT_CAP = 30.0
_lock = threading.Lock()

def cost(model, tin, tout):
    pi, po = PRICES[model]
    return (tin * pi + tout * po) / 1e6

def spent_total():
    """Everything paid so far: usage.jsonl + round-1 raw files (they predate usage.jsonl) + ledger 'lost' lines."""
    total = 0.0
    path = os.path.join(DATA, "usage.jsonl")
    if os.path.exists(path):
        for l in open(path, encoding="utf-8"):
            if l.strip():
                total += json.loads(l)["usd"]
    for name in ("raw-aliases.jsonl", "raw-compound.jsonl"):   # round 1 (before usage.jsonl existed)
        p = os.path.join(DATA, name)
        if os.path.exists(p):
            for l in open(p, encoding="utf-8"):
                if l.strip():
                    r = json.loads(l)
                    total += cost(r["model"] if r["model"] in PRICES else "claude-haiku-5-5", r["usage"][0], r["usage"][1])
    led = os.path.join(DATA, "ledger.tsv")
    if os.path.exists(led):
        for l in open(led, encoding="utf-8"):
            f = l.rstrip("\n").split("\t")
            if len(f) >= 3 and f[0] == "lost":
                total += float(f[2])
    return total

def log_usage(script, model, tin, tout, key):
    usd = cost(model, tin, tout)
    with _lock:
        os.makedirs(DATA, exist_ok=True)
        with open(os.path.join(DATA, "usage.jsonl"), "a", encoding="utf-8") as f:
            f.write(json.dumps({"t": int(time.time()), "script": script, "model": model, "tin": tin, "tout": tout, "usd": round(usd, 6), "key": key}) + "\n")
            f.flush()
    return usd

_since_checkpoint = [0]
def checkpoint(every=60, force=False):
    """Commit + push data/ so an interrupted job keeps what it paid for (only inside CI: CHECKPOINT=1)."""
    if os.environ.get("CHECKPOINT") != "1":
        return
    with _lock:
        _since_checkpoint[0] += 1
        if not force and _since_checkpoint[0] < every:
            return
        _since_checkpoint[0] = 0
    try:
        root = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
        subprocess.run(["git", "add", "android-reader/tools/train/data"], cwd=root, check=False)
        if subprocess.run(["git", "diff", "--cached", "--quiet"], cwd=root).returncode != 0:
            subprocess.run(["git", "-c", "user.name=github-actions[bot]", "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com",
                            "commit", "-qm", "Search training checkpoint (saved replies + usage log)"], cwd=root, check=False)
            for _ in range(3):
                if subprocess.run(["git", "pull", "--rebase", "--autostash", "-q", "origin", "claude/exile-appraiser-android-59eiil"], cwd=root).returncode == 0 \
                        and subprocess.run(["git", "push", "-q", "origin", "HEAD:claude/exile-appraiser-android-59eiil"], cwd=root).returncode == 0:
                    break
    except Exception as e:   # a failed checkpoint must never lose the run
        print("checkpoint failed:", e, file=sys.stderr)

def load_saved(path):
    done = {}
    if os.path.exists(path):
        for l in open(path, encoding="utf-8"):
            if l.strip():
                r = json.loads(l)
                done[r["key"]] = r
    return done

def make_client():
    key = os.environ.get("ANTHROPIC_API_KEY")
    if not key:
        sys.exit("ANTHROPIC_API_KEY is not set")
    import anthropic
    return anthropic.Anthropic(api_key=key, base_url="https://api.anthropic.com", max_retries=5)   # only api.anthropic.com

def call(client, model, prompt, schema, max_tokens=8000):
    return client.messages.create(model=model, max_tokens=max_tokens,
                                  output_config={"effort": "low", "format": {"type": "json_schema", "schema": schema}},
                                  messages=[{"role": "user", "content": prompt}])

def run_jobs(script, jobs, out_path, client, model, schema, cap, workers=8, max_tokens=8000, est_out=None):
    """jobs: [{key, prompt, meta}] → appends {key, model, usage, meta, reply} to out_path as each reply arrives.
    Stops (never overspends) when the next batch could cross `cap`. Returns (done, stopped_for_budget)."""
    import concurrent.futures as cf
    done = load_saved(out_path)
    todo = [j for j in jobs if j["key"] not in done]
    spent = spent_total()
    print(f"[{script}] jobs {len(jobs)} · already saved {len(jobs) - len(todo)} · spent so far ${spent:.4f} of ${cap:.2f}", flush=True)
    stopped = False
    with open(out_path, "a", encoding="utf-8") as out:
        for c in range(0, len(todo), workers):
            chunk = todo[c:c + workers]
            worst = sum(cost(model, int(len(j["prompt"]) / 1.2) + 200, int(j.get("est_out") or est_out or 3000) * 1.6) for j in chunk)
            if spent + worst > cap:
                print(f"[{script}] budget guard: spent ${spent:.4f}, next {len(chunk)} requests could exceed ${cap:.2f} → stop", flush=True)
                stopped = True
                break
            with cf.ThreadPoolExecutor(workers) as pool:
                futs = {pool.submit(call, client, model, j["prompt"], schema, max_tokens): j for j in chunk}
                for fut in cf.as_completed(futs):
                    j = futs[fut]
                    try:
                        resp = fut.result()
                    except Exception as e:
                        print(f"[{script}] {j['key']}: failed ({type(e).__name__}) — not saved, not charged by us", flush=True)
                        continue
                    spent += log_usage(script, model, resp.usage.input_tokens, resp.usage.output_tokens, j["key"])
                    if resp.stop_reason != "end_turn":
                        print(f"[{script}] {j['key']}: stop_reason={resp.stop_reason}, reply dropped (usage counted)", flush=True)
                        continue
                    text = "".join(b.text for b in resp.content if b.type == "text")
                    out.write(json.dumps({"key": j["key"], "model": model, "usage": [resp.usage.input_tokens, resp.usage.output_tokens],
                                          "meta": j.get("meta"), "reply": text}, ensure_ascii=False) + "\n")
                    out.flush()
                    done[j["key"]] = True
                    checkpoint()
            print(f"[{script}] {min(c + workers, len(todo))}/{len(todo)} · spent ${spent:.4f}", flush=True)
    checkpoint(force=True)
    return done, stopped
