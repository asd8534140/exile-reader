// node --test worker.test.mjs   （全部 Mock／假 fetch，零費用、不連網）
import test from "node:test";
import assert from "node:assert/strict";
const worker = (await import(process.env.WORKER_FILE || "./worker.js")).default;
import { makeD1 } from "./d1-shim.mjs";

const USER = "user-secret-1234", ADMIN = "admin-secret-5678";
let n = 0;
const nonce = () => "n" + (++n) + Math.random().toString(16).slice(2, 10);

function mk(extra = {}) { return { DB: makeD1(), ROOM_TOKEN: USER, ADMIN_TOKEN: ADMIN, ...extra }; }
async function call(env, path, { method = "GET", body, token = USER, time, nonceV, raw } = {}) {
  const h = { Authorization: "Bearer " + token, "X-Nonce": nonceV ?? nonce(), "X-Time": String(time ?? Date.now() / 1000) };
  if (body !== undefined || raw !== undefined) h["Content-Type"] = "application/json";
  const req = new Request("https://room.example.workers.dev" + path, { method, headers: h, body: raw ?? (body !== undefined ? JSON.stringify(body) : undefined) });
  const res = await worker.fetch(req, env);
  return { status: res.status, body: await res.json() };
}
const adm = (env, path, o = {}) => call(env, path, { token: ADMIN, ...o });
const STATS = [{ id: "explicit.stat_3556824919", zh: "全域暴擊加成", en: "crit multi" }, { id: "pseudo.pseudo_total_life", zh: "最大生命", en: "life" }];
const ATTACH = { leftover: "爆傷", stats: STATS, rarities: [{ option: "unique", label: "傳奇" }], categories: [{ option: "accessory.ring", label: "戒指" }] };

async function newCase(env, sentence = "項鍊 爆傷") {
  const r = await call(env, "/api/ask", { method: "POST", body: { sentence } });
  assert.equal(r.status, 200); return r.body.case.id;
}

test("index page is public, api needs auth", async () => {
  const env = mk();
  const res = await worker.fetch(new Request("https://room.example.workers.dev/"), env);
  assert.equal(res.status, 200); assert.match(await res.text(), /教學聊天室/);
  assert.equal((await call(env, "/api/messages", { token: "nope" })).status, 401);
});

test("user token cannot reach admin endpoints and vice versa", async () => {
  const env = mk();
  assert.equal((await call(env, "/api/admin/pending")).status, 401);
  assert.equal((await adm(env, "/api/messages")).status, 401);
});

test("replay, expiry, bad nonce, rate limit", async () => {
  const env = mk();
  const nn = nonce();
  assert.equal((await call(env, "/api/messages", { nonceV: nn })).status, 200);
  const r = await call(env, "/api/messages", { nonceV: nn }); assert.equal(r.status, 401); assert.match(r.body.error, /重放/);
  assert.equal((await call(env, "/api/messages", { time: Date.now() / 1000 - 1000 })).status, 401);
  assert.equal((await call(env, "/api/messages", { nonceV: "short" })).status, 401);
  let limited = false;
  for (let i = 0; i < 40; i++) { const x = await call(env, "/api/messages"); if (x.status === 401 && /頻繁/.test(x.body.error)) { limited = true; break; } }
  assert.ok(limited, "rate limit should trigger");
});

test("full loop: ask → core attach → propose/review (mock) → confirm → verified → rule pack → revoke", async () => {
  const env = mk();
  const id = await newCase(env);
  assert.equal((await adm(env, "/api/admin/pending")).body.cases[0].status, "queued");
  const a = await adm(env, "/api/admin/attach", { method: "POST", body: { case: id, ...ATTACH } });
  assert.equal(a.body.status, "awaiting_user");
  assert.equal((await call(env, "/api/open")).body.case.id, id);
  assert.equal((await call(env, "/api/confirm", { method: "POST", body: { case: id, yes: true } })).body.status, "confirmed");
  assert.equal((await call(env, "/api/rulepack")).body.terms.length, 0, "unverified rule must not be in the pack");
  const v = await adm(env, "/api/admin/verified", { method: "POST", body: { case: id, ok: true, rule: { t: "爆傷", k: "stat", v: STATS[0].id, l: "全域暴擊加成" }, evidence: { regression: 62 } } });
  assert.ok(v.body.verified);
  const pack = (await call(env, "/api/rulepack")).body;
  assert.equal(pack.meta.count, pack.terms.length, "pack says how many terms it carries");
  assert.equal(pack.meta.total, pack.terms.length, "and how many verified rules exist");
  assert.equal(pack.meta.complete, true, "a complete snapshot");
  assert.deepEqual(pack.terms, [{ t: "爆傷", k: "stat", v: STATS[0].id, l: "全域暴擊加成" }]);
  assert.equal(pack.v, 1); assert.equal(pack.meta.pack_version, 1);
  const mine = (await call(env, "/api/cases")).body;
  assert.equal(mine.cases[0].id, id); assert.equal(mine.cases[0].status, "verified");
  assert.deepEqual(mine.cases[0].rule, { t: "爆傷", k: "stat", v: STATS[0].id, l: "全域暴擊加成", status: "verified", pack_version: 1 });
  assert.ok(!JSON.stringify(mine).includes(v.body.revoke_key), "the progress list never carries the revoke key");
  assert.ok(!JSON.stringify(mine).includes("regression"), "nor the evidence");
  assert.ok((await call(env, "/api/revoke", { method: "POST", body: { revoke_key: v.body.revoke_key } })).body.revoked);
  const after = (await call(env, "/api/rulepack")).body; assert.equal(after.terms.length, 0); assert.equal(after.meta.pack_version, 2);
  assert.equal((await call(env, "/api/cases")).body.cases[0].rule.status, "revoked");
});

