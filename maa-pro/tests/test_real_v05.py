"""v0.5 真實資料整合測試：需要 MAA_ROOT 與 AGD_ROOT（本機 ArknightsGameData clone）。"""
import os
import unittest
from pathlib import Path

from maapro import maares
from maapro.gamedata import GameData
from maapro.tactics import evaluate, sim
from maapro.tactics import kb as K
from maapro.tactics.engine import Planner

MAA, AGD = os.environ.get("MAA_ROOT"), os.environ.get("AGD_ROOT")


@unittest.skipUnless(MAA and AGD, "需要 MAA_ROOT 與 AGD_ROOT")
class RealV05(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.maa, cls.gd = maares.MaaTree(Path(MAA)), GameData(Path(AGD))

    def test_coverage(self):
        for th in maares.THEMES:
            sl = self.gd.stage_levels(th)
            names = self.maa.theme_stage_names(th)
            self.assertEqual([n for n in names if n not in sl], [], th)
            lv = self.gd.level(sl[names[0]])
            self.assertEqual((lv.height, lv.width), (len(self.maa.stage_maps(th, names[0])[0]["tiles"]),
                                                     len(self.maa.stage_maps(th, names[0])[0]["tiles"][0])))
        bd_ranges = __import__("json").loads(self.maa.official_path("battle_data.json")[0].read_text("utf-8"))["ranges"]
        for rid, pts in list(bd_ranges.items())[:20]:
            self.assertEqual(sorted(map(tuple, pts)), sorted(self.gd.range_table.get(rid, [])), rid)

    def test_v05_home_and_smart_policy_on_held_out(self):
        _, test = evaluate.split(evaluate.dataset(self.maa))
        ro = K.Roster(None)
        h4 = h5 = 0.0
        native = smart = 0.0
        n = 0
        for c in test:
            lid = self.gd.stage_levels(c.theme).get(c.stage)
            lv = self.gd.level(lid) if lid else None
            if not lv or not lv.spawns:
                continue
            n += 1
            p = Planner(c.kb, ro)
            h4 += evaluate.score_doc(c, p.plan(c.stage, c.tiles)["doc"])["home"]
            h5 += evaluate.score_doc(c, p.plan(c.stage, c.tiles, level=lv)["doc"])["home"]
            plan, res = sim.plan_from_doc(c.human, c.kb, ro, self.gd, lv.tiles)
            native += sim.simulate(lv, self.gd, plan, seeds=1, power=2.0, limit_bonus=2)["leaks"]
            smart += sim.simulate(lv, self.gd, plan, seeds=1, power=2.0, limit_bonus=2,
                                  policy_factory=lambda res=res: sim.SmartPolicy(res))["leaks"]
        self.assertGreater(n, 50)
        self.assertGreater(h5, h4)              # v0.5 阻擋點更接近人工
        self.assertLess(smart, native * 0.9)    # 局內動態策略至少少 10% 漏怪


if __name__ == "__main__":
    unittest.main()
