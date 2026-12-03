"""Shared pieces of the smart-search training tools (Issue #13 / #32).

* ONE budget for everything paid: data/usage.jsonl is an append-only log (one line per API call, written the moment the
  reply arrives) and the cap is a TOTAL over that log + the round-1 raw files + data/ledger.tsv ("lost" spend).
  Default cap US$30 (user decision 2026-11-26, includes what round 1 spent). The cap is a limit, not a target.
* Every call is saved immediately (flush); a checkpoint commit/push can run every N calls so an interrupted job loses nothing.
* Resume: callers skip keys that already have a saved reply, so nothing is paid for twice.
"""
import json, os, subprocess, sys, threading, time

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.environ.get("TRAIN_DATA_DIR", os.path.join(HERE, "data"))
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

BATCH = 20   # fail-closed unit: at most this many paid requests are ever in flight before results + ledger are verified remotely

def persist(message):
    """CI only (CHECKPOINT=1): save + verify on the data branch AND the dev branch. Returns (ok, detail)."""
    if os.environ.get("CHECKPOINT") != "1":
        return True, "local run: not persisted"
    import checkpoint as ck
    return ck.save_verified(message)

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
    if schema is None:   # plain text reply, exactly like the app's own call (ClaudeVision.ask)
        return client.messages.create(model=model, max_tokens=max_tokens, messages=[{"role": "user", "content": prompt}])
    return client.messages.create(model=model, max_tokens=max_tokens,
                                  output_config={"effort": "low", "format": {"type": "json_schema", "schema": schema}},
                                  messages=[{"role": "user", "content": prompt}])

def _fsync(f):
    f.flush()
    os.fsync(f.fileno())

class SaveFailed(SystemExit):
    pass

def run_jobs(script, jobs, out_path, client, model, schema, cap, workers=8, max_tokens=8000, est_out=None, limit=0, persist_fn=None):
    """jobs: [{key, prompt, meta, est_out}] → appends {key, request_id, spec_hash, model, usage, usd, meta, reply} to out_path.
    Fail closed: batches of <= BATCH requests; after each batch the replies AND the usage lines are fsynced locally and then
    persisted + verified remotely; if that fails NO new request is sent (SaveFailed). Single writer: only this thread writes.
    The cap is checked against the worst case of the next batch. `limit` caps the total number of requests (acceptance tests)."""
    import concurrent.futures as cf, hashlib
    persist_fn = persist_fn or persist
    done = load_saved(out_path)
    todo = [j for j in jobs if j["key"] not in done]
    if limit:
        todo = todo[:limit]
    spent = spent_total()
    print(f"[{script}] jobs {len(jobs)} · already saved {len(jobs) - len([j for j in jobs if j['key'] not in done])} · to do {len(todo)} · spent so far ${spent:.4f} of ${cap:.2f}", flush=True)
    stopped = False
    usage_path = os.path.join(DATA, "usage.jsonl")
    os.makedirs(DATA, exist_ok=True)
    for c in range(0, len(todo), BATCH):
        batch = todo[c:c + BATCH]
        worst = sum(cost(model, int(len(j["prompt"]) / 1.2) + 200, int(j.get("est_out") or est_out or 3000) * 1.6) for j in batch)
        if spent + worst > cap:
            print(f"[{script}] budget guard: spent ${spent:.4f} + worst case ${worst:.4f} of the next {len(batch)} could pass ${cap:.2f} → stop", flush=True)
            stopped = True
            break
        results = []
        with cf.ThreadPoolExecutor(min(workers, len(batch))) as pool:
            futs = {pool.submit(call, client, model, j["prompt"], schema, max_tokens): j for j in batch}
            for fut in cf.as_completed(futs):
                j = futs[fut]
                try:
                    results.append((j, fut.result(), None))
                except Exception as e:
                    results.append((j, None, f"{type(e).__name__}: {str(e)[:120]}"))
        # single writer: results + their usage lines go to disk together, fsynced, BEFORE anything else happens
        with open(out_path, "a", encoding="utf-8") as out, open(usage_path, "a", encoding="utf-8") as ulog:
            for j, resp, err in sorted(results, key=lambda r: r[0]["key"]):
                if resp is None:
                    print(f"[{script}] {j['key']}: failed ({err}) — nothing saved", flush=True)
                    continue
                usd = cost(model, resp.usage.input_tokens, resp.usage.output_tokens)
                spent += usd
                status = "ok" if resp.stop_reason == "end_turn" else resp.stop_reason
                rid = getattr(resp, "id", "") or ""
                h = hashlib.sha256(j["prompt"].encode()).hexdigest()[:16]
                ulog.write(json.dumps({"t": int(time.time()), "script": script, "key": j["key"], "request_id": rid, "spec_hash": h, "model": model,
                                       "tin": resp.usage.input_tokens, "tout": resp.usage.output_tokens, "usd": round(usd, 6), "status": status}) + "\n")
                if status != "ok":
                    print(f"[{script}] {j['key']}: stop_reason={resp.stop_reason}, reply dropped (usage counted)", flush=True)
                    continue
                text = "".join(b.text for b in resp.content if b.type == "text")
                out.write(json.dumps({"key": j["key"], "request_id": rid, "spec_hash": h, "model": model, "usage": [resp.usage.input_tokens, resp.usage.output_tokens],
                                      "usd": round(usd, 6), "status": status, "meta": j.get("meta"), "reply": text}, ensure_ascii=False) + "\n")
                done[j["key"]] = True
            _fsync(out); _fsync(ulog)
        ok, why = persist_fn(f"Search training batch ({script} {c // BATCH + 1})")
        print(f"[{script}] batch {c // BATCH + 1}/{(len(todo) + BATCH - 1) // BATCH} · spent ${spent:.4f} · save: {'OK ' if ok else 'FAILED '}{why}", flush=True)
        if not ok:
            try:
                import checkpoint as ck
                print(f"[{script}] emergency copy kept at {ck.emergency_backup(why)}", flush=True)
            except Exception as e:
                print(f"[{script}] emergency copy failed: {e}", flush=True)
            raise SaveFailed(f"[{script}] results could not be saved and verified remotely — NO further paid requests were sent. {why}")
    return done, stopped
