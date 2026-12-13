"""v0.4 戰術決策引擎（maapro.tactics）離線單元測試：知識庫、地圖模型、規劃、替代、技能、盤後學習、策略包。"""
import io
import json
import shutil
import tempfile
import unittest
from collections import Counter
from contextlib import redirect_stdout
from pathlib import Path

from maapro import build, cli, jsonio, maares, records, validate
from maapro.tactics import engine, learn, tpack
from maapro.tactics import kb as K
from maapro.tactics.geo import MapModel
from tests import fixture


def make_kb(extra_chars=None, extra_groups=None):
    bd = jsonio.clone(fixture.CHARS)
    bd["chars"].update(extra_chars or {})
    kb = K.KB.from_battle_data(bd)
    rec = jsonio.clone(fixture.RECRUIT)
    rec["priority"] += extra_groups or []
    kb.load_groups(rec)
    return kb, rec


class KnowledgeBase(unittest.TestCase):
    def test_rotate_matches_maacore(self):
        # MaaCore：射程以面向右定義，逆時針 Right→Up→Left→Down，(x,y)→(y,-x)，y 向下
        self.assertEqual(K.rotate([(1, 0)], "right"), [(1, 0)])
        self.assertEqual(K.rotate([(1, 0)], "up"), [(0, -1)])
        self.assertEqual(K.rotate([(1, 0)], "left"), [(-1, 0)])
        self.assertEqual(K.rotate([(1, 0)], "down"), [(0, 1)])

    def test_classify(self):
        self.assertEqual(K.classify(Counter({"MEDIC": 2})), K.HEALER)
        self.assertEqual(K.classify(Counter({"TANK": 1, "WARRIOR": 1})), K.BLOCKER)
        self.assertEqual(K.classify(Counter({"PIONEER": 3})), K.PIONEER)
        self.assertEqual(K.classify(Counter({"SNIPER": 1, "CASTER": 1})), K.RANGED)
        self.assertEqual(K.classify(Counter({"TRAP": 3, "SNIPER": 1})), K.DEVICE)

    def test_groups_and_default_range(self):
        kb, _ = make_kb()
        cls = {g.name: g.cls for g in kb.groups}
        self.assertEqual(cls["地面阻挡"], K.BLOCKER)
        self.assertEqual(cls["高台输出"], K.RANGED)
        self.assertEqual(cls["奶"], K.HEALER)
        self.assertEqual(cls["回费"], K.PIONEER)
        self.assertEqual(kb.attack_range("闪灵", 2), K.DEFAULT_RANGE["MEDIC"])  # fixture 無 rangeId → 職業預設

    def test_roster_formats(self):
        tmp = Path(tempfile.mkdtemp())
        try:
            f = tmp / "r.json"
            f.write_text(json.dumps({"details": {"own_opers": [
                {"id": "x", "name": "山", "own": True, "elite": 2}, {"name": "斑点", "own": False, "elite": 0}]}},
                ensure_ascii=False), encoding="utf-8")
            r = K.Roster.load(f)
            self.assertTrue(r.owns("山"))
            self.assertFalse(r.owns("斑点"))
            self.assertEqual(r.elite_of("山"), 2)
            f.write_text(json.dumps({"能天使": 1}, ensure_ascii=False), encoding="utf-8")
            self.assertEqual(K.Roster.load(f).elite_of("能天使"), 1)
            self.assertTrue(K.Roster.load(None).owns("任何人"))
        finally:
            shutil.rmtree(tmp)


class Geometry(unittest.TestCase):
    def test_map_model(self):
        m = MapModel(fixture.MAP)
        self.assertEqual(len(m.paths), 1)
        self.assertIn((5, 2), m.melee_tiles)
        self.assertNotIn((3, 2), m.melee_tiles)  # tile_floor 不可部署
        self.assertIn((4, 1), m.ranged_tiles)
        self.assertTrue(m.feature((5, 2)).startswith("path:"))
        self.assertTrue(m.feature((4, 1)).startswith("off:"))
        self.assertGreater(m.coverage((4, 1), K.DEFAULT_RANGE["SNIPER"], "down"), 0)
        self.assertEqual(m.face_upstream((5, 2)), "left")


class Planning(unittest.TestCase):
    def plan(self, roster=None, rules=None):
        kb, rec = make_kb()
        return engine.Planner(kb, roster or K.Roster(None), engine.Priors(), rules).plan("无作业关", fixture.MAP), rec

    def test_plan_valid_and_deterministic(self):
        (a, rec), (b, _) = self.plan(), self.plan()
        self.assertEqual(a["doc"], b["doc"])
        doc = a["doc"]
        self.assertTrue(doc["deploy_plan"])
        issues = validate.autopilot(doc, "x", groups={g["name"] for g in rec["priority"]},
                                    maps=[{"tiles": fixture.MAP}],
                                    positions=validate.group_positions(rec, {c["name"]: c for c in fixture.CHARS["chars"].values()}))
        self.assertEqual(validate.errors(issues), [], [str(i) for i in issues])
        self.assertTrue(doc["replacement_home"])
        self.assertEqual(len(a["explain"]), len(doc["deploy_plan"]))

    def test_roster_limits_groups(self):
        res, _ = self.plan(K.Roster({"能天使": 2, "闪灵": 1}))
        used = {g for e in res["doc"]["deploy_plan"] for g in e["groups"]}
        self.assertTrue(used <= {"高台输出", "奶"}, used)

    def test_stage_override(self):
        r = engine.merged_rules({"stage_overrides": {"无作业关": {"slots": {"ranged": 1}}}}, "无作业关")
        self.assertEqual(r["slots"]["ranged"], 1)
        self.assertEqual(r["slots"]["healer"], engine.DEFAULT_RULES["slots"]["healer"])

    def test_adapt_native_only_appends(self):
        kb, _ = make_kb({"c6": {"name": "新盾", "position": "MELEE", "profession": "TANK"}},
                        [{"name": "重装", "opers": [{"name": "新盾"}]}])
        doc, changes = engine.adapt_native(kb, K.Roster({"新盾": 2, "能天使": 2}), fixture.STAGE, fixture.MAP)
        self.assertEqual(doc["deploy_plan"][0]["groups"], ["地面阻挡", "重装"])
        self.assertEqual(doc["deploy_plan"][1], fixture.STAGE["deploy_plan"][1])  # 有擁有幹員的條目不動
        self.assertEqual(len(doc["deploy_plan"]), len(fixture.STAGE["deploy_plan"]))
        self.assertEqual(changes[0]["added"], ["重装"])

    def test_skill_ops(self):
        _, rec = make_kb()
        ops = engine.skill_ops({"skill_overrides": {"山": {"skill_usage": 2, "skill_times": 1}}}, rec)
        self.assertEqual({o["group"] for o in ops}, {"地面阻挡", "地面单切"})
        self.assertEqual(ops[0]["fields"], {"skill_usage": 2, "skill_times": 1})


