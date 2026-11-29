"""Build a dashboard-pasteable Worker and additive D1 migration from a verified source."""
import argparse
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WORKER = ROOT / "worker"
BASE_SHA256 = "ec2fdba6acbbe4854ca76982ee7d30038af7858eacae214864691491b0b55d66"


def splice(source, old, new):
    if source.count(old) != 1:
        raise SystemExit("Worker patch anchor changed. Review the live source and rebase the integration.")
    return source.replace(old, new, 1)


def build(base):
    if hashlib.sha256(base).hexdigest() != BASE_SHA256:
        raise SystemExit("Worker base differs from GitHub 1f34cfdf. Preserve its changes and rebase the integration.")
    source = base.decode()
    source = splice(source, 'AND (SELECT COALESCE(SUM(amount),0) FROM ledger WHERE provider=?) + ? <= ?`)',
        '''AND (SELECT COALESCE(SUM(amount),0) FROM ledger WHERE provider=?) + ? <= ?
       AND (? = 0 OR (SELECT COALESCE(SUM(amount),0) FROM ledger WHERE note LIKE 'AIROOM-v1.5:%') + ? <= 1.0 + 1e-9)`)''')
    source = splice(source, 'cost, capMine + 1e-9).run();',
        'cost, capMine + 1e-9, note.startsWith("AIROOM-v1.5:") ? 1 : 0, cost).run();')
    source = splice(source, 'return { id: r.meta.last_row_id, p };', 'return { id: r.meta.last_row_id, p, cost, studio: note.startsWith("AIROOM-v1.5:") };')
    source = splice(source, '''  await env.DB.prepare("UPDATE ledger SET amount=MIN(amount,?), state='settled' WHERE id=?").bind(actual, rsv.id).run();''',
        '''  const sql = rsv.studio ? "UPDATE ledger SET amount=?,state='settled' WHERE id=?"
    : "UPDATE ledger SET amount=MIN(amount,?),state='settled' WHERE id=?";
  await env.DB.prepare(sql).bind(actual, rsv.id).run();
  return actual;''')
    source = splice(source, 'async function callReal(env, which, system, user, maxOut, note) {\n  const cfg = realConfig(env)[which];\n  const rsv = await reserve(env, which, cfg.model, 3000, maxOut, note);',
        '''async function callReal(env, which, system, user, maxOut, note, options = {}) {
  const studio = options.studio === true;
  const cfg = studio ? studioProvider(env, which) : realConfig(env)[which];
  if (!cfg) throw new ConfigError("AI 未啟用");
  const providerLabel = which === "openai" ? "GPT" : "Claude";
  const maximum = studio ? 6000 : 3000;
  const rsv = await reserve(env, which, cfg.model, maximum, maxOut, note);''')
    begin = '''      body: JSON.stringify({ model: cfg.model, max_tokens: maxOut, system, messages: [{ role: "user", content: user }] }) });'''
    rep = '''      ...(studio ? { signal: AbortSignal.timeout(options.timeoutMs ?? 18000) } : {}),
      body: JSON.stringify({ model: cfg.model, max_tokens: maxOut, system, messages: [{ role: "user", content: user }] }) });'''
    source = splice(source, begin, rep)
    source = splice(source, '''  let text, tin, tout;
  if (which''','''  let text, tin, tout, stopReason;
  try {
  if (which''')
    source = splice(source, '''  await settle(env, rsv, tin, tout);
  try { return JSON.parse(text); } catch { return { abstain: true, verdict: "reject", reason: "模型沒有回傳 JSON", reasons: ["非 JSON 回覆"] }; }''','''  const measured = Number.isSafeInteger(tin) && Number.isSafeInteger(tout);
  if (studio && !measured) throw new StudioFailure("api_error", providerLabel + " API 回覆缺少可核對的帳務用量。");
  const actual = await settle(env, rsv, tin, tout);
  if (studio) {
    const usage = { requests: 1, tokens: { input_tokens: tin, output_tokens: tout }, costUsd: actual, ledgerState: "settled", stopReason };
    const rawReply = text.slice(0, 16000);
    if (stopReason === "max_tokens")
      throw Object.assign(new StudioFailure("response_truncated", providerLabel + " 回覆達到輸出上限，內容已截斷。", { rawReply }), { studioUsage: usage });
    let answer;
    try { answer = JSON.parse(text.trim().replace(/^```(?:json)?\\s*|\\s*```$/g, "")); }
    catch {
      throw Object.assign(new StudioFailure("invalid_json", providerLabel + " 回覆的 JSON 格式無法讀取。", { rawReply }), { studioUsage: usage });
    }
    return { answer, usage, rawReply };
  }
  try { return JSON.parse(text); } catch { return { abstain: true, verdict: "reject", reason: "模型沒有回傳 JSON", reasons: ["非 JSON 回覆"] }; }
  } catch (caught) {
    if (!studio) throw caught;
    const error = caught instanceof StudioFailure ? caught :
      new StudioFailure("api_error", providerLabel + " API 連線失敗或回覆格式異常。");
    if (!error.studioUsage)
      error.studioUsage = { requests: 1, tokens: null, reservedUsd: rsv.cost, ledgerState: "reserved" };
    throw error;
  }''')
    source = splice(source, '    if (!r.ok) throw new Error("Anthropic HTTP " + r.status);',
        '''    if (!r.ok) {
      if (studio) throw new StudioFailure("api_error", "Claude API 錯誤（HTTP " + r.status + "）。");
      throw new Error("Anthropic HTTP " + r.status);
    }''')
    source = splice(source, '    if (!r.ok) throw new Error("OpenAI HTTP " + r.status);',
        '''    if (!r.ok) {
      if (studio) throw new StudioFailure("api_error", "GPT API 錯誤（HTTP " + r.status + "）。");
      throw new Error("OpenAI HTTP " + r.status);
    }''')
    source = splice(source, 'body: JSON.stringify({ model: cfg.model, max_completion_tokens: maxOut,',
        '''...(studio ? { signal: AbortSignal.timeout(options.timeoutMs ?? 18000) } : {}),
      body: JSON.stringify({ model: cfg.model, max_completion_tokens: maxOut,''')
    source = splice(source, 'const d = await r.json(); text = d.choices[0].message.content; tin = d.usage?.prompt_tokens ?? 3000; tout = d.usage?.completion_tokens ?? maxOut;',
        '''const d = await r.json(); text = d.choices[0].message.content || "";
    stopReason = d.choices[0].finish_reason === "length" ? "max_tokens" : d.choices[0].finish_reason ?? null;
    tin = d.usage?.prompt_tokens ?? (studio ? null : 3000); tout = d.usage?.completion_tokens ?? (studio ? null : maxOut);''')
    source = splice(source, 'text = (d.content || []).filter',
        'stopReason = typeof d.stop_reason === "string" ? d.stop_reason.slice(0, 40) : null; text = (d.content || []).filter')
    source = splice(source, 'tin = d.usage?.input_tokens ?? 3000; tout = d.usage?.output_tokens ?? maxOut;',
        'tin = d.usage?.input_tokens ?? (studio ? null : 3000); tout = d.usage?.output_tokens ?? (studio ? null : maxOut);')
    source = splice(source, 'async fetch(req, env) {', 'async fetch(req, env, ctx) {')
    source = splice(source, '    try { return await handle(req, env, url); }',
        '''    if (req.method === "GET" && url.pathname === "/studio") return Response.redirect(new URL("/studio/", url), 302);
    if (req.method === "GET" && url.pathname.startsWith("/studio/")) return studioAsset(url.pathname);
    try {
      if (url.pathname.startsWith("/api/studio/")) return await studioRoute(req, env, ctx, url);
      return await handle(req, env, url);
    }''')
    dist = ROOT / "dist"
    assets = {file.name: file.read_text() for file in sorted(dist.iterdir()) if file.suffix in {".js", ".css", ".html"} and file.name != "resolver.js"}
    modules = "\n".join((dist / name).read_text() for name in ["catalog.js", "poe-catalog.js", "poe-named.js", "handoff-knowledge.js", "handoff.js", "core.js", "research-data.js", "research.js", "plan.js", "resolver.js"])
    return "\n".join([source, modules, (WORKER / "studio-v15.js").read_text(),
                      "const STUDIO_ASSETS = " + json.dumps(assets, ensure_ascii=False) + ";\n"])


