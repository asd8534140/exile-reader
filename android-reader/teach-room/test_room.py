#!/usr/bin/env python3
"""教學聊天室端到端測試（全部 Mock、零費用、不連網）。需要 TOOLS 環境變數。"""
import json, os, sqlite3, sys, tempfile, time, unittest, urllib.request, threading
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import budget, providers, room as R

TOOLS = os.environ.get("TOOLS") or sys.exit("需要 TOOLS")


def make(knowledge=None, token="secret-token-123"):
    d = tempfile.mkdtemp()
    return R.Room(os.path.join(d, "t.db"), TOOLS, token, prices_path=os.path.join(d, "none.json"), mock_knowledge=knowledge)


class FlowTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.room = make({"爆傷加成": {"kind": "stat", "value": "explicit.stat_3556824919", "concept": "全域暴擊加成"},
                         "祭寫": {"kind": "rarity", "value": "unique", "concept": "傳奇"},
                         "超瓦": "abstain"})

    def test_fully_parsed_sentence_costs_nothing_and_opens_no_case(self):
        r = self.room.ask("戒指 生命70以上")
        self.assertIsNone(r["case"])
        self.assertFalse(r["plan"]["leftover"])

    def test_unknown_term_to_verified_rule_and_pack(self):
        r = self.room.ask("項鍊 祭寫")
        cid = r["case"]["id"]
        self.assertEqual(r["case"]["status"], "awaiting_user")
        out = self.room.confirm(cid, True)
        self.assertTrue(out.get("verified"), out)
        pack = self.room.rulepack()
        self.assertTrue(any(t["t"] == "祭寫" and t["k"] == "rarity" and t["v"] == "unique" for t in pack["terms"]))
        # 與 App 的 LearnedTerms 格式相容（v + terms[{t,k,v,l}]）
        self.assertEqual(pack["v"], 1)
        # 撤銷後規則包不再含此詞
        key = out["revoke_key"]
        self.assertTrue(self.room.revoke(key)["revoked"])
        self.assertFalse(any(t["t"] == "祭寫" for t in self.room.rulepack()["terms"]))

    def test_ambiguous_term_abstains_and_never_enters_pack(self):
        r = self.room.ask("魔血 超瓦")
        self.assertEqual(r["case"]["status"], "abstained")
        out = self.room.confirm(r["case"]["id"], True)    # 沒有候選就不能直接「對」
        self.assertIn("error", out)
        self.assertFalse(any(t["t"] == "超瓦" for t in self.room.rulepack()["terms"]))

    def test_user_gets_one_correction_only(self):
        r = self.room.ask("戒指 爆傷加成40以上 超瓦")   # 有 leftover
        cid = r["case"]["id"]
        self.room.confirm(cid, False, intent="我想搜傳奇")
        c = self.room.case(cid)
        self.assertTrue(c["data"]["corrected"])
        out = self.room.confirm(cid, False, intent="再改一次")
        self.assertTrue(out.get("quarantined") or "error" in out)

    def test_conflicting_rule_is_quarantined_not_overwritten(self):
        room = make({"黃金詞": {"kind": "rarity", "value": "unique"}})
        r = room.ask("項鍊 黃金詞")
        self.assertTrue(room.confirm(r["case"]["id"], True).get("verified"))
        room.proposer.knowledge["黃金詞"] = {"kind": "rarity", "value": "rare"}
        r2 = room.ask("戒指 黃金詞")
        out = room.confirm(r2["case"]["id"], True)
        self.assertTrue(out.get("quarantined"), out)
        self.assertTrue(any("衝突" in x for x in out["reasons"]))
        self.assertEqual(sum(1 for t in room.rulepack()["terms"] if t["t"] == "黃金詞"), 1)

    def test_invented_id_is_rejected_by_official_list(self):
        room = make({"怪詞": {"kind": "stat", "value": "explicit.stat_000000000"}})
        r = room.ask("項鍊 怪詞")
        out = room.confirm(r["case"]["id"], True)
        self.assertTrue(out.get("quarantined"), out)

    def test_app_parses_with_the_exported_rule(self):
        # 規則包被 App 的解析核心載入後，原句不再有 leftover
        chk = self.room.core({"action": "check", "rule": {"t": "爆傷加成", "k": "stat", "v": "explicit.stat_3556824919", "l": "x"},
                              "examples": [{"sentence": "項鍊 爆傷加成40以上", "expect": {"stat": "explicit.stat_3556824919"}}]})
        self.assertTrue(chk["rule_ok"]); self.assertTrue(chk["examples"][0]["ok"], chk)


