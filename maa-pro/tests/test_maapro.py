import contextlib
import io
import json
import shutil
import tempfile
import unittest
from pathlib import Path

from maapro import build, draft, install, jsonio, maares, patches, records, validate
from maapro import cli
from tests import fixture

FIX_STAGE = {"id": "F1", "target": "autopilot", "stage": "测试关",
             "ops": [{"op": "remove_entry", "match": {"location": [3, 2]}}]}


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.maa = fixture.make(self.tmp / "MAA")

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def pack(self, plist, **kw):
        return build.Pack.load(fixture.make_pack(self.tmp / f"pack{len(list(self.tmp.iterdir()))}", plist, **kw))


class TestPatches(unittest.TestCase):
    def test_recruitment_ops_by_name(self):
        doc = jsonio.clone(fixture.RECRUIT)
        out = patches.apply_ops("recruitment", doc, [
            {"op": "set_oper", "group": "地面阻挡", "oper": "斑点", "fields": {"recruit_priority": 500}},
            {"op": "move_oper", "group": "地面阻挡", "oper": "斑点", "before": "山"},
            {"op": "add_oper", "group": "奶", "oper": {"name": "白面鸮"}, "after": "闪灵"},
        ])
        g = out["priority"][0]["opers"]
        self.assertEqual([o["name"] for o in g], ["斑点", "山"])
        self.assertEqual(g[0]["recruit_priority"], 500)
        self.assertEqual([o["name"] for o in out["priority"][2]["opers"]], ["闪灵", "白面鸮"])
        self.assertEqual(doc, fixture.RECRUIT, "原文件不可被修改")

    def test_missing_target_fails(self):
        with self.assertRaises(patches.PatchError):
            patches.apply_ops("recruitment", fixture.RECRUIT,
                              [{"op": "set_oper", "group": "不存在", "oper": "山", "fields": {}}])

    def test_ambiguous_match_requires_all(self):
        doc = {"stage_name": "x", "deploy_plan": [{"groups": ["a"], "location": [1, 1]},
                                                   {"groups": ["b"], "location": [1, 1]}]}
        with self.assertRaises(patches.PatchError):
            patches.apply_ops("autopilot", doc, [{"op": "remove_entry", "match": {"location": [1, 1]}}])
        out = patches.apply_ops("autopilot", doc, [{"op": "remove_entry", "match": {"location": [1, 1]}, "all": True}])
        self.assertEqual(out["deploy_plan"], [])

    def test_shopping_and_encounter(self):
        s = patches.apply_ops("shopping", {"theme": "Phantom", "priority": [{"name": "a"}, {"name": "b"}]},
                              [{"op": "move_item", "name": "b", "before": "a"}])
        self.assertEqual([i["name"] for i in s["priority"]], ["b", "a"])
        e = patches.apply_ops("encounter", {"theme": "Phantom", "stage": [{"name": "x", "choose": 1}]},
                              [{"op": "set_event", "name": "x", "fields": {"choose": 2}}])
        self.assertEqual(e["stage"][0]["choose"], 2)


class TestValidate(Base):
    def test_audit_finds_defects(self):
        m = maares.MaaTree(self.maa)
        rec = m.load_official(maares.rel_recruitment("Phantom"))[0]
        pos = validate.group_positions(rec, m.chars_by_name())
        iss = validate.autopilot(fixture.STAGE, "s", groups={g["name"] for g in rec["priority"]},
                                 maps=m.stage_maps("Phantom", "测试关"), positions=pos)
        codes = {(i.level, i.code) for i in iss}
        self.assertIn(("error", "unbuildable"), codes)
        self.assertIn(("warning", "dead_entry"), codes)

    def test_position_mismatch(self):
        m = maares.MaaTree(self.maa)
        rec = m.load_official(maares.rel_recruitment("Phantom"))[0]
        doc = {"stage_name": "测试关", "deploy_plan": [{"groups": ["奶"], "location": [1, 2]}]}  # 奶 放近戰格
        iss = validate.autopilot(doc, "s", groups={"奶"}, maps=m.stage_maps("Phantom", "测试关"),
                                 positions=validate.group_positions(rec, m.chars_by_name()))
        self.assertEqual([i.code for i in validate.errors(iss)], ["position_mismatch"])

    def test_schema_errors_mirror_maacore(self):
        self.assertTrue(validate.errors(validate.recruitment({"priority": []})))
        self.assertTrue(validate.errors(validate.recruitment({"theme": "Phantom", "priority": []})),
                        "缺 team_complete_condition 會讓 MAA 的 at() 失敗")
        self.assertTrue(validate.errors(validate.shopping({"theme": "P", "priority": [{"name": "x", "roles": ["X"]}]})))
        self.assertTrue(validate.errors(validate.autopilot({"stage_name": "a", "role_order": ["warrior", "warrior"]}, "a")))


