"""v0.6.1：Shadow Mode（唯寫事件流、分歧記錄、磁碟上限、故障隔離）、ActionGate、波次預測、滿血敵人動態基線、離線素材。"""
import json
import os
import shutil
import socket
import tempfile
import time
import unittest
from pathlib import Path

from maapro.battle import fakecore
from maapro.battle import shadow as SH
from maapro.battle.advisor import Advisor
from maapro.battle.predict import WavePredictor
from maapro.gamedata import GameData
from tests import agd_fixture

try:
    import cv2
    import numpy as np
    from maapro.battle import vision as V
    from maapro.battle.tiles import TileMap
    from tests import fixture
    HAVE_CV = V.available()
except ImportError:  # pragma: no cover
    HAVE_CV = False

PLAN = [{"oper": "山", "elite": 2, "tile": [4, 2], "direction": "left", "condition": [0, 999]},
        {"oper": "能天使", "elite": 2, "tile": [3, 1], "direction": "right", "condition": [0, 999]}]


def begin(bid="b1", **kw):
    d = {"type": "battle_begin", "battle_id": bid, "base": SH.SUPPORTED_BASE, "patch": SH.SUPPORTED_PATCH,
         "game_mode": "roguelike", "theme": "Phantom", "stage": "测试关", "level_id": "obt/roguelike/ro1/level_t1",
         "elites": []}
    d.update(kw)
    return d


def frame(n, t_ms, cards=(), field=(), cost=99, bid="b1", image=None):
    return {"type": "frame", "battle_id": bid, "frame": n, "t_ms": t_ms, "cost": cost, "kills": 0, "total_kills": 5,
            "cards": [{"name": c, "role": "", "cost": 10, "available": False, "cooling": False} for c in cards],
            "battlefield": [{"name": n_, "x": x, "y": y} for n_, x, y in field], "image": image}


def native(name, x, y, t_ms, kind="deploy", aid=1, bid="b1", issued=True):
    return {"type": "native_action", "battle_id": bid, "action_id": aid, "frame": 0, "t_ms": t_ms, "kind": kind,
            "name": name, "x": x, "y": y, "direction": "left", "issued": issued}


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.gd = GameData(agd_fixture.make(self.tmp / "agd"))
        self.lv = self.gd.level(self.gd.stage_levels("Phantom")["测试关"])
        self.log = SH.CappedLog(self.tmp / "log", max_bytes=1 << 20, max_frames=5)

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def battle(self, plan=PLAN, **kw):
        return SH.ShadowBattle(begin(**kw), Advisor(self.gd, self.lv, plan), self.log)

    def lines(self, name):
        p = self.log.root / name
        return [json.loads(x) for x in p.read_text(encoding="utf-8").splitlines()] if p.exists() else []


class ToStateTests(Base):
    def test_available_means_not_cooling(self):
        ev = frame(1, 500, cards=["山"], cost=0)  # MaaCore available=false（買不起），但卡在手上
        ev["cards"].append({"name": "能天使", "cost": 12, "available": False, "cooling": True})
        s = SH.to_state(ev, begin())
        self.assertTrue(s.card("山").available)
        self.assertFalse(s.card("能天使").available)
        self.assertEqual((s.mode, s.theme, s.source), ("roguelike", "Phantom", "maacore"))
        self.assertIsNone(s.deploy_left)
        self.assertEqual(SH.to_state(frame(1, 0, field=[("山", 1, 1)]), begin(), limit=6).deploy_left, 5)


