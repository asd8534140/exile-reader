"""v0.3 各主題策略包對真實 MAA v6.23.3 資源的整合測試（需 MAA_ROOT）。"""
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from maapro import audit, build, install, jsonio, maares

ROOT = os.environ.get("MAA_ROOT")
HERE = Path(__file__).resolve().parents[1]
PACKS = HERE / "packs"
CTX = {"maa_core": "6.23.3"}


@unittest.skipUnless(ROOT, "未設定 MAA_ROOT")
class TestPacksV03(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.maa = self.tmp / "MAA"
        self.maa.mkdir()
        (self.maa / "resource").symlink_to(Path(ROOT) / "resource", target_is_directory=True)

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def test_every_theme_every_profile_builds(self):
        m = maares.MaaTree(self.maa)
        themes = set()
        for d in sorted(PACKS.iterdir()):
            pack = build.Pack.load(d)
            themes.add(pack.theme)
            self.assertEqual(pack.schema, 2)
            for prof, meta in pack.meta["profiles"].items():
                res = build.build(m, pack, prof, CTX)
                self.assertFalse(build.validate.errors(res.issues), f"{d.name}/{prof}")
                self.assertNotIn("op_skipped", [i.code for i in res.issues], f"{d.name}/{prof} 不應有失效 op")
                if meta["deployable"]:
                    self.assertTrue(all(a["evidence_level"] in build.VERIFIED_EVIDENCE
                                        for a in res.manifest["applied"]))
        self.assertEqual(themes, set(maares.THEMES))

    def test_fixes_clear_static_errors(self):
        for d in sorted(PACKS.iterdir()):
            pack = build.Pack.load(d)
            inst = install.Installer(self.maa)
            self.assertEqual(inst.ensure(pack, "fixes", CTX)["action"], "installed")
            r = audit.audit(maares.MaaTree(self.maa), pack.theme)
            left = [s for s, f in r["stage_fit"].items() if audit.fix_eligible(f)]
            self.assertEqual(left, [], f"{pack.theme} fixes 後仍有可修缺陷")
            inst.uninstall()

    def test_candidates_refused_by_default(self):
        pack = build.Pack.load(PACKS / "phantom")
        r = install.Installer(self.maa).ensure(pack, "candidate_all", CTX)
        self.assertEqual(r["action"], "refused")

    def test_phantom_v03_superset_of_v01(self):
        m = maares.MaaTree(self.maa)
        v01 = build.build(m, build.Pack.load(HERE / "strategies/phantom"), "fixes", CTX).docs
        v03 = build.build(m, build.Pack.load(PACKS / "phantom"), "fixes", CTX).docs
        self.assertEqual(v01, v03, "v0.3 fixes 必須與 v0.1 fixes 輸出相同")
        trial = build.build(m, build.Pack.load(HERE / "strategies/phantom"), "trial", CTX).docs
        cand = build.build(m, build.Pack.load(PACKS / "phantom"), "candidate_all", CTX).docs
        for rel, doc in trial.items():
            if not rel.endswith("覆水难收.json"):
                self.assertEqual(cand[rel], doc, rel)
        boss = cand["roguelike/Phantom/autopilot/覆水难收.json"]
        self.assertIn([3, 6], [e["location"] for e in boss["deploy_plan"]])

    def test_generator_reproducible(self):
        out = self.tmp / "gen"
        subprocess.run([sys.executable, str(HERE / "tools/gen_packs.py"), "--maa", str(self.maa), "--out", str(out)],
                       check=True, capture_output=True)
        for f in sorted(PACKS.rglob("*.json")):
            g = out / f.relative_to(PACKS)
            self.assertTrue(g.is_file(), f)
            self.assertEqual(jsonio.load(g), jsonio.load(f), f"{f.relative_to(PACKS)} 與產生器輸出不同（請重跑 gen_packs）")
        self.assertEqual(len(list(out.rglob("*.json"))), len(list(PACKS.rglob("*.json"))))


if __name__ == "__main__":
    unittest.main()