class TestBuild(Base):
    def test_build_fix_and_manifest(self):
        res = build.build(maares.MaaTree(self.maa), self.pack([FIX_STAGE]), "all", {"maa_core": "6.23.3"})
        rel = "roguelike/Phantom/autopilot/测试关.json"
        self.assertEqual(len(res.docs[rel]["deploy_plan"]), 3)
        self.assertEqual(res.manifest["bases"][rel]["source"], "resource")
        out = build.write(res, self.tmp / "out")
        self.assertEqual(jsonio.sha256_file(out / "resource" / rel), res.manifest["outputs"][rel])

    def test_fail_closed_when_result_invalid(self):
        bad = {"id": "B1", "target": "autopilot", "stage": "测试关",
               "ops": [{"op": "set_entry", "match": {"location": [5, 2]}, "fields": {"location": [3, 2]}}]}
        with self.assertRaises(build.BuildError):
            build.build(maares.MaaTree(self.maa), self.pack([FIX_STAGE, bad]), "all", {"maa_core": "6.23.3"})

    def test_compat_rejects_other_core(self):
        with self.assertRaises(build.BuildError):
            build.build(maares.MaaTree(self.maa), self.pack([FIX_STAGE]), "all", {"maa_core": "6.24.0"})

    def test_draft_skipped_when_official_exists(self):
        p = {"id": "D1", "target": "autopilot", "stage": "测试关", "create_from": "stages/测试关.json", "ops": []}
        res = build.build(maares.MaaTree(self.maa),
                          self.pack([p], stages={"测试关": {"stage_name": "测试关"}}), "all", {"maa_core": "6.23.3"})
        self.assertEqual(res.docs, {})
        self.assertEqual(res.manifest["skipped"][0]["id"], "D1")

    def test_draft_override_official(self):
        p = {"id": "D1", "target": "autopilot", "stage": "测试关", "create_from": "stages/测试关.json",
             "on_official_exists": "override", "ops": []}
        mine = {"stage_name": "测试关", "deploy_plan": [{"groups": ["地面阻挡"], "location": [5, 2]}]}
        res = build.build(maares.MaaTree(self.maa), self.pack([p], stages={"测试关": mine}), "all", {"maa_core": "6.23.3"})
        self.assertEqual(res.docs["roguelike/Phantom/autopilot/测试关.json"], mine)

    def test_new_stage_from_draft(self):
        m = maares.MaaTree(self.maa)
        doc = draft.generate("无作业关", m.stage_maps("Phantom", "无作业关")[0]["tiles"],
                             {g["name"] for g in fixture.RECRUIT["priority"]})
        p = {"id": "D1", "target": "autopilot", "stage": "无作业关", "create_from": "stages/无作业关.json", "ops": []}
        res = build.build(m, self.pack([p], stages={"无作业关": doc}), "all", {"maa_core": "6.23.3"})
        self.assertIn("roguelike/Phantom/autopilot/无作业关.json", res.docs)

    def test_applies_to_context(self):
        p = dict(FIX_STAGE, applies_to={"difficulty": [15]})
        res = build.build(maares.MaaTree(self.maa), self.pack([p]), "all", {"maa_core": "6.23.3", "difficulty": 5})
        self.assertEqual(res.docs, {})
        res = build.build(maares.MaaTree(self.maa), self.pack([p]), "all", {"maa_core": "6.23.3", "difficulty": 15})
        self.assertEqual(len(res.docs), 1)