test("core resolved sentence costs nothing and never calls a model", async () => {
  const env = mk();
  const id = await newCase(env, "戒指 生命70以上");
  const a = await adm(env, "/api/admin/attach", { method: "POST", body: { case: id, leftover: "", plan_summary: "生命≥70" } });
  assert.equal(a.body.status, "resolved_by_core");
  assert.equal((await call(env, "/api/messages")).body.budget.spent, 0);
});

test("abstain when no official candidate; cannot confirm yes", async () => {
  const env = mk();
  const id = await newCase(env, "魔血 超瓦");
  const a = await adm(env, "/api/admin/attach", { method: "POST", body: { case: id, leftover: "超瓦", stats: [], rarities: [], categories: [] } });
  assert.equal(a.body.status, "abstained");
  const c = await call(env, "/api/confirm", { method: "POST", body: { case: id, yes: true } });
  assert.equal(c.status, 400);   // 需要提供意思
});

test("one correction only, then quarantine", async () => {
  const env = mk();
  const id = await newCase(env);
  await adm(env, "/api/admin/attach", { method: "POST", body: { case: id, ...ATTACH } });
  assert.equal((await call(env, "/api/confirm", { method: "POST", body: { case: id, yes: false, intent: "我想搜生命" } })).body.status, "queued_correction");
  const a = await adm(env, "/api/admin/attach", { method: "POST", body: { case: id, ...ATTACH } });
  assert.equal(a.body.status, "awaiting_user");
  const second = await call(env, "/api/confirm", { method: "POST", body: { case: id, yes: false, intent: "再改一次" } });
  assert.ok(second.body.quarantined);
});

test("conflicting verified rule is quarantined, not overwritten", async () => {
  const env = mk();
  for (const [val, expectQ] of [["explicit.stat_3556824919", false], ["pseudo.pseudo_total_life", true]]) {
    const id = await newCase(env);
    await adm(env, "/api/admin/attach", { method: "POST", body: { case: id, ...ATTACH } });
    await call(env, "/api/confirm", { method: "POST", body: { case: id, yes: true } });
    const v = await adm(env, "/api/admin/verified", { method: "POST", body: { case: id, ok: true, rule: { t: "爆傷", k: "stat", v: val, l: "x" } } });
    assert.equal(!!v.body.quarantined, expectQ);
  }
  assert.equal((await call(env, "/api/rulepack")).body.terms.length, 1);
});

test("failed verification quarantines and nothing enters the pack", async () => {
  const env = mk();
  const id = await newCase(env);
  await adm(env, "/api/admin/attach", { method: "POST", body: { case: id, ...ATTACH } });
  await call(env, "/api/confirm", { method: "POST", body: { case: id, yes: true } });
  const v = await adm(env, "/api/admin/verified", { method: "POST", body: { case: id, ok: false, reasons: ["既有回歸未全過"] } });
  assert.ok(v.body.quarantined);
  assert.equal((await call(env, "/api/rulepack")).body.terms.length, 0);
});

test("oversize, bad json, missing field, unknown route", async () => {
  const env = mk();
  assert.equal((await call(env, "/api/ask", { method: "POST", raw: "x".repeat(9000) })).status, 413);
  assert.equal((await call(env, "/api/ask", { method: "POST", raw: "{bad" })).status, 400);
  assert.equal((await call(env, "/api/ask", { method: "POST", body: {} })).status, 400);
  assert.equal((await call(env, "/api/nothing")).status, 404);
});

test("plain http is redirected to https (not localhost)", async () => {
  const res = await worker.fetch(new Request("http://room.example.workers.dev/"), mk());
  assert.equal(res.status, 301); assert.match(res.headers.get("location"), /^https:/);
});

