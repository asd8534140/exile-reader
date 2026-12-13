"""v0.6 真實資源整合測試：MAA_ROOT（本機 MAA 資源與 ONNX 模型）、MAA_SRC（MAA 原始碼，核對交接研究結論）。"""
import os
import re
import unittest
from pathlib import Path

from maapro.battle.tiles import TileMap

MAA, SRC = os.environ.get("MAA_ROOT"), os.environ.get("MAA_SRC")
try:
    import cv2
    import numpy as np
    from maapro.battle import vision as V
    HAVE_CV = V.available()
except ImportError:  # pragma: no cover
    HAVE_CV = False


@unittest.skipUnless(MAA, "需要 MAA_ROOT")
class RealTiles(unittest.TestCase):
    def test_buttons_match_maa_fixed_rois(self):
        tm = TileMap.load(MAA, "obt/roguelike/ro1/level_rogue1_b-1")
        self.assertIsNotNone(tm)
        tasks = V.load_tasks(MAA) if HAVE_CV else {}
        rx, ry = tm.retreat_button()
        sx, sy = tm.skill_button()
        if tasks:
            x, y, w, h = tasks["BattleOperRetreat"]["roi"]
            self.assertTrue(x <= rx <= x + w and y <= ry <= y + h)
            x, y, w, h = tasks["BattleUseSkillJustClick"]["specificRect"]
            self.assertLess(abs(sx - (x + w / 2)) + abs(sy - (y + h / 2)), 50)  # 固定備援點擊位，實際用相機算出的位置
        for yy in range(tm.h):
            for xx in range(tm.w):
                self.assertEqual(tm.tile_at(*tm.screen(xx, yy)), (xx, yy))


@unittest.skipUnless(MAA and HAVE_CV, "需要 MAA_ROOT、opencv、onnxruntime")
class RealVision(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.v = V.Vision(MAA)

    def frame(self):
        img = np.full((720, 1280, 3), 40, np.uint8)
        x, y, w, h = self.v.roi("BattleCostData")
        cv2.putText(img, "17", (x + 10, y + 36), cv2.FONT_HERSHEY_SIMPLEX, 1.3, (255, 255, 255), 3)
        x, y, w, h = self.v.roi("BattleKills")
        cv2.putText(img, "8/31", (x + 5, y + 30), cv2.FONT_HERSHEY_SIMPLEX, 0.9, (255, 255, 255), 2)
        return img

    def test_ocr_cost_and_kills(self):
        img = self.frame()
        self.assertEqual(self.v.cost(img)[0], 17)
        self.assertEqual(self.v.kills(img)[:2], (8, 31))

    def test_models_run_with_expected_shapes(self):
        img = self.frame()
        self.assertEqual(self.v.operators(img), [])  # 空白畫面沒有幹員血條
        lab, p = self.v.skill_ready(img, (640, 400))
        self.assertIn(lab, "cny")
        d, p = self.v.deploy_direction(img, (640, 400))
        self.assertIn(d, V.DIRECTION_CLASSES)
        self.assertEqual(self.v.phase(img)[0], "unknown")
        self.assertTrue(all(ps[-1] == "CPUExecutionProvider" for ps in self.v.models.used.values()))


@unittest.skipUnless(SRC, "需要 MAA_SRC（MAA 原始碼）")
class HandoffFacts(unittest.TestCase):
    """v0.6 控制權交接研究的原始碼結論；MAA 改版後若失敗，需重新評估方案。"""

    def read(self, rel):
        return (Path(SRC) / rel).read_text(encoding="utf-8", errors="replace")

    def test_api_has_click_screencap_but_no_swipe(self):
        h = self.read("include/AsstCaller.h")
        self.assertIn("AsstAsyncClick(AsstHandle handle, int32_t x, int32_t y, AsstBool block)", h)
        self.assertIn("AsstAsyncScreencap(AsstHandle handle, AsstBool block)", h)
        self.assertIn("AsstStop(AsstHandle handle)", h)
        self.assertIsNone(re.search(r"Asst\w*(Swipe|Drag|Touch)\w*\(", h))

    def test_stop_is_per_instance_and_clears_tasks(self):
        s = self.read("src/MaaCore/Assistant.cpp")
        body = s[s.index("bool Assistant::stop("):][:1200]
        self.assertIn("m_tasks_list.clear()", body)

    def test_roguelike_state_owned_by_task(self):
        s = self.read("src/MaaCore/Task/Interface/RoguelikeTask.cpp")
        self.assertIn("std::make_shared<RoguelikeConfig>()", s)

    def test_click_skill_accepts_stop_template(self):
        t = self.read("resource/tasks/tasks.json") if (Path(SRC) / "resource/tasks/tasks.json").exists() else ""
        if not t:
            import glob
            t = "".join(Path(f).read_text(encoding="utf-8") for f in glob.glob(f"{SRC}/resource/tasks/**/*.json", recursive=True))
        i = t.index('"BattleSkillReadyOnClick-TopView"')
        self.assertIn("BattleSkillStopOnClick-TopView.png", t[i:i + 600])

    def test_deploy_registers_without_verification(self):
        s = self.read("src/MaaCore/Task/BattleHelper.cpp")
        body = s[s.index("bool asst::BattleHelper::deploy_oper(\n    battle::Role role"):]
        body = body[:body.index("\n}\n")]
        self.assertIn("register_deployed_oper(oper_role, oper_name, loc);", body)
        self.assertNotIn("update_deployment", body)