class TestInstall(Base):
    rel = "roguelike/Phantom/autopilot/测试关.json"

    def _build_dir(self, plist, name="b"):
        inst = install.Installer(self.maa)
        res = build.build(inst.tree(), self.pack(plist), "all", {"maa_core": "6.23.3"})
        return build.write(res, self.tmp / name)

    def test_install_uninstall_restores_exact_bytes(self):
        cache_file = self.maa / "cache/resource" / self.rel
        cache_file.parent.mkdir(parents=True)
        original = json.dumps(fixture.STAGE, ensure_ascii=False).encode()
        cache_file.write_bytes(original)  # MAA 熱更新留下的官方 cache 檔
        inst = install.Installer(self.maa)
        inst.install(self._build_dir([FIX_STAGE]))
        self.assertTrue(inst.status()["healthy"])
        self.assertNotEqual(cache_file.read_bytes(), original)
        self.assertEqual(jsonio.load(cache_file)["deploy_plan"].__len__(), 3)
        inst.uninstall()
        self.assertEqual(cache_file.read_bytes(), original)
        self.assertTrue((self.maa / "resource" / self.rel).is_file(), "原版 resource 不可被動到")

    def test_uninstall_deletes_when_no_prior_cache(self):
        inst = install.Installer(self.maa)
        inst.install(self._build_dir([FIX_STAGE]))
        inst.uninstall()
        self.assertFalse((self.maa / "cache/resource" / self.rel).exists())

    def test_rollback_generations(self):
        inst = install.Installer(self.maa)
        g1 = inst.install(self._build_dir([FIX_STAGE], "b1"))
        p2 = {"id": "F2", "target": "shopping", "ops": [{"op": "move_item", "name": "《大静谧》", "before": "金酒之杯"}]}
        inst.install(self._build_dir([p2], "b2"))
        self.assertFalse((self.maa / "cache/resource" / self.rel).exists(), "新一代不含的檔要還原")
        self.assertEqual(inst.rollback()["id"], g1["id"])
        self.assertTrue((self.maa / "cache/resource" / self.rel).exists())
        self.assertFalse((self.maa / "cache/resource/roguelike/Phantom/shopping.json").exists())
        self.assertIsNone(inst.rollback())
        self.assertFalse((self.maa / "cache/resource" / self.rel).exists())

    def test_ensure_reapplies_after_hot_update(self):
        inst = install.Installer(self.maa)
        pack = self.pack([FIX_STAGE])
        self.assertEqual(inst.ensure(pack, "all", {"maa_core": "6.23.3"})["action"], "installed")
        self.assertEqual(inst.ensure(pack, "all", {"maa_core": "6.23.3"})["action"], "none")
        # 模擬 MAA 熱更新：官方新版作業覆蓋了我們的檔（多了一條部署）
        newer = jsonio.clone(fixture.STAGE)
        newer["deploy_plan"].append({"groups": ["回费"], "location": [4, 2], "direction": "left"})
        jsonio.dump(newer, self.maa / "cache/resource" / self.rel)
        self.assertEqual(inst.status()["files"][self.rel], "replaced_by_update")
        r = inst.ensure(pack, "all", {"maa_core": "6.23.3"})
        self.assertEqual(r["action"], "installed")
        doc = jsonio.load(self.maa / "cache/resource" / self.rel)
        self.assertIn([4, 2], [e["location"] for e in doc["deploy_plan"]], "要以熱更新後的新官方檔為基底")
        self.assertNotIn([3, 2], [e["location"] for e in doc["deploy_plan"]], "補丁要重新套用")
        inst.uninstall()
        self.assertEqual(jsonio.load(self.maa / "cache/resource" / self.rel), newer, "移除後留下最新官方檔")

    def test_ensure_falls_back_to_original(self):
        inst = install.Installer(self.maa)
        inst.ensure(self.pack([FIX_STAGE]), "all", {"maa_core": "6.23.3"})
        broken = {"id": "X", "target": "autopilot", "stage": "测试关",
                  "ops": [{"op": "remove_entry", "match": {"location": [9, 9]}}]}
        r = inst.ensure(self.pack([broken]), "all", {"maa_core": "6.23.3"})
        self.assertEqual(r["action"], "fallback_original")
        self.assertFalse((self.maa / "cache/resource" / self.rel).exists())


