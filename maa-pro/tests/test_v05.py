"""v0.5：ArknightsGameData 讀取、近似模擬器、局內策略原型、威脅模型、費用排序、戰前攔截、策略包整合。"""
import io
import json
import shutil
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path

from maapro import build, cli, maares, validate
from maapro.gamedata import GameData
from maapro.tactics import engine, sim, tpack
from maapro.tactics import kb as K
from maapro.tactics.threat import DataMapModel
from tests import agd_fixture, fixture
from tests.test_tactics import make_kb


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.gd = GameData(agd_fixture.make(self.tmp / "agd"))
        self.lv = self.gd.level(self.gd.stage_levels("Phantom")["测试关"])

    def tearDown(self):
        shutil.rmtree(self.tmp)


class GameDataTests(Base):
    def test_oper_stats(self):
        o = self.gd.oper("山", 2)
        self.assertEqual(o.char_id, "char_1")  # 同名 TOKEN 不覆蓋真幹員
        self.assertEqual((o.cost, o.block), (10, 2))
        self.assertEqual(o.atk, 620)  # 600 + 信賴 20
        self.assertEqual(o.skills[0]["sp_cost"], 5)
        self.assertFalse(o.arts)
        self.assertIsNone(self.gd.oper("不存在"))

    def test_range_orientation_matches_maa(self):
        # range_table row 向上為正 → MAA y 向下為正
        self.assertIn((1, -1), self.gd.range_table["3-1"])
        self.assertEqual(sorted(self.gd.range_table["3-1"]),
                         sorted((c, -r) for r in (-1, 0, 1) for c in (0, 1, 2)))

    def test_level_coordinates_routes_waits(self):
        self.assertEqual((self.lv.width, self.lv.height), (7, 5))
        self.assertEqual(self.lv.tiles[2][0]["tileKey"], "tile_start")
        r0, r1 = self.lv.routes[0], self.lv.routes[1]
        self.assertEqual(r0["cells"][0], (0, 2))
        self.assertEqual(r0["cells"][-1], (6, 2))
        self.assertEqual(r1["waits"], {0: 5.0})
        self.assertEqual(self.lv.routes[2]["cells"], [])  # 無效路線

    def test_waves_flatten(self):
        sp = self.lv.spawns
        w0 = [s for s in sp if s.wave == 0]
        self.assertEqual(sorted(s.offset for s in w0 if s.route == 0), [0.0, 2.0, 4.0])
        weights = sorted(s.weight for s in w0 if s.route == 1)
        self.assertEqual(weights, [0.25, 0.75])  # 隨機組依 weight 取期望值
        self.assertFalse(next(s for s in w0 if s.enemy == "enemy_statue").blocks)
        self.assertEqual([s.enemy for s in sp if s.wave == 1], ["enemy_archer"])

    def test_enemy_and_relics(self):
        e = self.lv.enemies["enemy_archer"]
        self.assertEqual((e.apply_way, e.range_radius, e.atk), ("RANGED", 2.0, 300.0))
        rel = self.gd.relics("Phantom")
        self.assertEqual([(r["name"], r["buffs"]) for r in rel], [("测试藏品", ["char_attribute_mul"])])


class SimTests(Base):
    def plan(self, *entries):
        return [{"oper": o, "elite": 2, "tile": t, "direction": d} for o, t, d in entries]

    def test_empty_plan_leaks_everything(self):
        b = sim.Battle(self.lv, self.gd, [], seed=0)
        r = b.run()
        self.assertEqual(r["kills"], 0)
        self.assertEqual(r["leaks"], r["total"] - r["unresolved"])
        self.assertEqual(r["unresolved"], 1)  # 待命 9999 秒的雕像不阻擋波次、不算漏怪

    def test_blocker_and_waves(self):
        p = self.plan(("斑点", (5, 2), "left"), ("能天使", (4, 1), "down"))
        b = sim.Battle(self.lv, self.gd, p, seed=0)
        r = b.run()
        self.assertGreater(r["kills"], 0)
        self.assertLess(r["leaks"], sim.Battle(self.lv, self.gd, [], seed=0).run()["leaks"])
        # 第二波（弓手）要等第一波（會阻擋波次的敵人）清完才出
        self.assertGreaterEqual(b.wave, 1)

    def test_deterministic(self):
        p = self.plan(("山", (5, 2), "left"))
        self.assertEqual(sim.simulate(self.lv, self.gd, p, seeds=2), sim.simulate(self.lv, self.gd, p, seeds=2))

    def test_unbuildable_and_position(self):
        b = sim.Battle(self.lv, self.gd, [], seed=0)
        self.assertIsNone(b.can_deploy("山", 2, (3, 2)))      # tile_floor
        self.assertIsNone(b.can_deploy("能天使", 2, (5, 2)))  # 遠程不能放地面
        self.assertIsNotNone(b.can_deploy("山", 2, (5, 2)))

    def test_smart_policy_intercepts(self):
        reserves = [{"oper": "斑点", "elite": 2}]
        p = self.plan(("能天使", (1, 1), "up"))  # 射程朝上、碰不到道路 → 原生策略全漏
        native = sim.simulate(self.lv, self.gd, p, seeds=1)
        smart = sim.simulate(self.lv, self.gd, p, seeds=1, policy_factory=lambda: sim.SmartPolicy(reserves))
        self.assertLess(smart["leaks"], native["leaks"])

    def test_plan_from_doc(self):
        kb, _ = make_kb()
        plan, reserves = sim.plan_from_doc(fixture.STAGE, kb, K.Roster(None), self.gd, self.lv.tiles)
        self.assertEqual([p["oper"] for p in plan], ["山", "能天使"])  # (3,2) 不可部署、处决者不存在 → 略過
        self.assertTrue(all(r["oper"] not in ("山", "能天使") for r in reserves))


