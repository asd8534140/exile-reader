-- 教學聊天室 D1 schema（在 Cloudflare Dashboard → D1 → Console 貼上執行；可重複執行）
CREATE TABLE IF NOT EXISTS messages(id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL, role TEXT, content TEXT);
CREATE TABLE IF NOT EXISTS cases(id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL, sentence TEXT, term TEXT, status TEXT, data TEXT);
CREATE INDEX IF NOT EXISTS cases_status ON cases(status);
CREATE TABLE IF NOT EXISTS rules(id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL, case_id INTEGER, term TEXT, kind TEXT, value TEXT, label TEXT, status TEXT, revoke_key TEXT UNIQUE, evidence TEXT);
CREATE TABLE IF NOT EXISTS ledger(id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL, provider TEXT, model TEXT, amount REAL, state TEXT, note TEXT);
CREATE TABLE IF NOT EXISTS prices(key TEXT PRIMARY KEY, in_per_mtok REAL, out_per_mtok REAL, verified_on TEXT, source TEXT);
CREATE TABLE IF NOT EXISTS nonces(nonce TEXT PRIMARY KEY, ts REAL);
CREATE TABLE IF NOT EXISTS rate(bucket TEXT PRIMARY KEY, n INTEGER);
CREATE TABLE IF NOT EXISTS meta(k TEXT PRIMARY KEY, v TEXT);
INSERT OR IGNORE INTO meta(k,v) VALUES('pack_version','0');
