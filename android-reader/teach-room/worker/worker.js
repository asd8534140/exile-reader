// 教學聊天室 Worker（單檔，Cloudflare Workers Free + D1）。聊天／持久化／佇列／API／預算。
// Java 驗證不在這裡：小克在工作階段離線取案件（/api/admin/*）、跑 App 解析核心後回寫結果。
// 預設 Mock（零費用）。真實 API 需 ROOM_REAL_API=1＋金鑰＋模型 ID＋prices 表官方價格；缺設定一律明確報錯，不退回 Mock。
// CPU 限制 10ms/request：不做重運算，查詢都有索引與 LIMIT。
const TOTAL_CAP = 5.0, PROVIDER_CAP = { openai: 2.0, anthropic: 2.0 }, RESERVE_POOL = 1.0;
const MAX_BODY = 8192, RATE_PER_MIN = 30, SKEW = 300;
const enc = new TextEncoder();

const json = (obj, status = 200) => new Response(JSON.stringify(obj), {
  status, headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" } });

async function sha(s) { return new Uint8Array(await crypto.subtle.digest("SHA-256", enc.encode(s))); }
async function safeEqual(a, b) {
  const x = await sha(a), y = await sha(b); let d = 0;
  for (let i = 0; i < x.length; i++) d |= x[i] ^ y[i];
  return d === 0;
}

// ---------------------------------------------------------------- 身分／防重放／限流（nonce 與限流都在 D1，跨請求有效）
async function authorize(req, env, role) {
  const secret = role === "admin" ? env.ADMIN_TOKEN : env.ROOM_TOKEN;
  if (!secret) return `伺服器沒有設定 ${role === "admin" ? "ADMIN_TOKEN" : "ROOM_TOKEN"}`;
  if (!(await safeEqual(req.headers.get("Authorization") || "", "Bearer " + secret))) return "未授權";
  const nonce = req.headers.get("X-Nonce") || "", ts = parseFloat(req.headers.get("X-Time") || "");
  const now = Date.now() / 1000;
  if (!(Math.abs(now - ts) <= SKEW) || nonce.length < 8 || nonce.length > 64) return "請求過期或 nonce 無效";
  const ins = await env.DB.prepare("INSERT OR IGNORE INTO nonces(nonce,ts) VALUES(?,?)").bind(role + ":" + nonce, now).run();
  if (!ins.meta.changes) return "重放的請求";
  const bucket = role + ":" + Math.floor(now / 60);
  await env.DB.prepare("INSERT INTO rate(bucket,n) VALUES(?,1) ON CONFLICT(bucket) DO UPDATE SET n=n+1").bind(bucket).run();
  const n = (await env.DB.prepare("SELECT n FROM rate WHERE bucket=?").bind(bucket).first()).n;
  if (n > (parseInt(env.RATE_PER_MIN || "", 10) || RATE_PER_MIN)) return "請求太頻繁";
  if (Math.random() < 0.02) {   // 偶爾清理舊資料，維持小表
    await env.DB.batch([env.DB.prepare("DELETE FROM nonces WHERE ts<?").bind(now - 900),
      env.DB.prepare("DELETE FROM rate WHERE bucket NOT LIKE ?").bind("%:" + Math.floor(now / 60))]);
  }
  return null;
}

// ---------------------------------------------------------------- 預算：單一 SQL 敘述原子預留；未知價格拒絕；失敗也計帳
class BudgetError extends Error {}
async function reserve(env, provider, model, maxIn, maxOut, note) {
  const p = await env.DB.prepare("SELECT * FROM prices WHERE key=?").bind(`${provider}/${model}`).first();
  if (!p || !p.verified_on || !p.source) throw new BudgetError(`${provider}/${model} 沒有已核實的官方價格，拒絕呼叫`);
  const cost = (maxIn * p.in_per_mtok + maxOut * p.out_per_mtok) / 1e6;
  const useReserve = env.ROOM_USE_RESERVE === "1";
  const capTotal = useReserve ? TOTAL_CAP : TOTAL_CAP - RESERVE_POOL;
  const capMine = (PROVIDER_CAP[provider] || 0) + (useReserve ? RESERVE_POOL : 0);
  const r = await env.DB.prepare(
    `INSERT INTO ledger(ts,provider,model,amount,state,note)
     SELECT ?,?,?,?, 'reserved', ?
     WHERE (SELECT COALESCE(SUM(amount),0) FROM ledger) + ? <= ?
       AND (SELECT COALESCE(SUM(amount),0) FROM ledger WHERE provider=?) + ? <= ?`)
    .bind(Date.now() / 1000, provider, model, cost, note, cost, capTotal + 1e-9, provider, cost, capMine + 1e-9).run();
  if (!r.meta.changes) throw new BudgetError(`額度不足（本次最多 ${cost.toFixed(4)}，總上限 ${capTotal}，${provider} 上限 ${capMine}）`);
  return { id: r.meta.last_row_id, p };
}
async function settle(env, rsv, tin, tout) {
  const actual = (tin * rsv.p.in_per_mtok + tout * rsv.p.out_per_mtok) / 1e6;
  await env.DB.prepare("UPDATE ledger SET amount=MIN(amount,?), state='settled' WHERE id=?").bind(actual, rsv.id).run();
}
async function budgetSummary(env) {
  const rows = (await env.DB.prepare("SELECT provider, COALESCE(SUM(amount),0) s, COUNT(*) c FROM ledger GROUP BY provider").all()).results;
  let spent = 0; const by = {};
  for (const r of rows) { spent += r.s; by[r.provider] = { spent: +r.s.toFixed(6), calls: r.c }; }
  return { total_cap: TOTAL_CAP, spent: +spent.toFixed(6), by_provider: by };
}

// ---------------------------------------------------------------- 模型提供者
class ConfigError extends Error {}
const PROPOSER_SYSTEM = "你是台灣繁中《流亡黯道》交易詞綴助理。只輸出 JSON。玩家句子裡有一個本機規則不認得的詞(term)，請判斷它的意思，只能從提供的官方候選(stats / rarities / categories)中挑一個值，不得自創 ID。不確定、候選沒有、或有歧義就棄權。格式：{\"abstain\":bool,\"reason\":str,\"kind\":\"stat|rarity|category|ignore\",\"value\":官方ID或選項,\"concept\":簡短概念,\"comparison\":\">=|<=|=\",\"source_note\":依據,\"unresolved\":未解部分}";
const REVIEWER_SYSTEM = "你是獨立審查員。只輸出 JSON。檢查提案：值是否在官方候選內、語意是否符合句子、有沒有過度猜測。格式：{\"verdict\":\"approve|reject|unsure\",\"reasons\":[str]}";

function mockComplete(env, role, ctx) {
  const cands = (ctx.stats || []).map(c => c.id);
  if (role === "proposer") {
    let k = null; try { k = env.MOCK_KNOWLEDGE ? JSON.parse(env.MOCK_KNOWLEDGE)[ctx.term] : null; } catch { /* 測試用變數，格式錯就忽略 */ }
    if (k === "abstain") return { abstain: true, reason: "mock: 指定棄權", kind: null, value: null };
    if (k && typeof k === "object") return { abstain: false, kind: k.kind, value: k.value, concept: k.concept || ctx.term, comparison: ">=", source_note: "mock knowledge", unresolved: "" };
    if (!cands.length) return { abstain: true, reason: "候選不足，不強選", kind: null, value: null };
    return { abstain: false, kind: "stat", value: cands[0], concept: ctx.term, comparison: ">=", source_note: "mock: top official candidate", unresolved: "" };
  }
  const p = ctx.candidate || {};
  const ok = !p.abstain && ((p.kind === "stat" && cands.includes(p.value)) ||
    (p.kind === "rarity" && (ctx.rarities || []).some(r => r.option === p.value)) ||
    (p.kind === "category" && (ctx.categories || []).some(r => r.option === p.value)));
  return { verdict: ok ? "approve" : "reject", reasons: ok ? [] : ["提案值不在官方候選內或已棄權"] };
}

function realConfig(env) {
  if (env.ROOM_REAL_API !== "1") return null;
  const need = ["OPENAI_API_KEY", "OPENAI_MODEL", "ANTHROPIC_API_KEY", "ANTHROPIC_MODEL"];
  const missing = need.filter(k => !env[k]);
  if (missing.length) throw new ConfigError("已要求真實 API 模式，但缺少設定：" + missing.join(", ") + "（不會退回 Mock，請補齊或關閉 ROOM_REAL_API）");
  return { openai: { key: env.OPENAI_API_KEY, model: env.OPENAI_MODEL }, anthropic: { key: env.ANTHROPIC_API_KEY, model: env.ANTHROPIC_MODEL } };
}

async function callReal(env, which, system, user, maxOut, note) {
  const cfg = realConfig(env)[which];
  const rsv = await reserve(env, which, cfg.model, 3000, maxOut, note);   // 呼叫前先預留；丟例外＝預留保留（失敗也計帳）
  let text, tin, tout;
  if (which === "openai") {
    const r = await fetch("https://api.openai.com/v1/chat/completions", { method: "POST",
      headers: { Authorization: "Bearer " + cfg.key, "Content-Type": "application/json" },
      body: JSON.stringify({ model: cfg.model, max_completion_tokens: maxOut, response_format: { type: "json_object" },
        messages: [{ role: "system", content: system }, { role: "user", content: user }] }) });
    if (!r.ok) throw new Error("OpenAI HTTP " + r.status);
    const d = await r.json(); text = d.choices[0].message.content; tin = d.usage?.prompt_tokens ?? 3000; tout = d.usage?.completion_tokens ?? maxOut;
  } else {
    const r = await fetch("https://api.anthropic.com/v1/messages", { method: "POST",
      headers: { "x-api-key": cfg.key, "anthropic-version": "2023-06-01", "Content-Type": "application/json" },
      body: JSON.stringify({ model: cfg.model, max_tokens: maxOut, system, messages: [{ role: "user", content: user }] }) });
    if (!r.ok) throw new Error("Anthropic HTTP " + r.status);
    const d = await r.json(); text = (d.content || []).filter(b => b.type === "text").map(b => b.text).join(""); tin = d.usage?.input_tokens ?? 3000; tout = d.usage?.output_tokens ?? maxOut;
  }
  await settle(env, rsv, tin, tout);
  try { return JSON.parse(text); } catch { return { abstain: true, verdict: "reject", reason: "模型沒有回傳 JSON", reasons: ["非 JSON 回覆"] }; }
}

async function askModel(env, role, ctx, note) {
  const which = role === "proposer" ? "openai" : "anthropic";
  if (realConfig(env)) return callReal(env, which, role === "proposer" ? PROPOSER_SYSTEM : REVIEWER_SYSTEM, JSON.stringify(ctx), 600, note);
  return mockComplete(env, role, ctx);
}

// ---------------------------------------------------------------- 對話與案件
const say = (env, role, content) => env.DB.prepare("INSERT INTO messages(ts,role,content) VALUES(?,?,?)").bind(Date.now() / 1000, role, content).run();
async function getCase(env, id) {
  const r = await env.DB.prepare("SELECT id,ts,sentence,term,status,data FROM cases WHERE id=?").bind(id).first();
  return r ? { id: r.id, ts: r.ts, sentence: r.sentence, term: r.term, status: r.status, data: JSON.parse(r.data) } : null;
}
const saveCase = (env, id, status, data) => env.DB.prepare("UPDATE cases SET status=?, data=? WHERE id=?").bind(status, JSON.stringify(data), id).run();
async function packVersion(env) { return parseInt((await env.DB.prepare("SELECT v FROM meta WHERE k='pack_version'").first()).v, 10); }
const bumpPack = env => env.DB.prepare("UPDATE meta SET v=CAST(v AS INTEGER)+1 WHERE k='pack_version'").run();

async function runProposal(env, c, attach) {
  const ctx = { sentence: c.sentence, term: c.term, stats: attach.stats || [], rarities: attach.rarities || [], categories: attach.categories || [] };
  if (c.data.user_intent) ctx.user_intent = c.data.user_intent;
  const cand = await askModel(env, "proposer", ctx, `propose case ${c.id}`);
  const review = await askModel(env, "reviewer", { ...ctx, candidate: cand }, `review case ${c.id}`);
  Object.assign(c.data, { candidate: cand, review, candidates_offered: ctx.stats, rounds: (c.data.rounds || 0) + 1 });
  const status = cand.abstain ? "abstained" : "awaiting_user";
  await saveCase(env, c.id, status, c.data);
  if (cand.abstain) await say(env, "proposer", `「${c.term}」我不確定，不亂猜：${cand.reason || ""}。請你說明你想搜的是什麼。`);
  else {
    const label = (ctx.stats.find(s => s.id === cand.value) || {}).zh || cand.value;
    await say(env, "proposer", `「${c.term}」是不是指：${cand.kind} → ${label}？（審查：${review.verdict}）請按「對」或告訴我正確的意思（只能更正一次）。⚠ 小克驗證通過前，這條規則不會生效。`);
  }
}

// ---------------------------------------------------------------- 路由
async function body(req) {
  const len = parseInt(req.headers.get("Content-Length") || "0", 10);
  if (len > MAX_BODY) throw Object.assign(new Error("too large"), { status: 413 });
  const t = await req.text();
  if (t.length > MAX_BODY) throw Object.assign(new Error("too large"), { status: 413 });
  return t ? JSON.parse(t) : {};
}

async function handle(req, env, url) {
  const p = url.pathname, m = req.method;
  const admin = p.startsWith("/api/admin/");
  const err = await authorize(req, env, admin ? "admin" : "user");
  if (err) return json({ error: err }, 401);

  if (m === "GET" && p === "/api/messages") {
    const msgs = (await env.DB.prepare("SELECT id,ts,role,content FROM (SELECT * FROM messages ORDER BY id DESC LIMIT 200) ORDER BY id").all()).results;
    let real = false; try { real = !!realConfig(env); } catch (e) { return json({ error: e.message }, 500); }
    return json({ messages: msgs, budget: await budgetSummary(env), real_api: real });
  }
  if (m === "GET" && p === "/api/rulepack") return json(await rulepack(env));
  if (m === "GET" && p === "/api/cases") return json(await myCases(env));   // App 的「教學進度」：最近的案件＋對應規則（不含撤銷碼）
  if (m === "GET" && p === "/api/open") {   // 最新一個需要水水回應的案件
    const r = await env.DB.prepare("SELECT id FROM cases WHERE status IN ('awaiting_user','abstained') ORDER BY id DESC LIMIT 1").first();
    return json({ case: r ? await getCase(env, r.id) : null });
  }
  if (m === "POST" && p === "/api/ask") {
    const b = await body(req); const s = String(b.sentence || "").trim().slice(0, 300);
    if (!s) return json({ error: "bad request: sentence" }, 400);
    await say(env, "user", s);
    const r = await env.DB.prepare("INSERT INTO cases(ts,sentence,term,status,data) VALUES(?,?,?,?,?)").bind(Date.now() / 1000, s, "", "queued", JSON.stringify({ rounds: 0, corrected: false })).run();
    await say(env, "system", "已收到。小克會用 App 的解析核心離線處理（核心解得出來就不問 AI）；有結果會顯示在這裡。");
    return json({ case: { id: r.meta.last_row_id, status: "queued" } });
  }
  if (m === "POST" && p === "/api/confirm") {
    const b = await body(req); const c = await getCase(env, parseInt(b.case, 10));
    if (!c) return json({ error: "no such case" }, 404);
    if (!["awaiting_user", "abstained"].includes(c.status)) return json({ error: "這個案子不在等待確認狀態", status: c.status }, 409);
    if (b.yes && c.status === "awaiting_user") {
      c.data.user_confirmed = true; await saveCase(env, c.id, "confirmed", c.data);
      await say(env, "user", "對，就是這個意思");
      await say(env, "system", "已確認意圖，等小克離線驗證（官方清單、解析核心、全部回歸）。驗證通過前規則不會生效。");
      return json({ status: "confirmed" });
    }
    const intent = String(b.intent || "").slice(0, 200);
    if (!intent) return json({ error: "需要提供你想搜的意思" }, 400);
    if (c.data.corrected) {
      await saveCase(env, c.id, "quarantine", { ...c.data, quarantine_reason: ["更正次數已用完仍未確認"] });
      await say(env, "system", "已更正過一次，這個詞先放進隔離區，不入庫。");
      return json({ quarantined: true });
    }
    c.data.corrected = true; c.data.user_intent = intent;
    await saveCase(env, c.id, "queued_correction", c.data);
    await say(env, "user", "我的意思是：" + intent);
    await say(env, "system", "收到你的更正，等小克重新找官方候選。");
    return json({ status: "queued_correction" });
  }
  if (m === "POST" && p === "/api/revoke") {
    const b = await body(req); const key = String(b.revoke_key || "");
    const r = await env.DB.prepare("UPDATE rules SET status='revoked' WHERE revoke_key=? AND status='verified'").bind(key).run();
    if (r.meta.changes) { await bumpPack(env); await say(env, "system", "已撤銷規則，規則包版本更新。"); }
    return json({ revoked: !!r.meta.changes });
  }
  // ---- 管理（小克離線同步專用，ADMIN_TOKEN）
  if (m === "GET" && p === "/api/admin/pending") {
    const rows = (await env.DB.prepare("SELECT id FROM cases WHERE status IN ('queued','queued_correction','confirmed') ORDER BY id LIMIT 50").all()).results;
    const out = []; for (const r of rows) out.push(await getCase(env, r.id));
    return json({ cases: out });
  }
  if (m === "POST" && p === "/api/admin/attach") {   // 解析核心結果＋官方候選；沒有未解詞就不問 AI
    const b = await body(req); const c = await getCase(env, parseInt(b.case, 10));
    if (!c || !["queued", "queued_correction"].includes(c.status)) return json({ error: "case not attachable" }, 409);
    const left = String(b.leftover || "").trim().slice(0, 60);
    if (!left) {
      await saveCase(env, c.id, "resolved_by_core", { ...c.data, plan_summary: b.plan_summary || "" });
      await say(env, "system", "本機核心已完整解析，不需要問 AI（免費）。" + (b.plan_summary || ""));
      return json({ status: "resolved_by_core" });
    }
    c.term = left; await env.DB.prepare("UPDATE cases SET term=? WHERE id=?").bind(left, c.id).run();
    try { await runProposal(env, c, b); }
    catch (e) {
      if (e instanceof BudgetError || e instanceof ConfigError) { await say(env, "system", "無法呼叫模型：" + e.message); return json({ error: e.message }, e instanceof BudgetError ? 402 : 500); }
      throw e;
    }
    return json({ status: (await getCase(env, c.id)).status });
  }
  if (m === "POST" && p === "/api/admin/verified") {   // 離線驗證結果
    const b = await body(req); const c = await getCase(env, parseInt(b.case, 10));
    if (!c || c.status !== "confirmed") return json({ error: "case not awaiting verification" }, 409);
    if (!b.ok) {
      await saveCase(env, c.id, "quarantine", { ...c.data, quarantine_reason: b.reasons || ["未通過驗證"] });
      await say(env, "system", "沒有通過驗證，先隔離、不入庫：" + (b.reasons || []).join("；"));
      return json({ quarantined: true });
    }
    const rule = b.rule || {};
    const dup = await env.DB.prepare("SELECT kind,value FROM rules WHERE term=? AND status='verified'").bind(rule.t).first();
    if (dup && (dup.kind !== rule.k || dup.value !== rule.v)) {
      await saveCase(env, c.id, "quarantine", { ...c.data, quarantine_reason: [`與已驗證規則衝突（${dup.kind}:${dup.value}），不覆蓋`] });
      await say(env, "system", "與已驗證規則衝突，不覆蓋，先隔離。");
      return json({ quarantined: true, reasons: ["衝突"] });
    }
    const key = Array.from(await sha(`${rule.t}|${rule.k}|${rule.v}|${Date.now()}|${Math.random()}`)).slice(0, 8).map(x => x.toString(16).padStart(2, "0")).join("");
    await env.DB.prepare("INSERT INTO rules(ts,case_id,term,kind,value,label,status,revoke_key,evidence) VALUES(?,?,?,?,?,?, 'verified', ?, ?)")
      .bind(Date.now() / 1000, c.id, rule.t, rule.k, rule.v, rule.l || rule.t, key, JSON.stringify(b.evidence || {}).slice(0, 4000)).run();
    await bumpPack(env); const pv = await packVersion(env);
    await saveCase(env, c.id, "verified", { ...c.data, pack_version: pv });
    await say(env, "system", `驗證通過，已加入規則包 v${pv}。撤銷碼：${key}`);
    return json({ verified: true, revoke_key: key });
  }
  if (m === "POST" && p === "/api/admin/price") {   // 填官方價格（核實日期＋網址必填）
    const b = await body(req);
    if (!b.key || !b.verified_on || !b.source || !(b.in_per_mtok >= 0) || !(b.out_per_mtok >= 0)) return json({ error: "價格需要 key、in/out per Mtok、verified_on、source" }, 400);
    await env.DB.prepare("INSERT INTO prices(key,in_per_mtok,out_per_mtok,verified_on,source) VALUES(?,?,?,?,?) ON CONFLICT(key) DO UPDATE SET in_per_mtok=excluded.in_per_mtok,out_per_mtok=excluded.out_per_mtok,verified_on=excluded.verified_on,source=excluded.source")
      .bind(b.key, b.in_per_mtok, b.out_per_mtok, b.verified_on, b.source).run();
    return json({ ok: true });
  }
  return json({ error: "not found" }, 404);
}

// 教學進度：最近 30 個案件；有規則的附上規則（詞、種類、值、狀態、加入的規則包版本）。只讀、有 LIMIT、不回傳撤銷碼與證據。
async function myCases(env) {
  const rows = (await env.DB.prepare(
    `SELECT c.id, c.ts, c.sentence, c.term, c.status, c.data, r.term AS rt, r.kind AS rk, r.value AS rv, r.label AS rl, r.status AS rs
     FROM cases c LEFT JOIN rules r ON r.id = (SELECT MAX(id) FROM rules WHERE case_id = c.id)
     ORDER BY c.id DESC LIMIT 30`).all()).results;
  return { pack_version: await packVersion(env), cases: rows.map(r => {
    let d = {}; try { d = JSON.parse(r.data); } catch { /* 舊資料 */ }
    const out = { id: r.id, ts: r.ts, sentence: r.sentence, term: r.term, status: r.status };
    if (d.candidate && !d.candidate.abstain) out.proposal = { kind: d.candidate.kind, value: d.candidate.value };
    if (d.quarantine_reason) out.reasons = d.quarantine_reason.slice(0, 3);
    if (r.rt) out.rule = { t: r.rt, k: r.rk, v: r.rv, l: r.rl, status: r.rs, pack_version: d.pack_version || 0 };
    return out;
  }) };
}

// 規則包是完整快照：附上 count／total／complete，App 收到不完整的包會整包拒絕（不再無聲截在 200 條）。
const PACK_LIMIT = 5000;
async function rulepack(env) {
  const total = (await env.DB.prepare("SELECT COUNT(*) AS n FROM rules WHERE status='verified'").first()).n;
  const rows = (await env.DB.prepare("SELECT term,kind,value,label,revoke_key,ts FROM rules WHERE status='verified' ORDER BY id LIMIT ?").bind(PACK_LIMIT).all()).results;
  return { v: 1, terms: rows.map(r => ({ t: r.term, k: r.kind, v: r.value, l: r.label })),
    meta: { pack_version: await packVersion(env), generated: Date.now() / 1000, schema: 1, count: rows.length, total, complete: rows.length === total,
      rules: rows.map(r => ({ term: r.term, revoke_key: r.revoke_key, verified_at: r.ts })) } };
}

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    if (url.protocol === "http:" && !["localhost", "127.0.0.1"].includes(url.hostname)) { url.protocol = "https:"; return Response.redirect(url.toString(), 301); }
    if (req.method === "GET" && (url.pathname === "/" || url.pathname === "/index.html"))
      return new Response(INDEX_HTML, { headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store" } });
    try { return await handle(req, env, url); }
    catch (e) {
      if (e.status === 413) return json({ error: "too large" }, 413);
      if (e instanceof SyntaxError) return json({ error: "bad request: json" }, 400);
      return json({ error: "server error" }, 500);
    }
  },
};
export const __test = { rulepack };

const INDEX_HTML = `<!doctype html>
<html lang="zh-Hant"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>教學聊天室</title>
<style>
:root{--bg:#fff;--fg:#1d1b17;--card:#f4efe8;--me:#d9732b;--line:#d9d0c4}
@media (prefers-color-scheme:dark){:root{--bg:#161412;--fg:#f1ebe3;--card:#24201c;--line:#3a342d}}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--fg);font:16px/1.5 system-ui,sans-serif;display:flex;flex-direction:column;height:100dvh}
header{padding:10px 16px;border-bottom:1px solid var(--line);font-size:14px;display:flex;justify-content:space-between;gap:8px;flex-wrap:wrap}
#log{flex:1;overflow:auto;padding:12px 16px}
.m{margin:8px 0;padding:8px 12px;border-radius:12px;background:var(--card);max-width:92%;white-space:pre-wrap;word-break:break-word}
.m.user{background:var(--me);color:#fff;margin-left:auto}.m small{opacity:.6;display:block;font-size:12px}
.row{display:flex;gap:8px;padding:8px 16px;border-top:1px solid var(--line)}
input{flex:1;font:inherit;padding:10px;border-radius:10px;border:1px solid var(--line);background:var(--bg);color:var(--fg);min-width:0}
button{font:inherit;padding:10px 14px;border-radius:10px;border:0;background:var(--me);color:#fff}button.alt{background:var(--card);color:var(--fg);border:1px solid var(--line)}
</style></head><body>
<header><b>教學聊天室</b><span style="font-size:12px;opacity:.7">規則需小克驗證後才生效</span><span id="bud"></span></header>
<div id="log"></div>
<div class="row" id="act" hidden><button id="yes">對</button><input id="intent" placeholder="不是的話，說你想搜什麼"><button class="alt" id="no">更正</button></div>
<div class="row"><input id="q" placeholder="打一句查詢，例如：戒指 爆傷40以上"><button id="send">送出</button></div>
<script>
let token=localStorage.getItem('room_token')||prompt('請輸入聊天室密碼');if(token)localStorage.setItem('room_token',token);
let curCase=null;
async function api(path,body){
  const h={'Authorization':'Bearer '+token,'X-Nonce':crypto.randomUUID(),'X-Time':String(Date.now()/1000)};
  if(body){h['Content-Type']='application/json'}
  const r=await fetch(path,{method:body?'POST':'GET',headers:h,body:body?JSON.stringify(body):undefined});
  const j=await r.json();if(!r.ok)throw new Error(j.error||r.status);return j;
}
const esc=s=>s.replace(/[&<>]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;'}[c]));
async function refresh(){
  try{const d=await api('/api/messages');
    document.getElementById('log').innerHTML=d.messages.map(m=>\`<div class="m \${m.role}"><small>\${m.role}</small>\${esc(m.content)}</div>\`).join('');
    document.getElementById('bud').textContent=(d.real_api?'真實API ':'Mock ')+'已用 US$'+d.budget.spent.toFixed(3)+' / '+d.budget.total_cap;
    const l=document.getElementById('log');l.scrollTop=l.scrollHeight;
    const o=await api('/api/open');curCase=o.case?o.case.id:null;document.getElementById('act').hidden=!curCase;
  }catch(e){document.getElementById('log').textContent='錯誤：'+e.message}
}
document.getElementById('send').onclick=async()=>{
  const el=document.getElementById('q'),s=el.value.trim();if(!s)return;el.value='';
  try{await api('/api/ask',{sentence:s})}catch(e){alert(e.message)}refresh()};
document.getElementById('yes').onclick=async()=>{try{await api('/api/confirm',{case:curCase,yes:true})}catch(e){alert(e.message)}refresh()};
document.getElementById('no').onclick=async()=>{const t=document.getElementById('intent').value.trim();if(!t)return alert('請說你想搜什麼');
  try{await api('/api/confirm',{case:curCase,yes:false,intent:t});document.getElementById('intent').value=''}catch(e){alert(e.message)}refresh()};
refresh();setInterval(refresh,8000);
</script></body></html>
`;
