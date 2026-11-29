-- Store the stream identity with this database so different Worker deployments cannot share a cursor.
CREATE TABLE IF NOT EXISTS airoom_v15_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
INSERT OR IGNORE INTO airoom_v15_meta(key,value) VALUES('stream',lower(hex(randomblob(16))));

-- Additive migration for the existing teach-room D1.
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

INSERT OR IGNORE INTO airoom_v15_knowledge(collection,rule_key,rule_json,sources_json,source,catalog_version) VALUES('scoped','["mageblood","foulborn","水"]','{"item":"mageblood","variant":"foulborn","suffix":"水","dimension":"utility_flask_count","provenance":"verified:d9199f32-4480-42ff-b452-2167b5b956ad"}','["https://poedb.tw/tw/Mageblood", "https://pathofexile.tw/forum/view-thread/292848"]','v1.4-verified-export','poe1-3.30');