class ShadowBattleTests(Base):
    def test_agree_and_confirm(self):
        b = self.battle()
        sg = b.on_frame(frame(1, 1000, cards=["山", "能天使"]))
        self.assertTrue(any(s.action.oper == "山" and tuple(s.action.tile) == (4, 2) for s in sg))
        self.assertEqual(b.on_native(native("山", 4, 2, 1100)), "agree")
        b.on_frame(frame(2, 1300, cards=["能天使"], field=[("山", 4, 2)]))
        self.assertEqual(b.native[0].status, "confirmed")
        summ = b.on_end({"reason": "end"})
        self.assertEqual(summ["stats"]["agree"], 1)
        self.assertEqual(summ["stats"]["native_confirmed_deploy"], 1)
        self.assertEqual(summ["warnings"], [])
        self.assertIsNotNone(summ["decide_ms"]["max"])

    def test_divergence_logged_with_context(self):
        b = self.battle()
        for i in range(1, 4):
            b.on_frame(frame(i, i * 200, cards=["山", "能天使", "斑点"]))
        self.assertEqual(b.on_native(native("斑点", 4, 2, 700)), "diff_oper")
        for i in range(4, 8):
            b.on_frame(frame(i, i * 200, cards=["山", "能天使"], field=[("斑点", 4, 2)]))
        ev = [e for e in self.lines("divergence.jsonl") if e["kind"] == "diff_oper"]
        self.assertEqual(len(ev), 1)
        self.assertEqual(ev[0]["native"]["name"], "斑点")
        self.assertEqual(ev[0]["suggestion"]["oper"], "山")
        self.assertIn("suggestion_id", ev[0]["suggestion"])
        self.assertEqual([f["frame"] for f in ev[0]["before"]], [1, 2, 3])
        self.assertEqual([f["frame"] for f in ev[0]["after"]], [4, 5, 6])

    def test_native_only_failed_and_out_of_order(self):
        b = SH.ShadowBattle(begin(), None, self.log)  # 沒有顧問（例如找不到作業）：照樣記錄原生動作
        b.on_frame(frame(5, 1000, cards=["山"]))
        self.assertEqual(b.on_frame(frame(4, 900)), [])
        self.assertEqual(b.stats["frame_out_of_order"], 1)
        self.assertEqual(b.on_native(native("山", 4, 2, 1000)), "native_only")
        self.assertEqual(b.on_native(native("山", 4, 2, 1000, issued=False)), "not_issued")
        self.assertEqual(b.on_native(native("山", 0, 0, 1000, kind="skill")), "skill_unobservable")
        b.on_frame(frame(6, 2000, cards=["山"], field=[("山", 4, 2)]))  # 已部署清單有、卡片沒消失 → 不算確認
        self.assertEqual(b.native[0].status, "issued")
        b.on_frame(frame(7, 4500, cards=["山"]))
        self.assertEqual(b.native[0].status, "failed")
        self.assertEqual(b.native[1].status, "issued_only")

    def test_advisor_only_needs_two_frames(self):
        b = self.battle(plan=PLAN[:1])
        b.on_frame(frame(1, 0, cards=["山"]))
        b.on_frame(frame(2, 5000, cards=[]))  # 只出現一幀 → transient
        self.assertEqual(b.stats["advisor_transient"], 1)
        b.on_frame(frame(3, 6000, cards=["山"]))
        b.on_frame(frame(4, 6200, cards=["山"]))
        b.on_end({"reason": "end"})
        self.assertEqual(b.stats["advisor_only"], 1)

    def test_version_warning(self):
        b = SH.ShadowBattle(begin(base="v6.24.0"), None, self.log)
        self.assertTrue(b.on_end({})["warnings"])


class CappedLogTests(Base):
    def test_bytes_and_frames_capped(self):
        log = SH.CappedLog(self.tmp / "cap", max_bytes=20_000, max_frames=3)
        for i in range(2000):
            log.write("x.jsonl", {"i": i, "pad": "z" * 40})
        self.assertLessEqual(log.usage(), 20_000 + 200)
        self.assertTrue((log.root / "x.jsonl.1").exists())
        src = self.tmp / "img.jpg"
        src.write_bytes(b"\xff\xd8jpeg")
        for i in range(6):
            self.assertIsNotNone(log.keep_frame(str(src), f"f{i}"))
            time.sleep(0.01)
        self.assertEqual(sorted(f.name for f in (log.root / "frames").iterdir()), ["f3.jpg", "f4.jpg", "f5.jpg"])
        self.assertIsNone(log.keep_frame(str(self.tmp / "missing.jpg"), "m"))


