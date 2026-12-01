CREATE TABLE IF NOT EXISTS nonces (nonce TEXT PRIMARY KEY, ts REAL NOT NULL);
CREATE TABLE IF NOT EXISTS rate (bucket TEXT PRIMARY KEY, n INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS rules (id INTEGER PRIMARY KEY, term TEXT, kind TEXT, value TEXT, status TEXT);
CREATE TABLE IF NOT EXISTS prices (key TEXT PRIMARY KEY, verified_on TEXT, source TEXT, in_per_mtok REAL, out_per_mtok REAL);
CREATE TABLE IF NOT EXISTS ledger (id INTEGER PRIMARY KEY, ts REAL, provider TEXT, model TEXT, amount REAL, state TEXT, note TEXT);

CREATE TABLE IF NOT EXISTS airoom_v15_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
INSERT OR IGNORE INTO airoom_v15_meta(key,value) VALUES('stream',lower(hex(randomblob(16))));
CREATE TABLE IF NOT EXISTS airoom_v15_knowledge (
  revision INTEGER PRIMARY KEY AUTOINCREMENT,
  collection TEXT NOT NULL CHECK(collection IN ('alias','scoped')),
  rule_key TEXT NOT NULL,
  rule_json TEXT NOT NULL,
  sources_json TEXT NOT NULL,
  source TEXT NOT NULL,
  catalog_version TEXT NOT NULL,
  UNIQUE(collection,rule_key,catalog_version)
);
CREATE TABLE IF NOT EXISTS airoom_v15_jobs (
  fingerprint TEXT PRIMARY KEY,
  status TEXT NOT NULL,
  created INTEGER NOT NULL,
  deadline INTEGER NOT NULL,
  outcome TEXT
);
CREATE TABLE IF NOT EXISTS airoom_v15_tasks (
  id TEXT PRIMARY KEY,
  fingerprint TEXT NOT NULL REFERENCES airoom_v15_jobs(fingerprint),
  expires INTEGER NOT NULL,
  cancelled INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS airoom_v15_tasks_job ON airoom_v15_tasks(fingerprint,cancelled,expires);
