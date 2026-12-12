"""對真實 MAA v6.23.3 資源的整合測試。設 MAA_ROOT=<含 resource/ 的 MAA 目錄> 才會執行。

官方 resource 以符號連結掛進暫存目錄，只會寫入暫存目錄的 cache/，不會動到真實 MAA。
"""
import os
import shutil
import tempfile
import unittest
from pathlib import Path

from maapro import audit, build, draft, install, jsonio, maares

ROOT = os.environ.get("MAA_ROOT")
PACK = Path(__file__).resolve().parents[1] / "strategies" / "phantom"
CTX = {"maa_core": "6.23.3"}


@unittest.skipUnless(ROOT, "未設定 MAA_ROOT")
class TestRealMaa(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.maa = self.tmp / "MAA"
        self.maa.mkdir()
        (self.maa / "resource").symlink_to(Path(ROOT) / "resource", target_is_directory=True)

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def test_audit_counts(self):
        r = audit.audit(maares.MaaTree(self.maa), "Phantom")
        self.assertEqual(r["stages_total"], 54)
        self.assertEqual(r["stages_with_autopilot"], 47)
        self.assertEqual(len(r["stages_without_autopilot"]), 7)
        errs = "\n".join(r["errors"])
        for s in ("大盗当头", "寒渊惜别", "感化"):
            self.assertIn(s, errs)

    def test_all_profiles_build_clean(self):
        pack = build.Pack.load(PACK)
        for prof in ("baseline", "fixes", "trial"):
            res = build.build(maares.MaaTree(self.maa), pack, prof, CTX)
            self.assertFalse([i for i in res.issues if i.level == "error"], prof)
        res = build.build(maares.MaaTree(self.maa), pack, "trial", CTX)
        self.assertEqual(len(res.manifest["applied"]), 11)

    def test_fixes_remove_only_defects(self):
        m = maares.MaaTree(self.maa)
        res = build.build(m, build.Pack.load(PACK), "fixes", CTX)
        for rel, doc in res.docs.items():
            before = m.load_official(rel)[0]["deploy_plan"]
            after = doc["deploy_plan"]
            self.assertTrue(all(e in before for e in after), "fixes 只能刪除條目，不可新增或改動")
            self.assertLessEqual(len(before) - len(after), 2)

    def test_install_cycle_on_real_resource(self):
        inst = install.Installer(self.maa)
        pack = build.Pack.load(PACK)
        r = inst.ensure(pack, "trial", CTX)
        self.assertEqual(r["action"], "installed", r)
        self.assertTrue(inst.status()["healthy"])
        # 安裝結果再審計：fixes 涵蓋的缺陷應消失
        tree = maares.MaaTree(self.maa)  # 此時 cache 裡是我們的檔，視同 MAA 實際會載入的內容
        errs = "\n".join(audit.audit(tree, "Phantom")["errors"])
        for s in ("大盗当头", "寒渊惜别", "感化"):
            self.assertNotIn(s, errs)
        self.assertNotIn("处决者", errs)
        self.assertEqual(audit.audit(tree, "Phantom")["stages_without_autopilot"], [])
        inst.uninstall()
        self.assertEqual(list((self.maa / "cache/resource").rglob("*.json")), [])

    def test_draft_agreement_with_human_plans(self):
        m = maares.MaaTree(self.maa)
        groups = {g["name"] for g in m.load_official(maares.rel_recruitment("Phantom"))[0]["priority"]}
        agree = n = 0
        for st, rel in m.autopilot_files("Phantom").items():
            maps = m.stage_maps("Phantom", st)
            if not maps:
                continue
            n += 1
            g = draft.generate(st, maps[0]["tiles"], groups)
            agree += bool(g and draft.home_agreement(g, m.load_official(rel)[0]))
        self.assertEqual(n, 47)
        self.assertGreaterEqual(agree, 28, "草稿品質不可退步")

    def test_pack_drafts_match_generator(self):
        """stages/ 內的草稿必須等於目前產生器的輸出（避免手改後與演算法脫節）。"""
        m = maares.MaaTree(self.maa)
        groups = {g["name"] for g in m.load_official(maares.rel_recruitment("Phantom"))[0]["priority"]}
        for f in (PACK / "stages").glob("*.json"):
            doc = jsonio.load(f)
            g = draft.generate(doc["stage_name"], m.stage_maps("Phantom", doc["stage_name"])[0]["tiles"], groups)
            self.assertEqual(doc, g, f.name)


if __name__ == "__main__":
    unittest.main()