class EngineV05Tests(Base):
    def test_threat_model(self):
        m = DataMapModel(fixture.MAP, level=self.lv)
        self.assertEqual(len(m.paths), 1)  # 路線 0、1 cells 相同 → 去重
        self.assertLess(m.arrival[(1, 2)], m.arrival[(5, 2)])
        self.assertGreater(m.exposure.get((5, 1), 0), 0)  # 弓手射程 2

    def test_plan_with_level_orders_and_validates(self):
        kb, rec = make_kb()
        res = engine.Planner(kb, K.Roster(None)).plan("无作业关", fixture.MAP, level=self.lv)
        doc = res["doc"]
        self.assertIn("tactics v2", doc["doc"])
        cls = [e["cls"] for e in res["explain"]]
        if K.PIONEER in cls:
            self.assertEqual(cls[0], K.PIONEER)
        issues = validate.autopilot(doc, "x", groups={g["name"] for g in rec["priority"]},
                                    maps=[{"tiles": fixture.MAP}],
                                    positions=validate.group_positions(
                                        rec, {c["name"]: c for c in fixture.CHARS["chars"].values()}))
        self.assertEqual(validate.errors(issues), [])
        self.assertTrue(any("arrival_s" in e for e in res["explain"]))

    def test_user_rules_override_data_defaults(self):
        kb, _ = make_kb()
        p = engine.Planner(kb, K.Roster(None), rules={"block_end_peak": 3.0})
        p.plan("无作业关", fixture.MAP, level=self.lv)
        self.assertEqual(p._peak, 3.0)
        p2 = engine.Planner(kb, K.Roster(None))
        p2.plan("无作业关", fixture.MAP, level=self.lv)
        self.assertEqual(p2._peak, engine.DATA_RULES["block_end_peak"])

    def test_backstops(self):
        kb, _ = make_kb()
        doc = {"stage_name": "x", "deploy_plan": [{"groups": ["高台输出"], "location": [4, 1], "direction": "down"}]}
        out, ch = engine.add_backstops(kb, K.Roster(None), doc, fixture.MAP, self.lv)
        self.assertEqual(len(ch), 1)
        self.assertEqual(out["deploy_plan"][:1], doc["deploy_plan"])  # 只追加在最後
        loc = tuple(out["deploy_plan"][-1]["location"])
        self.assertEqual(fixture.MAP[loc[1]][loc[0]]["buildableType"], 1)
        again, ch2 = engine.add_backstops(kb, K.Roster(None), out, fixture.MAP, self.lv)
        self.assertEqual(ch2, [])  # 冪等


class PackAndCli(Base):
    def setUp(self):
        super().setUp()
        self.maa = fixture.make(self.tmp / "MAA")

    def test_pack_with_gamedata(self):
        m = maares.MaaTree(self.maa)
        gen = tpack.generate(m, "Phantom", K.Roster(None), gamedata=self.gd)
        new = [p for p in gen["patches"].values() if p["kind"] == "tactics_engine_plan"]
        self.assertTrue(new)
        self.assertIn("tactics v2", gen["stages"][new[0]["create_from"]]["doc"])
        pack = build.Pack.load(tpack.write(gen, self.tmp / "pack"))
        for prof in pack.meta["profiles"]:
            self.assertEqual(pack.is_deployable(prof), prof == "baseline")
            build.build(m, pack, prof)

    def test_cli_sim_and_data(self):
        buf = io.StringIO()
        with redirect_stdout(buf):
            rc = cli.main(["tactics", "sim", "--maa", str(self.maa), "--gamedata", str(self.tmp / "agd"),
                           "--stage", "测试关", "--policy", "smart", "--seeds", "1"])
        self.assertEqual(rc, 0)
        r = json.loads(buf.getvalue())
        self.assertEqual((r["plan"], r["policy"]), ("official", "smart"))
        buf = io.StringIO()
        with redirect_stdout(buf):
            cli.main(["tactics", "data", "--gamedata", str(self.tmp / "agd"), "--what", "summary"])
        self.assertEqual(json.loads(buf.getvalue())["stages"], 2)


if __name__ == "__main__":
    unittest.main()