class HubTests(Base):
    def factory(self, begin_ev):
        return Advisor(self.gd, self.lv, PLAN), None

    def test_stale_frames_in_batch_skip_decide_and_errors_isolated(self):
        hub = SH.ShadowHub(self.log, self.factory)
        hub.handle_batch([begin(), frame(1, 0, cards=["山"]), frame(2, 200, cards=["山"]), {"type": "bogus", "battle_id": "b1"},
                          {"type": "frame", "battle_id": "b1", "frame": "not-a-number"}, frame(1, 0, bid="nope")])
        b = hub.battles["b1"]
        self.assertEqual(b.stats["stale_frames_skipped"], 1)
        self.assertEqual(b.stats["decided_frames"], 1)
        self.assertEqual(hub.errors["unknown_type"], 1)
        self.assertEqual(hub.errors["ValueError"], 1)
        self.assertEqual(hub.errors["unknown_battle"], 1)

    def test_factory_crash_still_records(self):
        def boom(_):
            raise RuntimeError("advisor down")
        hub = SH.ShadowHub(self.log, boom)
        hub.handle_batch([begin(), frame(1, 0, cards=["山"]), native("山", 4, 2, 100), {"type": "battle_end", "battle_id": "b1"}])
        self.assertEqual(hub.errors["advisor_factory"], 1)
        self.assertFalse(hub.summaries[0]["advisor"])
        self.assertEqual(hub.summaries[0]["stats"]["native_only"], 1)

    def test_fakecore_replay_agrees(self):
        evs = fakecore.events(self.lv, self.gd, PLAN, theme="Phantom", stage="测试关", extra_cards=["斑点"])
        self.assertEqual(evs[0]["type"], "battle_begin")
        self.assertEqual(evs[-1]["type"], "battle_end")
        hub = SH.ShadowHub(self.log, self.factory)
        for ev in evs:
            hub.handle_batch([ev])
        st = hub.summaries[0]["stats"]
        deploys = st.get("native_deploy", 0)
        self.assertGreater(deploys, 0)
        self.assertEqual(st.get("agree", 0), deploys)
        self.assertEqual(st.get("native_confirmed_deploy", 0), deploys)
        self.assertEqual(dict(hub.errors), {})

    def test_server_end_to_end_readonly(self):
        hub = SH.ShadowHub(self.log, self.factory)
        srv = SH.ShadowServer(hub)
        srv.start()
        self.addCleanup(srv.server_close)
        self.addCleanup(srv.shutdown)
        self.assertEqual(srv.server_address[0], "127.0.0.1")
        evs = fakecore.events(self.lv, self.gd, PLAN, theme="Phantom", stage="测试关")
        with socket.create_connection(("127.0.0.1", srv.port), timeout=2) as s:
            s.sendall(b"garbage\n" + "".join(json.dumps(e, ensure_ascii=False) + "\n" for e in evs).encode())
            s.shutdown(socket.SHUT_WR)
            s.settimeout(3)
            self.assertEqual(s.recv(1), b"")  # 伺服器從不回傳任何東西
        for _ in range(100):
            if hub.summaries:
                break
            time.sleep(0.05)
        self.assertEqual(len(hub.summaries), 1)
        self.assertEqual(hub.errors["parse"], 1)


class GateTests(unittest.TestCase):
    def test_gate(self):
        g = SH.ActionGate(max_lag=1)
        g.new_battle("A")
        g.frame(10)
        self.assertEqual(g.accept("B", 10, "x"), (False, "other_battle"))
        self.assertEqual(g.accept("A", 8, "x"), (False, "stale"))
        self.assertEqual(g.accept("A", 9, "x"), (True, "ok"))
        self.assertEqual(g.accept("A", 10, "x"), (False, "duplicate"))
        g.new_battle("C")
        self.assertEqual(g.accept("C", 0, "x"), (True, "ok"))


class PredictTests(Base):
    def test_upcoming_order_and_routes(self):
        wp = WavePredictor(self.lv)
        up = wp.upcoming(0, horizon=10)
        self.assertTrue(up)
        self.assertEqual(up[0].enemy, "enemy_t")
        self.assertNotIn(2, {u.route for u in up})  # 無效路線不列入
        self.assertEqual(up[-1].wave, max(u.wave for u in up))
        later = wp.upcoming(3, horizon=10)
        self.assertLess(len(later), len(up))
        self.assertGreater(wp.progress(3), wp.progress(0))
        self.assertAlmostEqual(sum(wp.route_load(0, horizon=100).values()), wp.total, places=3)
        self.assertEqual(wp.upcoming(999), [])
        self.assertIsNotNone(up[0].travel_s)


