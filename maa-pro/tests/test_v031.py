"""v0.3.1（Research-v3 整合）：別名作業、死檔/跨主題遮蔽、統一切換、相容/回滾、問題分級、開局參數。"""
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

from maapro import audit, build, install, jsonio, maares, openings, triage
from tests import fixture
from tests.test_v03 import CTX, schema2_pack

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import import_research_v3  # noqa: E402

AP = "roguelike/{t}/autopilot/{n}.json"


def add_theme(maa: Path, theme: str) -> None:
    """把 fixture 的傀影資源複製成另一個主題（地圖 levelId 用對應前綴）。"""
    res = maa / "resource"
    rec = jsonio.clone(fixture.RECRUIT)
    rec["theme"] = theme
    fixture._w(res / f"roguelike/{theme}/recruitment.json", rec)
    fixture._w(res / f"roguelike/{theme}/shopping.json", {"theme": theme, "priority": [{"name": "金酒之杯"}]})
    ov = jsonio.load(res / "Arknights-Tile-Pos/overview.json")
    prefix = maares.THEME_LEVEL_PREFIX[theme]
    ov[f"{theme}1"] = {"code": "ISW-NO", "filename": "t1.json", "levelId": f"obt/{prefix}level_x", "name": "二号关"}
    fixture._w(res / "Arknights-Tile-Pos/overview.json", ov)
    stage = jsonio.clone(fixture.STAGE)
    stage["stage_name"] = "二号关"
    fixture._w(res / AP.format(t=theme, n="二号关"), stage)


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.maa = fixture.make(self.tmp / "MAA")

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def fix(self, theme="Phantom", stage="测试关", pid="F1"):
        return {"id": pid, "target": "autopilot", "stage": stage, "evidence_level": "static_verified",
                "ops": [{"op": "remove_entry", "match": {"location": [3, 2]}, "optional": True}]}


class TestAliasAndDeadFiles(Base):
    def test_clone_official_alias(self):
        typo = jsonio.clone(fixture.STAGE)
        typo["stage_name"] = "无作业闗"  # 錯字：不是任何地圖名
        typo["deploy_plan"] = typo["deploy_plan"][:2]
        fixture._w(self.maa / "resource" / AP.format(t="Phantom", n="无作业闗"), typo)
        r = audit.audit(maares.MaaTree(self.maa), "Phantom")
        self.assertEqual([d["stage"] for d in r["dead_stage_files"]], ["无作业闗"])
        alias = {"id": "A1", "target": "autopilot", "stage": "无作业关", "clone_official": "无作业闗",
                 "evidence_level": "upstream_native", "ops": []}
        pack = build.Pack.load(schema2_pack(self.tmp / "p", [alias], {"c": {"deployable": False, "patches": ["A1"]}}))
        res = build.build(maares.MaaTree(self.maa), pack, "c", CTX)
        doc = res.docs[AP.format(t="Phantom", n="无作业关")]
        self.assertEqual(doc["stage_name"], "无作业关")
        self.assertEqual(doc["deploy_plan"], typo["deploy_plan"])
        self.assertEqual(res.manifest["bases"][AP.format(t="Phantom", n="无作业关")]["source"], "clone")
        # 官方補上正確名稱後自動讓位
        fixed = dict(typo, stage_name="无作业关")
        fixture._w(self.maa / "resource" / AP.format(t="Phantom", n="无作业关"), fixed)
        res = build.build(maares.MaaTree(self.maa), pack, "c", CTX)
        self.assertEqual(res.docs, {})
        self.assertIn("official_exists", [i.code for i in res.issues])

    def test_cross_theme_shadow(self):
        add_theme(self.maa, "Mizuki")
        clash = dict(fixture.STAGE)  # Mizuki 也放一份「测试关」→ 載入順序在後，全域覆蓋傀影的
        fixture._w(self.maa / "resource" / AP.format(t="Mizuki", n="测试关"), clash)
        m = maares.MaaTree(self.maa)
        self.assertEqual(m.global_stage_files()["测试关"][0], "Mizuki")
        r = audit.audit(m, "Phantom")
        self.assertEqual([s["stage"] for s in r["shadowed_stage_files"]], ["测试关"])
        self.assertIn("测试关", [d["stage"] for d in audit.audit(m, "Mizuki")["dead_stage_files"]],
                      "Mizuki 沒有這張圖")


