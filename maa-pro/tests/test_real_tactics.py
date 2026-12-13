"""戰術引擎對真實 MAA v6.23.3 資源的整合測試（需 MAA_ROOT）：測試集勝過 v0.1 草稿、各主題策略包可建置。"""
import os
import random
import shutil
import tempfile
import unittest
from pathlib import Path

from maapro import build, maares
from maapro.tactics import evaluate, tpack
from maapro.tactics import kb as K

ROOT = os.environ.get("MAA_ROOT")


@unittest.skipUnless(ROOT, "需要 MAA_ROOT")
class RealTactics(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.maa = maares.MaaTree(Path(ROOT))

    def test_engine_beats_draft_on_held_out(self):
        _, test = evaluate.split(evaluate.dataset(self.maa))
        self.assertGreaterEqual(len(test), 50)
        d, e = evaluate.run(test, "draft_v01"), evaluate.run(test, "engine")
        self.assertGreater(e["f1"], d["f1"] + 0.03)
        self.assertGreaterEqual(e["home"], d["home"])

    def test_packs_build_all_themes(self):
        kb, _ = tpack.load_kb(self.maa, "Phantom")
        names = sorted(n for n, o in kb.opers.items() if o.profession in K.OPER_PROFESSIONS and o.rarity >= 3)
        rnd = random.Random(1)
        small = K.Roster({n: rnd.choice([1, 2]) for n in rnd.sample(names, 60)})
        tmp = Path(tempfile.mkdtemp())
        try:
            for th in maares.THEMES:
                for tag, roster in (("all", K.Roster(None)), ("small", small)):
                    pack = build.Pack.load(tpack.write(tpack.generate(self.maa, th, roster), tmp / f"{th}-{tag}"))
                    res = build.build(self.maa, pack, "tactics_all")
                    self.assertFalse(res.manifest["deployable"])
                    self.assertEqual(build.validate.errors(res.issues), [], th)
        finally:
            shutil.rmtree(tmp)


if __name__ == "__main__":
    unittest.main()
