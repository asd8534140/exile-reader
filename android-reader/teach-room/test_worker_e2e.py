#!/usr/bin/env python3
"""Worker（node:sqlite 模擬 D1）＋離線同步（真的 Java 解析核心與全部回歸）端到端測試。零費用、不連網。需要 TOOLS。"""
import json, os, subprocess, sys, time, unittest, uuid, urllib.request
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import sync_admin

TOOLS = os.environ.get("TOOLS") or sys.exit("需要 TOOLS")
USER, ADMIN, PORT = "user-secret-1234", "admin-secret-5678", "8791"
import tempfile
os.environ["HANDOFF_DIR"] = tempfile.mkdtemp(prefix="handoff-")   # 測試不污染 repo 的交接檔
BASE = f"http://127.0.0.1:{PORT}"


def user(path, body=None):
    return sync_admin.api(BASE, USER, path, body)


class E2E(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        know = json.dumps({"祭寫": {"kind": "rarity", "value": "unique", "concept": "傳奇"}, "怪詞": {"kind": "stat", "value": "explicit.stat_000000000"}, "超瓦": "abstain"}, ensure_ascii=False)
        env = dict(os.environ, ROOM_TOKEN=USER, ADMIN_TOKEN=ADMIN, PORT=PORT, MOCK_KNOWLEDGE=know)
        cls.p = subprocess.Popen(["node", "--no-warnings", os.path.join(HERE, "worker", "dev-server.mjs")], env=env, stdout=subprocess.PIPE)
        cls.p.stdout.readline()

    @classmethod
    def tearDownClass(cls):
        cls.p.terminate(); cls.p.wait(); cls.p.stdout.close()

    def sync(self):
        return {cid: (what, out) for cid, what, (code, out) in sync_admin.run(BASE, ADMIN, TOOLS)}

    def test_core_resolved_is_free_and_unknown_term_goes_through_real_java_verification(self):
        c1 = user("/api/ask", {"sentence": "戒指 生命70以上"})[1]["case"]["id"]
        c2 = user("/api/ask", {"sentence": "項鍊 祭寫"})[1]["case"]["id"]
        res = self.sync()
        self.assertEqual(res[c1][1]["status"], "resolved_by_core")             # 核心解得出來＝免費、不問 AI
        self.assertEqual(res[c2][1]["status"], "awaiting_user")
        self.assertEqual(user("/api/messages")[1]["budget"]["spent"], 0)
        self.assertEqual(user("/api/open")[1]["case"]["id"], c2)
        self.assertEqual(user("/api/rulepack")[1]["terms"], [])               # 未驗證前不在規則包
        user("/api/confirm", {"case": c2, "yes": True})
        out = self.sync()[c2][1]
        self.assertTrue(out.get("verified"), out)                             # 官方清單＋App 解析核心＋全部回歸都過
        pack = user("/api/rulepack")[1]
        self.assertEqual(pack["terms"], [{"t": "祭寫", "k": "rarity", "v": "unique", "l": "傳奇"}])
        # 規則包本身通過 App 的 check（格式、官方選項、範例句）
        r = sync_admin.R.Room(":memory:", TOOLS, "x")
        self.assertTrue(r.core({"action": "check", "rule": pack["terms"][0], "examples": [{"sentence": "項鍊 祭寫", "expect": {"rarity": "unique"}}]})["rule_ok"])
        # 交接檔（給 GPT 審查）：已驗證規則有完整欄位，且不含任何密鑰
        with open(os.path.join(os.environ["HANDOFF_DIR"], "verified-rules.jsonl"), encoding="utf-8") as fh:
            rec = [json.loads(l) for l in fh if l.strip()][-1]
        for k in ("schema_version", "rule_id", "concept", "aliases", "scope", "official", "comparison", "source", "tests", "verified_by", "status"):
            self.assertIn(k, rec)
        self.assertEqual(rec["official"], {"rarity": "unique"}); self.assertEqual(rec["status"], "verified")
        self.assertNotIn(USER, json.dumps(rec)); self.assertNotIn(ADMIN, json.dumps(rec))
        # 撤銷
        key = pack["meta"]["rules"][0]["revoke_key"]
        self.assertTrue(user("/api/revoke", {"revoke_key": key})[1]["revoked"])
        self.assertEqual(user("/api/rulepack")[1]["terms"], [])

    def test_invented_official_id_is_quarantined_by_offline_verification(self):
        cid = user("/api/ask", {"sentence": "項鍊 怪詞"})[1]["case"]["id"]
        self.assertEqual(self.sync()[cid][1]["status"], "awaiting_user")      # Mock 審查不會抓到，真實驗證才會
        user("/api/confirm", {"case": cid, "yes": True})
        out = self.sync()[cid][1]
        self.assertTrue(out.get("quarantined"), out)
        self.assertFalse(any(t["t"] == "怪詞" for t in user("/api/rulepack")[1]["terms"]))
        with open(os.path.join(os.environ["HANDOFF_DIR"], "review-queue.jsonl"), encoding="utf-8") as fh:   # 隔離的進待審佇列，且寫明原因
            q = [json.loads(l) for l in fh if l.strip()][-1]
        self.assertEqual(q["status"], "quarantine"); self.assertTrue(q["reasons"])

    def test_ambiguous_term_abstains(self):
        cid = user("/api/ask", {"sentence": "魔血 超瓦"})[1]["case"]["id"]
        self.assertEqual(self.sync()[cid][1]["status"], "abstained")


if __name__ == "__main__":
    unittest.main(verbosity=2)