class TestSelection(Base):
    def setUp(self):
        super().setUp()
        add_theme(self.maa, "Mizuki")
        self.ph = build.Pack.load(schema2_pack(self.tmp / "ph", [self.fix()], {
            "fixes": {"deployable": True, "patches": ["F1"]}, "base": {"deployable": True, "patches": []}}))
        mz = schema2_pack(self.tmp / "mz", [self.fix(stage="二号关")], {
            "fixes": {"deployable": True, "patches": ["F1"]},
            "cand": {"deployable": False, "patches": ["F1"]}})
        meta = jsonio.load(mz / "pack.json")
        meta["theme"] = "Mizuki"
        jsonio.dump(meta, mz / "pack.json")
        self.mz = build.Pack.load(mz)
        self.ph_file = self.maa / "cache/resource" / AP.format(t="Phantom", n="测试关")
        self.mz_file = self.maa / "cache/resource" / AP.format(t="Mizuki", n="二号关")

    def test_multi_theme_generation_switch_and_rollback(self):
        inst = install.Installer(self.maa)
        r = inst.ensure_selection([(self.ph, "fixes"), (self.mz, "fixes")], CTX)
        self.assertEqual(r["action"], "installed", r)
        self.assertTrue(self.ph_file.is_file() and self.mz_file.is_file())
        self.assertEqual(inst.ensure_selection([(self.ph, "fixes"), (self.mz, "fixes")], CTX)["action"], "none")
        g1 = inst.status()["current"]["id"]
        # 切換：只留傀影 → 水月檔要還原（原本沒有 cache 檔 → 刪除）
        self.assertEqual(inst.ensure_selection([(self.ph, "fixes")], CTX)["action"], "installed")
        self.assertFalse(self.mz_file.exists())
        self.assertEqual(inst.rollback()["id"], g1)
        self.assertTrue(self.mz_file.is_file(), "回滾要恢復上一代的兩個主題")
        inst.uninstall()
        self.assertEqual(list((self.maa / "cache/resource").rglob("*.json")), [])

    def test_selection_guards(self):
        inst = install.Installer(self.maa)
        r = inst.ensure_selection([(self.ph, "fixes"), (self.mz, "cand")], CTX)
        self.assertEqual(r["action"], "refused")
        self.assertFalse((self.maa / "cache").exists())
        with self.assertRaises(build.BuildError):
            build.build_selection(maares.MaaTree(self.maa), [(self.ph, "fixes"), (self.ph, "base")], CTX)
        res = build.build_selection(maares.MaaTree(self.maa), [(self.ph, "fixes"), (self.mz, "cand")], CTX)
        self.assertFalse(res.manifest["deployable"])
        out = build.write(res, self.tmp / "b")
        with self.assertRaises(install.InstallError):
            inst.install(out)
        self.assertEqual(inst.install(out, allow_candidate=True)["profile"], "Phantom:fixes+Mizuki:cand")

    def test_incompatible_version_falls_back_and_restores(self):
        inst = install.Installer(self.maa)
        original = b'{"stage_name": "\\u6d4b\\u8bd5\\u5173", "deploy_plan": []}'
        self.ph_file.parent.mkdir(parents=True)
        self.ph_file.write_bytes(original)  # 熱更新留下的官方 cache 檔
        self.assertEqual(inst.ensure_selection([(self.ph, "fixes"), (self.mz, "fixes")], CTX)["action"], "installed")
        r = inst.ensure_selection([(self.ph, "fixes"), (self.mz, "fixes")], {"maa_core": "6.24.0"})
        self.assertEqual(r["action"], "fallback_original")
        self.assertEqual(self.ph_file.read_bytes(), original, "退回原版要還原位元組")
        self.assertFalse(self.mz_file.exists())
        old = {"maa_core": "6.23.3"}
        jsonio.dump({"last_updated": "2026-01-01 00:00:00.000"}, self.maa / "resource/version.json")
        meta = jsonio.load(self.ph.root / "pack.json")
        meta["compat"]["resource_last_updated_min"] = "2026-12-02 07:13:25.000"
        jsonio.dump(meta, self.ph.root / "pack.json")
        r = inst.ensure_selection([(build.Pack.load(self.ph.root), "fixes")], old)
        self.assertEqual(r["action"], "fallback_original", "資源版本過舊也要退回原版")


