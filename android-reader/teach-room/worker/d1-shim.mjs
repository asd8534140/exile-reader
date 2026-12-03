// 測試用：以 node:sqlite 模擬 Cloudflare D1 的 prepare().bind().run()/first()/all() 與 batch()（不是正式 D1，只用於離線測試）。
import { DatabaseSync } from "node:sqlite";
import { readFileSync } from "node:fs";

export function makeD1(schemaPath = new URL("./schema.sql", import.meta.url)) {
  const db = new DatabaseSync(":memory:");
  db.exec(readFileSync(schemaPath, "utf-8"));
  class Stmt {
    constructor(sql) { this.sql = sql; this.args = []; }
    bind(...a) { const s = new Stmt(this.sql); s.args = a; return s; }
    _st() { return db.prepare(this.sql); }
    async run() { const r = this._st().run(...this.args); return { success: true, meta: { changes: Number(r.changes), last_row_id: Number(r.lastInsertRowid) } }; }
    async first() { return this._st().get(...this.args) ?? null; }
    async all() { return { results: this._st().all(...this.args) }; }
  }
  return { prepare: sql => new Stmt(sql), async batch(list) { const out = []; for (const s of list) out.push(await s.run()); return out; }, _db: db };
}