def runs_with(stage, wins, losses):
    return [records.Run("p", [records.Battle(stage, "win" if i < wins else "lose")]) for i in range(wins + losses)]


class Learning(unittest.TestCase):
    def test_propose_ladder_and_bounds(self):
        runs = runs_with("难关", 2, 10) + runs_with("易关", 10, 0)
        rules, ch = learn.propose(runs, {}, now="t")
        self.assertEqual([c["stage"] for c in ch], ["难关"])
        self.assertEqual(rules["stage_overrides"]["难关"]["slots"]["blocker_extra"],
                         engine.DEFAULT_RULES["slots"]["blocker_extra"] + 1)
        for _ in range(20):
            rules, ch = learn.propose(runs, rules, now="t")
        ov = rules["stage_overrides"]["难关"]
        self.assertEqual(ov["slots"]["blocker_extra"], learn.BOUNDS["slots"]["blocker_extra"][1])
        self.assertLessEqual(ov["slots"]["healer"], learn.BOUNDS["slots"]["healer"][1])
        self.assertTrue(ov["prefer_native"])
        self.assertEqual(ch, [])  # 已到上限：不再變動
        self.assertNotIn("易关", rules["stage_overrides"])

    def test_small_sample_no_change(self):
        _, ch = learn.propose(runs_with("难关", 0, 3), {}, now="t")
        self.assertEqual(ch, [])

    def test_review_validation(self):
        bad = {"stage_overrides": {"x": {"slots": {"ranged": 99}, "deploy_plan": []}}, "maa_source": "..."}
        errs = learn.validate_patch(bad)
        self.assertEqual(len(errs), 3, errs)
        with self.assertRaises(ValueError):
            learn.apply_review({}, bad)
        good = {"stage_overrides": {"x": {"slots": {"healer": 2}, "prefer_native": False}},
                "skill_overrides": {"山": {"skill_usage": 0}}, "rationale": "r"}
        new = learn.apply_review({}, good, now="t")
        self.assertEqual(new["stage_overrides"]["x"]["slots"]["healer"], 2)
        self.assertEqual(new["skill_overrides"]["山"]["skill_usage"], 0)
        self.assertEqual(new["history"][-1]["rationale"], "r")

    def test_bundle(self):
        b = learn.bundle(runs_with("难关", 1, 4), {})
        self.assertIn("难关", b["bundle.md"])
        self.assertIn("worst_stages", json.loads(b["bundle.json"]))


class TacticsPack(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.maa = fixture.make(self.tmp / "MAA")

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def test_generate_build_candidate_only(self):
        m = maares.MaaTree(self.maa)
        gen = tpack.generate(m, "Phantom", K.Roster(None),
                             {"skill_overrides": {"能天使": {"skill_usage": 2, "skill_times": 2}}})
        modes = {r["stage"]: r["mode"] for r in gen["report"]}
        self.assertEqual(modes.get("无作业关"), "new")
        pack = build.Pack.load(tpack.write(gen, self.tmp / "pack"))
        for name in pack.meta["profiles"]:
            self.assertEqual(pack.is_deployable(name), name == "baseline")
        res = build.build(m, pack, "tactics_all", {"maa_version": "v6.23.3"})
        self.assertFalse(res.manifest["deployable"])
        rels = set(res.docs)
        self.assertIn("roguelike/Phantom/autopilot/无作业关.json", rels)
        self.assertIn("roguelike/Phantom/recruitment.json", rels)

    def test_cli(self):
        buf = io.StringIO()
        with redirect_stdout(buf):
            rc = cli.main(["tactics", "plan", "--maa", str(self.maa), "--stage", "无作业关"])
        self.assertEqual(rc, 0)
        self.assertEqual(json.loads(buf.getvalue())["stage_name"], "无作业关")
        runs = self.tmp / "runs.jsonl"
        runs.write_text(records.to_jsonl(runs_with("难关", 1, 9)), encoding="utf-8")
        with redirect_stdout(io.StringIO()):
            self.assertEqual(cli.main(["tactics", "learn", "--runs", str(runs), "--out", str(self.tmp / "r.json")]), 0)
        self.assertIn("难关", jsonio.load(self.tmp / "r.json")["stage_overrides"])


if __name__ == "__main__":
    unittest.main()