// ---------------------------------------------------------------- 真實模式：設定缺失、價格、預算（全部假 fetch）
const REAL = { ROOM_REAL_API: "1", OPENAI_API_KEY: "k1", OPENAI_MODEL: "gpt-x", ANTHROPIC_API_KEY: "k2", ANTHROPIC_MODEL: "claude-x" };
async function price(env, key, i = 10, o = 30) { return adm(env, "/api/admin/price", { method: "POST", body: { key, in_per_mtok: i, out_per_mtok: o, verified_on: "2026-11-28", source: "https://example.test/pricing" } }); }
function fakeFetch(handler) { const old = globalThis.fetch; globalThis.fetch = handler; return () => { globalThis.fetch = old; }; }
const okFetch = async (url) => {
  const openai = String(url).includes("openai");
  const out = openai ? { choices: [{ message: { content: JSON.stringify({ abstain: false, kind: "stat", value: STATS[0].id, concept: "x", comparison: ">=", source_note: "t", unresolved: "" }) } }], usage: { prompt_tokens: 100, completion_tokens: 50 } }
    : { content: [{ type: "text", text: JSON.stringify({ verdict: "approve", reasons: [] }) }], usage: { input_tokens: 100, output_tokens: 50 } };
  return new Response(JSON.stringify(out), { status: 200 });
};

test("real mode with missing config is an explicit error, never a silent mock", async () => {
  const env = mk({ ROOM_REAL_API: "1", OPENAI_API_KEY: "k" });
  const id = await newCase(env);
  const a = await adm(env, "/api/admin/attach", { method: "POST", body: { case: id, ...ATTACH } });
  assert.equal(a.status, 500); assert.match(a.body.error, /缺少設定/);
  const m = await call(env, "/api/messages"); assert.equal(m.status, 500); assert.match(m.body.error, /缺少設定/);
});

test("real mode refuses models without a verified official price (before any network call)", async () => {
  const env = mk(REAL); let called = 0;
  const restore = fakeFetch(async () => { called++; return okFetch("x"); });
  try {
    const id = await newCase(env);
    const a = await adm(env, "/api/admin/attach", { method: "POST", body: { case: id, ...ATTACH } });
    assert.equal(a.status, 402); assert.match(a.body.error, /沒有已核實的官方價格/); assert.equal(called, 0);
  } finally { restore(); }
});

test("real mode settles actual usage (not above the reservation) and budget caps hold under concurrency", async () => {
  const env = mk({ ...REAL, RATE_PER_MIN: "100000" });
  await price(env, "openai/gpt-x"); await price(env, "anthropic/claude-x");
  let release; const gate = new Promise(r => { release = r; });   // 讓所有呼叫同時「在途」：預留額度必須跨請求原子累計
  const restore = fakeFetch(async (u) => { await gate; return okFetch(u); });
  try {
    const ids = []; for (let i = 0; i < 60; i++) ids.push(await newCase(env, "項鍊 爆傷" + i));
    const pending = Promise.all(ids.map(id => adm(env, "/api/admin/attach", { method: "POST", body: { case: id, ...ATTACH } })));
    await new Promise(r => setTimeout(r, 200)); release();
    const results = await pending;
    const ok = results.filter(r => r.status === 200).length, refused = results.filter(r => r.status === 402).length;
    assert.ok(ok > 0 && refused > 0, `some should pass and some be refused (ok=${ok} refused=${refused})`);
    const b = (await call(env, "/api/messages")).body.budget;
    assert.ok(b.by_provider.openai.spent <= 2.0 + 1e-6 && b.by_provider.anthropic.spent <= 2.0 + 1e-6, JSON.stringify(b));
    assert.ok(b.spent <= 4.0 + 1e-6, "reserve pool stays untouched without ROOM_USE_RESERVE");
  } finally { restore(); }
});

test("a failed model call keeps its reservation (failures and retries are billed conservatively)", async () => {
  const env = mk(REAL);
  await price(env, "openai/gpt-x"); await price(env, "anthropic/claude-x");
  const restore = fakeFetch(async () => new Response("{}", { status: 500 }));
  try {
    const id = await newCase(env);
    const r = await adm(env, "/api/admin/attach", { method: "POST", body: { case: id, ...ATTACH } }).catch(e => ({ status: 500 }));
    assert.equal(r.status, 500);
    const b = (await call(env, "/api/messages").catch(() => null));
    const spent = env.DB._db.prepare("SELECT COALESCE(SUM(amount),0) s FROM ledger").get().s;
    assert.ok(spent > 0, "the reservation for the failed call stays on the ledger");
  } finally { restore(); }
});

test("admin price endpoint refuses prices without date and source", async () => {
  const env = mk(REAL);
  assert.equal((await adm(env, "/api/admin/price", { method: "POST", body: { key: "openai/x", in_per_mtok: 1, out_per_mtok: 1 } })).status, 400);
});
