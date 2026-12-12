"""v0.3：證據分級（schema 2）、optional op、候選防誤裝、驗證強化、收藏品協同。"""
import shutil
import tempfile
import unittest
from pathlib import Path

from maapro import build, install, jsonio, maares, patches, synergy, validate
from tests import fixture

CTX = {"maa_core": "6.23.3"}
FIX = {"id": "F1", "target": "autopilot", "stage": "测试关", "evidence_level": "static_verified",
       "ops": [{"op": "remove_entry", "match": {"location": [3, 2]}, "optional": True}]}
CAND = {"id": "S1", "target": "shopping", "evidence_level": "effect_text_derived",
        "ops": [{"op": "move_item", "name": "《大静谧》", "before": "金酒之杯"}]}


def schema2_pack(root: Path, plist: list[dict], profiles: dict) -> Path:
    fixture._w(root / "pack.json", {"name": "t", "version": "0.3.0", "schema": 2, "theme": "Phantom",
                                    "compat": {"maa_core": ">=6.23.3,<6.24.0"}, "profiles": profiles})
    (root / "patches").mkdir(parents=True, exist_ok=True)
    for p in plist:
        fixture._w(root / "patches" / f"{p['id']}.json", p)
    return root


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.maa = fixture.make(self.tmp / "MAA")

    def tearDown(self):
        shutil.rmtree(self.tmp)


class TestOptionalOps(unittest.TestCase):
    def test_optional_skips_and_records(self):
        doc = jsonio.clone(fixture.STAGE)
        skipped = []
        out = patches.apply_ops("autopilot", doc, [
            {"op": "remove_entry", "match": {"location": [9, 9]}, "optional": True},
            {"op": "remove_entry", "match": {"location": [3, 2]}, "optional": True},
        ], skipped)
        self.assertEqual(len(skipped), 1)
        self.assertNotIn([3, 2], [e["location"] for e in out["deploy_plan"]])
        self.assertEqual(doc, fixture.STAGE, "原 doc 不可被改")

    def test_non_optional_still_fails(self):
        with self.assertRaises(patches.PatchError):
            patches.apply_ops("autopilot", fixture.STAGE, [{"op": "remove_entry", "match": {"location": [9, 9]}}])


class TestSchema2(Base):
    def test_deployable_profile_rejects_theory(self):
        root = schema2_pack(self.tmp / "p", [FIX, CAND], {"bad": {"deployable": True, "patches": ["F1", "S1"]}})
        with self.assertRaises(build.BuildError):
            build.Pack.load(root)

    def test_missing_deployable_and_evidence(self):
        root = schema2_pack(self.tmp / "p1", [FIX], {"x": {"patches": ["F1"]}})
        with self.assertRaises(build.BuildError):
            build.Pack.load(root)
        root = schema2_pack(self.tmp / "p2", [{**FIX, "evidence_level": "vibes"}],
                            {"x": {"deployable": False, "patches": ["F1"]}})
        with self.assertRaises(build.BuildError):
            build.Pack.load(root)

    def test_ensure_refuses_candidate_without_flag(self):
        pack = build.Pack.load(schema2_pack(self.tmp / "p", [FIX, CAND], {
            "fixes": {"deployable": True, "patches": ["F1"]},
            "cand": {"deployable": False, "patches": ["F1", "S1"]}}))
        inst = install.Installer(self.maa)
        r = inst.ensure(pack, "cand", CTX)
        self.assertEqual(r["action"], "refused")
        self.assertFalse((self.maa / "cache").exists(), "拒絕時不可改動任何檔案")
        self.assertEqual(inst.ensure(pack, "cand", CTX, allow_candidate=True)["action"], "installed")
        self.assertEqual(inst.ensure(pack, "fixes", CTX)["action"], "installed")
        res = build.build(inst.tree(), pack, "cand", CTX)
        self.assertFalse(res.manifest["deployable"])
        self.assertEqual({a["evidence_level"] for a in res.manifest["applied"]},
                         {"static_verified", "effect_text_derived"})

    def test_legacy_pack_still_deployable(self):
        pack = build.Pack.load(fixture.make_pack(self.tmp / "old", [{"id": "F1", "target": "autopilot",
                                                                     "stage": "测试关", "ops": []}]))
        self.assertTrue(pack.is_deployable("all"))

    def test_optional_skip_reported_in_build(self):
        gone = {**FIX, "ops": [{"op": "remove_entry", "match": {"location": [9, 9]}, "optional": True}] + FIX["ops"]}
        pack = build.Pack.load(schema2_pack(self.tmp / "p", [gone], {"f": {"deployable": True, "patches": ["F1"]}}))
        res = build.build(maares.MaaTree(self.maa), pack, "f", CTX)
        self.assertIn("op_skipped", [i.code for i in res.issues])


