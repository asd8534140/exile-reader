import {DatabaseSync} from 'node:sqlite';
import assert from 'node:assert/strict';
const db=new DatabaseSync(':memory:');
db.exec(`CREATE TABLE airoom_classified_terms_v1_backup(realm TEXT NOT NULL,slot TEXT NOT NULL,term TEXT NOT NULL,anchor TEXT NOT NULL,rule TEXT NOT NULL,catalog_version TEXT NOT NULL,PRIMARY KEY(realm,slot,term,catalog_version));
CREATE TABLE airoom_classified_terms(realm TEXT NOT NULL,slot TEXT NOT NULL,term TEXT NOT NULL,scope TEXT NOT NULL DEFAULT '',anchor TEXT NOT NULL,rule TEXT NOT NULL,catalog_version TEXT NOT NULL,PRIMARY KEY(realm,slot,term,scope,catalog_version));
CREATE TABLE airoom_classified_meta(k TEXT PRIMARY KEY,v TEXT NOT NULL);
INSERT INTO airoom_classified_meta VALUES('terms_scope_v2','done');
INSERT INTO airoom_classified_terms_v1_backup VALUES('tw','stat','舊','舊','{}','v');
INSERT INTO airoom_classified_terms VALUES('tw','stat','舊','','舊','{}','v');
INSERT INTO airoom_classified_terms VALUES('tw','stat','新','','新','{"source":"player-confirmed"}','v');
INSERT INTO airoom_classified_terms VALUES('tw','stat','新2','魔血','新2','{"source":"research-verified"}','v');`);
// rollback, in one transaction
db.exec(`BEGIN;
INSERT OR IGNORE INTO airoom_classified_terms_v1_backup(realm,slot,term,anchor,rule,catalog_version)
  SELECT realm,slot,term,anchor,rule,catalog_version FROM airoom_classified_terms WHERE scope='' AND COALESCE(json_extract(rule,'$.source'),'player-confirmed')='player-confirmed';
DROP TABLE airoom_classified_terms;
ALTER TABLE airoom_classified_terms_v1_backup RENAME TO airoom_classified_terms;
DELETE FROM airoom_classified_meta WHERE k='terms_scope_v2';
COMMIT;`);
assert.equal(db.prepare('SELECT COUNT(*) n FROM airoom_classified_terms').get().n,2);
assert.ok(!db.prepare("PRAGMA table_info(airoom_classified_terms)").all().some(c=>c.name==='scope'));
assert.equal(db.prepare('SELECT COUNT(*) n FROM airoom_classified_meta').get().n,0);
console.log('rollback ok');