class TestDraft(unittest.TestCase):
    def test_block_on_path_facing_spawn(self):
        doc = draft.generate("t", fixture.MAP, {g["name"] for g in fixture.RECRUIT["priority"]})
        self.assertEqual(doc["replacement_home"], [{"location": [5, 2], "direction": "left"}])
        block = [e for e in doc["deploy_plan"] if "地面阻挡" in e["groups"]][0]
        self.assertEqual(block["location"], [5, 2])
        ranged = [e for e in doc["deploy_plan"] if "高台输出" in e["groups"]][0]
        self.assertIn(fixture.MAP[ranged["location"][1]][ranged["location"][0]]["buildableType"], (2, 3))


class TestRecords(unittest.TestCase):
    @staticmethod
    def stream(stages, fail_at=None, passed=True):
        lines = []
        for i, s in enumerate(stages):
            lines.append({"msg": 20003, "details": {"what": "StageInfo", "details": {"name": s}}})
            flag = "Phantom@Roguelike@MissionFailedFlag" if i == fail_at else "Phantom@Roguelike@MissionCompletedFlag"
            lines.append({"msg": 20001, "details": {"subtask": "ProcessTask", "details": {"task": flag}}})
            lines.append({"msg": 20003, "details": {"what": "RoguelikeCombatEnd"}})
        lines.append({"msg": 20003, "details": {"what": "RoguelikeSettlement", "details": {"game_pass": passed}}})
        return [json.dumps(x, ensure_ascii=False) for x in lines]

    def test_parse(self):
        runs = records.parse_callbacks(self.stream(["a", "b"], fail_at=1, passed=False) + self.stream(["a"]), "base")
        self.assertEqual([r.result for r in runs], ["fail", "pass"])
        self.assertEqual([b.result for b in runs[0].battles], ["win", "lose"])
        back = records.from_jsonl(records.to_jsonl(runs).splitlines())
        self.assertEqual(back[0].battles[1].stage, "b")

    def test_compare_rules(self):
        mk = lambda prof, n, k: [records.Run(prof, [records.Battle("a", "win")], "pass") for _ in range(k)] + \
            [records.Run(prof, [records.Battle("a", "lose")], "fail") for _ in range(n - k)]  # noqa: E731
        self.assertEqual(records.compare(mk("A", 10, 5) + mk("B", 10, 9), "A", "B")["decision"], "need_more")
        self.assertEqual(records.compare(mk("A", 40, 12) + mk("B", 40, 30), "A", "B")["decision"], "promote")
        self.assertEqual(records.compare(mk("A", 40, 30) + mk("B", 40, 12), "A", "B")["decision"], "reject")
        lo, hi = records.wilson(5, 10)
        self.assertTrue(0.2 < lo < 0.5 < hi < 0.8)


class TestCli(Base):
    def test_audit_and_build(self):
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            self.assertEqual(cli.main(["audit", "--maa", str(self.maa)]), 0)
            pack = fixture.make_pack(self.tmp / "p", [FIX_STAGE])
            self.assertEqual(cli.main(["build", "--maa", str(self.maa), "--pack", str(pack), "--profile", "all",
                                       "--ctx", "maa_core=6.23.3", "--out", str(self.tmp / "o")]), 0)
        self.assertIn("unbuildable", buf.getvalue())


if __name__ == "__main__":
    unittest.main()
