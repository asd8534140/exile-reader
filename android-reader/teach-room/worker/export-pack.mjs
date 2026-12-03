// node export-pack.mjs <out dir>
// 離線教學閉環的前半段（零費用、不連網、Mock D1）：玩家問 → 核心附候選 → 玩家確認 → 離線驗證後發布 → 規則包 v1；
// 撤銷 → 規則包 v2。兩份規則包寫成檔案，交給 tests/TeachLoopCheck（App 匯入 → 重啟 → 買裝與截圖都用到 → 撤銷後都不用）。
import { writeFileSync, mkdirSync } from "node:fs";
import { join } from "node:path";
const worker = (await import(process.env.WORKER_FILE || "./worker.js")).default;
import { makeD1 } from "./d1-shim.mjs";

const out = process.argv[2] || ".";
mkdirSync(out, { recursive: true });
const USER = "user-secret-1234", ADMIN = "admin-secret-5678";
let n = 0;
const env = { DB: makeD1(), ROOM_TOKEN: USER, ADMIN_TOKEN: ADMIN };
async function call(path, { method = "GET", body, token = USER } = {}) {
  const h = { Authorization: "Bearer " + token, "X-Nonce": "n" + (++n) + Math.random().toString(16).slice(2, 10), "X-Time": String(Date.now() / 1000) };
  if (body !== undefined) h["Content-Type"] = "application/json";
  const res = await worker.fetch(new Request("https://room.example.workers.dev" + path, { method, headers: h, body: body !== undefined ? JSON.stringify(body) : undefined }), env);
  const json = await res.json();
  if (res.status !== 200) throw new Error(path + " " + res.status + " " + JSON.stringify(json));
  return json;
}
// a new player word for a formal stat id (global critical strike multiplier); not a built-in word
const RULE = { t: "大爆倍率", k: "stat", v: "explicit.stat_3556824919", l: "全域暴擊加成" };
// the App's 「教學進度」 page reads /api/cases at each stage (cases-<stage>.json)
const cases = async stage => writeFileSync(join(out, "cases-" + stage + ".json"), JSON.stringify(await call("/api/cases")));
const id = (await call("/api/ask", { method: "POST", body: { sentence: "項鍊 大爆倍率40" } })).case.id;
await cases("queued");
await call("/api/admin/attach", { method: "POST", token: ADMIN, body: { case: id, leftover: "大爆倍率", stats: [{ id: RULE.v, zh: RULE.l, en: "crit multi" }], rarities: [], categories: [] } });
await cases("awaiting");
await call("/api/confirm", { method: "POST", body: { case: id, yes: true } });
await cases("confirmed");
const verified = await call("/api/admin/verified", { method: "POST", token: ADMIN, body: { case: id, ok: true, rule: RULE, evidence: { offline: "TeachLoopCheck" } } });
await cases("verified");
const v1 = await call("/api/rulepack");
writeFileSync(join(out, "rulepack-v1.json"), JSON.stringify(v1));
// side cases: the core already understands one sentence; another fails verification
const easy = (await call("/api/ask", { method: "POST", body: { sentence: "戒指 最大生命90" } })).case.id;
await call("/api/admin/attach", { method: "POST", token: ADMIN, body: { case: easy, leftover: "", plan_summary: "最大生命 ≥ 90" } });
const bad = (await call("/api/ask", { method: "POST", body: { sentence: "戒指 怪怪詞10" } })).case.id;
await call("/api/admin/attach", { method: "POST", token: ADMIN, body: { case: bad, leftover: "怪怪詞", stats: [{ id: "explicit.stat_1", zh: "某詞", en: "x" }], rarities: [], categories: [] } });
await call("/api/confirm", { method: "POST", body: { case: bad, yes: true } });
await call("/api/admin/verified", { method: "POST", token: ADMIN, body: { case: bad, ok: false, reasons: ["官方清單沒有這個 id"] } });
await cases("side");
await call("/api/revoke", { method: "POST", body: { revoke_key: verified.revoke_key } });
await cases("revoked");
const v2 = await call("/api/rulepack");
writeFileSync(join(out, "rulepack-v2.json"), JSON.stringify(v2));
console.log("rule packs: v" + v1.meta.pack_version + " (" + v1.terms.length + " terms), v" + v2.meta.pack_version + " (" + v2.terms.length + " terms) → " + out);