class TestTriage(Base):
    def issue(self, code, pointer="", stage="测试关", status="confirmed", **kw):
        return {"id": code + pointer, "theme": "Phantom", "stage": stage, "pointer": pointer, "code": code,
                "status": status, **kw}

    def test_classes(self):
        st = jsonio.clone(fixture.STAGE)
        st["blacklist_location"] = [[4, 1]]
        st["deploy_plan"].append({"groups": ["奶", "术士"], "location": [4, 1], "direction": "down"})
        st["retreat_plan"] = [{"location": [6, 0], "condition": [5, 2]}, {"location": [5, 2], "condition": [5, 2]}]
        fixture._w(self.maa / "resource" / AP.format(t="Phantom", n="测试关"), st)
        rows = triage.triage(maares.MaaTree(self.maa), [
            self.issue("blacklisted_deploy", "/deploy_plan/1/location"),  # [4,1] 在黑名單
            self.issue("blacklisted_deploy", "/deploy_plan/0/location"),
            self.issue("undefined_group", "/deploy_plan/3/groups"),       # 处决者：整條不存在
            self.issue("undefined_group", "/deploy_plan/4/groups"),       # 术士：部分不存在
            self.issue("bad_kill_window", "/retreat_plan/0/condition"),   # 該格沒人部署
            self.issue("bad_kill_window", "/retreat_plan/1/condition"),
            self.issue("static_nonbuildable", "/deploy_plan/2/location", status="review"),
            self.issue("stage_not_in_snapshot", stage="无作业关", status="coverage"),
            self.issue("stage_not_in_snapshot", stage="测试关", status="coverage"),
            self.issue("stage_not_in_snapshot", stage="/", status="coverage"),
        ])["rows"]
        self.assertEqual([r["class"] for r in rows],
                         ["harmless", "not_reproduced", "intent_defect", "harmless", "harmless", "intent_defect",
                          "real_defect", "generic_fallback", "native_present", "not_a_stage"])


class TestOpenings(unittest.TestCase):
    def test_validate(self):
        ok = {"theme": "Phantom", "mode": 0, "difficulty": 7, "squad": "指挥分队", "roles": "取长补短",
              "core_char_list": [{"name": "山", "use_support": False}]}
        self.assertEqual(openings.validate_params(ok), [])
        bad = dict(ok, mode=5, difficulty=16, squad="特勤分队", roles="坚不可摧", foo=1)
        self.assertEqual(len(openings.validate_params(bad)), 5)
        self.assertTrue(openings.validate_params({k: v for k, v in ok.items() if k != "difficulty"}))
        self.assertEqual(openings.validate_params(dict(ok, theme="BlackFlow", squad="特勤分队", roles="坚不可摧",
                                                      difficulty=3)), [])
        self.assertIn("高规格分队", openings.SQUADS["Phantom"])
        self.assertNotIn("高规格分队", openings.SQUADS["BlackFlow"])

    def test_core_char_against_recruitment(self):
        tmp = Path(tempfile.mkdtemp())
        try:
            m = maares.MaaTree(fixture.make(tmp / "MAA"))
            p = {"theme": "Phantom", "difficulty": 1, "core_char_list": [{"name": "不存在"}]}
            self.assertEqual(len(openings.validate_params(p, m)), 1)
        finally:
            shutil.rmtree(tmp)


class TestUpstreamDelta(unittest.TestCase):
    def test_recruit_delta(self):
        off = {"priority": [{"name": "术师", "opers": [{"name": "甲", "recruit_priority": 900},
                                                      {"name": "乙", "recruit_priority": 800},
                                                      {"name": "乙", "recruit_priority": 700}]}]}
        up = {"priority": [{"name": "术师", "opers": [{"name": "新", "recruit_priority": 990},
                                                     {"name": "甲", "recruit_priority": 875},
                                                     {"name": "乙", "recruit_priority": 1},
                                                     {"name": "乙", "recruit_priority": 2}]}]}
        ops = import_research_v3.recruit_delta(off, up)
        self.assertEqual(ops[0], {"op": "add_oper", "group": "术师", "oper": up["priority"][0]["opers"][0],
                                  "before": "甲"})
        self.assertEqual(ops[1], {"op": "set_oper", "group": "术师", "oper": "甲", "fields": {"recruit_priority": 875}})
        self.assertEqual(len(ops), 2, "重複出現的幹員不比對")


if __name__ == "__main__":
    unittest.main()