class TestValidateV03(unittest.TestCase):
    def test_variant_aware_position(self):
        alt = [row[:] for row in fixture.MAP]
        alt[1][4] = fixture.R  # 第二變體 [4,1] 是地面
        doc = {"stage_name": "x", "deploy_plan": [{"groups": ["地面阻挡"], "location": [4, 1], "direction": "left"}]}
        chars = {c["name"]: c for c in fixture.CHARS["chars"].values()}
        pos = validate.group_positions(fixture.RECRUIT, chars)
        only_a = validate.autopilot(doc, "x", groups={"地面阻挡"}, maps=[{"tiles": fixture.MAP}], positions=pos)
        both = validate.autopilot(doc, "x", groups={"地面阻挡"},
                                  maps=[{"tiles": fixture.MAP}, {"tiles": alt}], positions=pos)
        self.assertTrue(validate.errors(only_a))
        self.assertFalse(validate.errors(both), "任一變體放得下就不是錯誤")

    def test_redundant_entry(self):
        e = {"groups": ["地面阻挡"], "location": [5, 2], "direction": "left"}
        doc = {"stage_name": "x", "deploy_plan": [e, dict(e)]}
        iss = validate.autopilot(doc, "x", groups={"地面阻挡"}, maps=[], positions={})
        self.assertIn("redundant_entry", [i.code for i in iss])

    def test_team_complete_missing_group_severity(self):
        rec = jsonio.clone(fixture.RECRUIT)
        chars = {c["name"]: c for c in fixture.CHARS["chars"].values()}
        rec["team_complete_condition"] = [{"groups": ["焰苇", "奶"], "threshold": 1}]
        self.assertFalse(validate.errors(validate.recruitment(rec, "r", chars)), "部分缺組＝空組，只警告")
        rec["team_complete_condition"] = [{"groups": ["焰苇"], "threshold": 1}]
        self.assertTrue(validate.errors(validate.recruitment(rec, "r", chars)), "全缺＝永遠不完備")


BATTLE = [
    {"name": "异客", "profession": "CASTER", "subProfessionId": "chain", "rarity": 6},
    {"name": "异客", "profession": "TRAP", "subProfessionId": "notchar2", "rarity": 1},
    {"name": "伊芙利特", "profession": "CASTER", "subProfessionId": "blastcaster", "rarity": 6},
    {"name": "天火", "profession": "CASTER", "subProfessionId": "splashcaster", "rarity": 5},
    {"name": "炎熔", "profession": "CASTER", "subProfessionId": "splashcaster", "rarity": 3},
    {"name": "艾雅法拉", "profession": "CASTER", "subProfessionId": "corecaster", "rarity": 6},
    {"name": "星熊", "profession": "TANK", "subProfessionId": "protector", "rarity": 6},
]
SHOP = {"priority": [
    {"name": "扩散之手", "chars": ["异客"], "effect": "【扩散术师】、【链术师】和【轰击术师】每對一個單位造成傷害就回復2點技力值"},
    {"name": "怪手", "chars": ["艾雅法拉"], "effect": "【扩散术师】攻擊力+10%"},       # chars 超出範圍 → 不動
    {"name": "召唤", "chars": ["异客"], "effect": "【召唤物】不再消耗部署位"},          # 未知標籤
    {"name": "铁卫-无锋", "chars": ["星熊"], "effect": "所有【重装】干员在受到攻击后获得2点技力"},
    {"name": "金酒之杯"},
]}
REC = {"priority": [{"name": "术", "opers": [{"name": "伊芙利特"}, {"name": "天火"}, {"name": "炎熔"},
                                            {"name": "艾雅法拉"}]}]}


class TestSynergy(unittest.TestCase):
    def test_scope_and_operator_lookup(self):
        self.assertEqual(synergy.relic_scope(SHOP["priority"][0])["ids"], ["splashcaster", "chain", "blastcaster"])
        self.assertIsNone(synergy.relic_scope(SHOP["priority"][2]))
        self.assertEqual(synergy.operators_by_name(BATTLE)["异客"]["profession"], "CASTER")
        self.assertEqual(synergy.operators_by_name(reversed(BATTLE))["异客"]["profession"], "CASTER")

    def test_analyse_and_patch(self):
        ana = {a["name"]: a for a in synergy.analyse(SHOP, REC, BATTLE)}
        self.assertEqual(ana["扩散之手"]["add"], ["伊芙利特", "天火"], "炎熔 3★ 不納入；保留招募池順序")
        self.assertFalse(ana["怪手"]["consistent"])
        self.assertEqual(ana["怪手"]["add"], [])
        p = synergy.shop_patch("Phantom", list(ana.values()))
        self.assertEqual([o["name"] for o in p["ops"]], ["扩散之手"], "職業型不產生補丁")
        self.assertEqual(p["ops"][0]["fields"]["chars"], ["异客", "伊芙利特", "天火"])
        out = patches.apply_ops("shopping", SHOP, p["ops"])
        self.assertEqual([i["name"] for i in out["priority"]], [i["name"] for i in SHOP["priority"]], "不改順序")
        self.assertEqual(p["evidence_level"], "effect_text_derived")

    def test_score_team(self):
        rows = synergy.score_team(["伊芙利特", "天火", "星熊"], SHOP, BATTLE, owned=["扩散之手"])
        self.assertEqual(rows[0]["name"], "扩散之手")
        self.assertEqual(rows[0]["score"], 2)
        self.assertTrue(rows[0]["owned"])
        self.assertIn("铁卫-无锋", [r["name"] for r in rows])

    def test_branch_table_matches_maacore_source_when_available(self):
        import os
        src = os.environ.get("MAA_SRC")
        if not src:
            self.skipTest("未設定 MAA_SRC")
        import re
        h = Path(src, "src/MaaCore/Common/AsstBattleDef.h").read_text(encoding="utf-8")
        c = Path(src, "src/MaaCore/Config/Miscellaneous/BattleDataConfig.h").read_text(encoding="utf-8")
        cn = dict(re.findall(r"^\s*(\w+_\w+),\s*//\s*([^;\s]+);", h, re.M))
        ids = {e: i for i, e in re.findall(r'\{\s*"(\w+)",\s*battle::SubRole::(\w+)\s*\}', c)}
        self.assertEqual(synergy.BRANCH_IDS, {cn[e]: ids[e] for e in cn if e in ids})


if __name__ == "__main__":
    unittest.main()