def production_overlay(directory, assembled, output):
    entry = directory / "worker-v1.5.mjs"
    legacy = directory / "teach-room-legacy.mjs"
    if hashlib.sha256(entry.read_bytes()).hexdigest() != "e572e1413d1f9abad206823b11b732310a223bcd887a746ff404784ce9d2dc17":
        raise SystemExit("Production base must be the approved 108996c9 entry module")
    if hashlib.sha256(legacy.read_bytes()).hexdigest() != "26bd0d85328cf1444e53baec363c29cbc32f61dae6ee7cdde3aa0fe1c7419546":
        raise SystemExit("Production classroom module differs from the approved backup")
    before = entry.read_text()
    start = "async function callReal("
    body = "async function body("
    modules = "globalThis.RoomCatalog="
    (output / legacy.name).write_bytes(legacy.read_bytes())
    return (
        before[:before.index(start)]
        + assembled[assembled.index(start):assembled.index("async function askModel")]
        + before[before.index(body):before.index(modules)]
        + assembled[assembled.index(modules):]
    )


def sql_value(value):
    return "'" + value.replace("'", "''") + "'"


def migration():
    proof = json.loads((ROOT / "tests/v14-live.json").read_text())["delta"]
    seed = (ROOT / "dist/verified-knowledge.js").read_text().split("=", 1)[1].strip().removesuffix(";")
    if json.loads(seed) != proof:
        raise SystemExit("The hosted and Worker knowledge snapshots differ.")
    result = [(WORKER / "studio-v15.sql").read_text()]
    for event in proof:
        if (event["state"], event["operation"], event["game"]) != ("verified", "upsert", "poe1"):
            raise SystemExit("Invalid evidence event")
        values = [event["collection"], event["key"], json.dumps(event["rule"], ensure_ascii=False, separators=(",", ":")),
                  json.dumps(event["sources"]), "v1.4-verified-export", event["catalogVersion"]]
        result.append("INSERT OR IGNORE INTO airoom_v15_knowledge(collection,rule_key,rule_json,sources_json,source,catalog_version) VALUES("
                      + ",".join(map(sql_value, values)) + ");")
    return "\n".join(result) + "\n"


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("verified_worker", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--production-base", type=Path)
    args = parser.parse_args()
    result = build(args.verified_worker.read_bytes())
    args.output.mkdir(parents=True, exist_ok=True)
    if args.production_base:
        result = production_overlay(args.production_base, result, args.output)
    (args.output / "worker-v1.5.mjs").write_text(result)
    (args.output / "d1-v1.5.sql").write_text(migration())