class BudgetTests(unittest.TestCase):
    def db(self):
        d = sqlite3.connect(":memory:", isolation_level=None)
        d.executescript(R.SCHEMA)
        return d

    PRICES = {"openai/m": {"in_per_mtok": 10.0, "out_per_mtok": 30.0, "verified_on": "2026-01-01", "source": "x"}}

    def test_unknown_model_or_unverified_price_refused(self):
        with self.assertRaises(budget.BudgetError):
            budget.reserve(self.db(), self.PRICES, "openai", "unknown", 100, 100)
        with self.assertRaises(budget.BudgetError):
            budget.reserve(self.db(), {"openai/m": {"in_per_mtok": 1, "out_per_mtok": 1}}, "openai", "m", 100, 100)

    def test_reservation_blocks_over_cap_and_failures_stay_charged(self):
        d = self.db()
        ids = []
        while True:
            try:
                ids.append(budget.reserve(d, self.PRICES, "openai", "m", 100000, 30000)[0])   # 每次最多 1.9
            except budget.BudgetError:
                break
        self.assertEqual(len(ids), 1)                    # openai 上限 2.00：只能預留一次（1.9）；不 settle＝失敗也計帳
        self.assertLessEqual(budget.summary(d)["spent"], 2.0)

    def test_provider_cap_and_reserve_pool(self):
        d = self.db()
        budget.reserve(d, self.PRICES, "openai", "m", 100000, 30000)
        with self.assertRaises(budget.BudgetError):       # 第二次超過 openai 的 2.00
            budget.reserve(d, self.PRICES, "openai", "m", 100000, 30000)
        budget.reserve(d, self.PRICES, "openai", "m", 50000, 13000, use_reserve=True)   # 明確動用預留才行（1.9＋0.89 ≤ 2＋1）
        self.assertLessEqual(budget.summary(d)["spent"], budget.TOTAL_CAP)

    def test_settle_never_exceeds_reservation(self):
        d = self.db()
        lid, cost = budget.reserve(d, self.PRICES, "openai", "m", 1000, 1000)
        budget.settle(d, self.PRICES, lid, "openai", "m", 999999, 999999)
        self.assertLessEqual(budget.summary(d)["spent"], cost + 1e-9)


class ProviderGateTests(unittest.TestCase):
    KEYS = ("ROOM_REAL_API", "OPENAI_API_KEY", "ANTHROPIC_API_KEY", "OPENAI_MODEL", "ANTHROPIC_MODEL")

    def with_env(self, env, fn):
        old = {k: os.environ.pop(k, None) for k in self.KEYS}
        os.environ.update(env)
        try:
            return fn()
        finally:
            for k in self.KEYS: os.environ.pop(k, None)
            for k, v in old.items():
                if v is not None: os.environ[k] = v

    def test_default_is_mock(self):
        p, r = self.with_env({}, providers.build)
        self.assertFalse(p.real or r.real)

    def test_real_mode_with_missing_config_is_an_explicit_error_not_a_silent_mock(self):
        for env in ({"ROOM_REAL_API": "1"}, {"ROOM_REAL_API": "1", "OPENAI_API_KEY": "k"},
                    {"ROOM_REAL_API": "1", "OPENAI_API_KEY": "k", "OPENAI_MODEL": "m", "ANTHROPIC_API_KEY": "k"}):
            with self.assertRaises(providers.ConfigError) as cm:
                self.with_env(env, providers.build)
            self.assertIn("缺少設定", str(cm.exception))

    def test_real_mode_complete_config_builds_real_providers(self):
        p, r = self.with_env({"ROOM_REAL_API": "1", "OPENAI_API_KEY": "k", "OPENAI_MODEL": "a", "ANTHROPIC_API_KEY": "k", "ANTHROPIC_MODEL": "b"}, providers.build)
        self.assertTrue(p.real and r.real)

    def test_real_call_without_price_is_refused_before_network(self):
        room = make()
        room.proposer = providers.OpenAIProvider("no-price-model", "sk-test")
        with self.assertRaises(budget.BudgetError):
            room.ask_model(room.proposer, "s", {"term": "x"})


class HttpTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.room = make({"祭寫": {"kind": "rarity", "value": "unique"}})
        cls.srv = R.ThreadingHTTPServer(("127.0.0.1", 0), R.make_handler(cls.room))
        cls.port = cls.srv.server_address[1]
        threading.Thread(target=cls.srv.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.srv.shutdown()

    def call(self, path, body=None, token="secret-token-123", nonce=None, ts=None):
        h = {"Authorization": "Bearer " + token, "X-Nonce": nonce or os.urandom(8).hex(), "X-Time": str(ts or time.time())}
        if body is not None: h["Content-Type"] = "application/json"
        req = urllib.request.Request(f"http://127.0.0.1:{self.port}{path}", json.dumps(body).encode() if body is not None else None, h)
        try:
            with urllib.request.urlopen(req) as r: return r.status, json.load(r)
        except urllib.error.HTTPError as e:
            return e.code, json.load(e)

    def test_auth_replay_expiry(self):
        self.assertEqual(self.call("/api/messages", token="wrong")[0], 401)
        self.assertEqual(self.call("/api/messages", ts=time.time() - 1000)[0], 401)
        n = os.urandom(8).hex()
        self.assertEqual(self.call("/api/messages", nonce=n)[0], 200)
        code, body = self.call("/api/messages", nonce=n)
        self.assertEqual(code, 401); self.assertIn("重放", body["error"])

    def test_http_flow_and_index_is_public(self):
        with urllib.request.urlopen(f"http://127.0.0.1:{self.port}/") as r:
            self.assertIn("教學聊天室", r.read().decode())
        code, r = self.call("/api/ask", {"sentence": "項鍊 祭寫"})
        self.assertEqual(code, 200)
        code, out = self.call("/api/confirm", {"case": r["case"]["id"], "yes": True})
        self.assertTrue(out.get("verified"), out)
        self.assertTrue(any(t["t"] == "祭寫" for t in self.call("/api/rulepack")[1]["terms"]))

    def test_oversize_and_bad_requests(self):
        self.assertEqual(self.call("/api/ask", {"sentence": "x" * 9000})[0], 413)
        self.assertEqual(self.call("/api/ask", {"nope": 1})[0], 400)


if __name__ == "__main__":
    unittest.main(verbosity=2)
