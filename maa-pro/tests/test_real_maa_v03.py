"""v0.3 各主題策略包對真實 MAA v6.23.3 資源的整合測試（需 MAA_ROOT）。"""
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from maapro import audit, build, install, jsonio, maares, openings, triage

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


    def test_research_v3_triage_numbers(self):
        data = jsonio.load(HERE / "tools/data/research-v3.json")
        r = triage.triage(maares.MaaTree(self.maa), data["issues"], PACKS)
        self.assertEqual(r["summary"], {
            "confirmed": {"harmless": 30, "intent_defect": 2},
            "review": {"real_defect": 9},
            "coverage": {"generic_fallback": 216, "native_dead_name": 2, "not_a_stage": 3, "native_present": 2}})
        for row in r["rows"]:
            if row["class"] in ("real_defect", "intent_defect", "native_dead_name"):
                self.assertTrue(row["handled_by"], f"{row['theme']} {row['stage']} 沒有對應補丁")
        committed = jsonio.load(HERE / "docs/research-v3-triage.json")
        self.assertEqual(committed["summary"], r["summary"])

    def test_dead_and_shadowed_native_files(self):
        m = maares.MaaTree(self.maa)
        dead = {t: [d["stage"] for d in audit.audit(m, t)["dead_stage_files"]] for t in maares.THEMES}
        self.assertEqual(dead["Sarkaz"], ["盲盒广场", "血脉之辨"])
        self.assertEqual(dead["JieGarden"], ["往事暗哑"])
        self.assertEqual(dead["BlackFlow"], ["暗箭难防"])
        self.assertEqual(m.global_stage_files()["暗箭难防"][0], "BlackFlow")

    def test_alias_candidates_fit_target_map(self):
        m = maares.MaaTree(self.maa)
        for d, stage in (("sarkaz", "盲盒商场"), ("jiegarden", "往事喑哑")):
            res = build.build(m, build.Pack.load(PACKS / d), "candidate_alias", CTX)
            doc = next(v for k, v in res.docs.items() if k.endswith(f"/{stage}.json"))
            self.assertEqual(doc["stage_name"], stage)
            self.assertTrue(m.stage_maps(res.manifest["theme"], stage))

    def test_select_all_themes_then_rollback(self):
        inst = install.Installer(self.maa)
        sel = [(build.Pack.load(d), "fixes") for d in sorted(PACKS.iterdir())]
        self.assertEqual(inst.ensure_selection(sel, CTX)["action"], "installed")
        tree = maares.MaaTree(self.maa)
        for pk, _ in sel:
            r = audit.audit(tree, pk.theme)
            self.assertEqual([s for s, f in r["stage_fit"].items() if audit.fix_eligible(f)], [], pk.theme)
        g1 = inst.status()["current"]["id"]
        cand = [(build.Pack.load(PACKS / "phantom"), "candidate_all")]
        self.assertEqual(inst.ensure_selection(cand, CTX)["action"], "refused")
        self.assertEqual(inst.ensure_selection(cand, CTX, allow_candidate=True)["action"], "installed")
        self.assertEqual(inst.rollback()["id"], g1)
        self.assertEqual(inst.ensure_selection(sel, {"maa_core": "6.24.1"})["action"], "fallback_original")
        self.assertEqual(list((self.maa / "cache/resource").rglob("*.json")), [])

    def test_openings_valid_except_user_input(self):
        m = maares.MaaTree(self.maa)
        for d in sorted(PACKS.iterdir()):
            f = d / "openings.json"
            if not f.is_file():
                continue
            for o in jsonio.load(f)["openings"]:
                self.assertFalse(o["deployable"])
                errs = openings.validate_params(o["params"], m)
                if o["required_user_input"]:
                    self.assertTrue(all("difficulty" in e for e in errs), errs)
                    filled = dict(o["params"], difficulty=1)
                    self.assertEqual(openings.validate_params(filled, m), [])
                else:
                    self.assertEqual(errs, [], o["id"])

    def test_v01_pack_untouched(self):
        digest = build.Pack.load(HERE / "strategies/phantom").digest()
        self.assertEqual(digest, V01_DIGEST, "v0.1 策略包（v0.2 批次測試使用中）不可變動")


V01_DIGEST = "3110f7b4d1e43e379f02e971238c2efc62bda939013e384f418555ef8facf3a1"  # commit 5062e76


if __name__ == "__main__":
    unittest.main()