@unittest.skipUnless(HAVE_CV, "需要 opencv")
class MotionAndFramesTests(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.tm = TileMap({"tiles": fixture.MAP, "view": [[0.0, -5.0, -8.0], [0.6, -5.4, -8.7]]})

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def img(self, x):
        im = np.full((720, 1280, 3), 60, np.uint8)
        if x is not None:
            cx, cy = self.tm.screen(x, 2)
            cv2.circle(im, (int(cx), int(cy)), 22, (20, 20, 230), -1)
        return im

    def test_moving_blob_on_route_detected(self):
        det = V.MotionEnemyDetector(self.tm, [[(x, 2) for x in range(7)]], warmup=3)
        for _ in range(5):
            self.assertEqual(det.detect(self.img(None)), [])
        found = det.detect(self.img(3.0))
        self.assertEqual(len(found), 1)
        cx = found[0].box[0] + found[0].box[2] / 2
        self.assertLess(abs(cx - self.tm.screen(3, 2)[0]), 30)
        # 路線外的移動不算
        off = V.MotionEnemyDetector(self.tm, [[(x, 0) for x in range(7)]], warmup=3)
        for _ in range(5):
            off.detect(self.img(None))
        self.assertEqual(off.detect(self.img(3.0)), [])

    def test_iter_frames_dir(self):
        from maapro.battle import framesrc
        for i in range(3):
            cv2.imwrite(str(self.tmp / f"{i:03}.png"), self.img(i))
        (self.tmp / "notes.txt").write_text("x")
        got = list(framesrc.iter_frames(self.tmp, fps=2.0))
        self.assertEqual([g[0] for g in got], [0, 1, 2])
        self.assertEqual(got[1][1], 0.5)


class CliTests(Base):
    def test_shadow_replay(self):
        import contextlib
        import io
        from maapro.battle import cli
        evs = fakecore.events(self.lv, self.gd, PLAN, theme="Phantom", stage="测试关")
        f = self.tmp / "ev.jsonl"
        f.write_text("".join(json.dumps(e, ensure_ascii=False) + "\n" for e in evs), encoding="utf-8")
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            rc = cli.main(["shadow-replay", str(f), "--log-dir", str(self.tmp / "rl"), "--gamedata", "", "--maa", ""])
        self.assertEqual(rc, 0)
        out = json.loads(buf.getvalue())
        self.assertEqual(len(out["battles"]), 1)
        self.assertFalse(out["battles"][0]["advisor"])


@unittest.skipUnless(os.environ.get("MAA_SRC"), "需要 MAA_SRC（v6.23.3 原始碼）")
class RealPatchTests(unittest.TestCase):
    def test_patch_applies_cleanly_to_v6233(self):
        from maacore import apply_patch as AP
        src = Path(os.environ["MAA_SRC"])
        if AP.preflight(src):
            self.skipTest("MAA_SRC 不是 v6.23.3 的 git 原始碼")
        self.assertFalse(AP.applied(src))
        self.assertEqual(AP.main([str(src), "--check"]), 0)  # 只檢查，不修改
        text = AP.PATCH.read_text(encoding="utf-8")
        files = {}
        for chunk in text.split("diff --git ")[1:]:
            files[chunk.split()[0].removeprefix("a/")] = chunk
        existing = [f for f, c in files.items() if "new file mode" not in c]
        self.assertEqual(len(existing), 6)
        for f in existing:
            added = [ln[1:] for ln in files[f].splitlines() if ln.startswith("+") and not ln.startswith("+++")]
            if f.endswith("CMakeLists.txt"):
                continue  # 編譯選項本身（預設 OFF）
            # 既有原始碼的每一行新增都必須在 #ifdef ASST_WITH_MAAPRO_ADVISOR … #endif 之內
            depth = 0
            for ln in added:
                if ln.strip().startswith("#ifdef ASST_WITH_MAAPRO_ADVISOR"):
                    depth += 1
                elif ln.strip().startswith("#endif") and depth:
                    depth -= 1
                elif ln.strip():
                    self.assertGreater(depth, 0, f"{f}: {ln}")
        self.assertIn('kPatch = "' + SH.SUPPORTED_PATCH + '"', text)
        self.assertIn('kBase = "' + SH.SUPPORTED_BASE + '"', text)


if __name__ == "__main__":
    unittest.main()
