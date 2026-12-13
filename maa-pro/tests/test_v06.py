"""v0.6：統一戰場狀態、格子投影、辨識前後處理、即時顧問、動作確認、閉環模擬、協定、結構化戰報。"""
import json
import shutil
import tempfile
import time
import unittest
from pathlib import Path

from maapro.battle import protocol, report
from maapro.battle import simloop as SL
from maapro.battle.advisor import Action, Advisor, Rules
from maapro.battle.state import BattleState, Card, Enemy, Unit
from maapro.battle.tiles import TileMap
from maapro.battle.tracker import Tracker
from maapro.gamedata import GameData
from maapro.tactics import learn, sim
from tests import agd_fixture, fixture

try:
    import cv2
    import numpy as np
    from maapro.battle import vision as V
    HAVE_CV = V.available()
except ImportError:  # pragma: no cover
    HAVE_CV = False


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.gd = GameData(agd_fixture.make(self.tmp / "agd"))
        self.lv = self.gd.level(self.gd.stage_levels("Phantom")["测试关"])

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def adv(self, plan=(), rules=None, relics=None, usage=None):
        plan = [{"oper": o, "elite": 2, "tile": t, "direction": d, "condition": c} for o, t, d, c in plan]
        return Advisor(self.gd, self.lv, plan, rules=rules or Rules(), relics=relics, skill_usage=usage)

    @staticmethod
    def st(cost=99, cards=(), units=(), enemies=(), conf=1.0, kills=0, t=10.0):
        return BattleState(t=t, cost=cost, kills=kills, cards=[Card(n, None, True) for n in cards] if cards and
                           isinstance(cards[0], str) else list(cards), units=list(units), enemies=list(enemies),
                           conf=conf, deploy_left=6)


def enemy(x, eid=1, blocked=False, flying=False):
    return Enemy(eid, (float(x), 2.0), (1, 0), blocked=blocked, flying=flying)


class StateTests(unittest.TestCase):
    def test_roundtrip_and_validate(self):
        s = BattleState(t=1.5, cost=12, cards=[Card("山", 10, True)], units=[Unit("能天使", (1, 1), "up", 0.5, True, False)],
                        enemies=[Enemy(3, (2.5, 2.0), (1, 0), 3.5)])
        d = json.loads(json.dumps(s.to_dict()))
        s2 = BattleState.from_dict(d)
        self.assertEqual(s2.units[0].tile, (1, 1))
        self.assertEqual(s2.enemies[0].pos, (2.5, 2.0))
        self.assertEqual(s2.validate(), [])
        s2.units[0].direction = "north"
        s2.conf = 1.5
        self.assertEqual(len(s2.validate()), 2)


class TileTests(unittest.TestCase):
    def setUp(self):
        self.tm = TileMap({"tiles": fixture.MAP, "view": [[0.0, -5.0, -8.0], [0.6, -5.4, -8.7]]})

    def test_projection_roundtrip(self):
        for y in range(self.tm.h):
            for x in range(self.tm.w):
                sx, sy = self.tm.screen(x, y)
                self.assertTrue(0 <= sx < 1280 and 0 <= sy < 720)
                self.assertEqual(self.tm.tile_at(sx, sy), (x, y))
        # 遠處（y 小）在畫面上方、x 大在右邊
        self.assertLess(self.tm.screen(3, 0)[1], self.tm.screen(3, 4)[1])
        self.assertLess(self.tm.screen(0, 2)[0], self.tm.screen(6, 2)[0])

    def test_fractional_position(self):
        p = self.tm.pos_at(*self.tm.screen(2.5, 2))
        self.assertAlmostEqual(p[0], 2.5, delta=0.1)
        self.assertAlmostEqual(p[1], 2.0, delta=0.1)

    def test_buttons_on_screen(self):
        for x, y in (self.tm.retreat_button(), self.tm.skill_button()):
            self.assertTrue(0 < x < 1280 and 0 < y < 720)


@unittest.skipUnless(HAVE_CV, "需要 opencv 與 onnxruntime")
class VisionTests(unittest.TestCase):
    def test_tensor_layout(self):
        img = np.zeros((2, 3, 3), np.uint8)
        img[:, :, 2] = 255  # BGR 的 R
        t = V.to_tensor(img)
        self.assertEqual(t.shape, (1, 3, 2, 3))
        self.assertEqual(float(t[0, 0].max()), 1.0)  # 第 0 通道是 R
        self.assertEqual(float(t[0, 2].max()), 0.0)

    def test_yolo_parse_and_nms(self):
        out = np.zeros((1, 5, 4), np.float32)
        out[0, :, 0] = [100, 100, 40, 10, 0.9]
        out[0, :, 1] = [102, 101, 40, 10, 0.8]  # 與 0 高度重疊 → NMS 去掉
        out[0, :, 2] = [400, 300, 40, 10, 0.5]
        out[0, :, 3] = [500, 300, 40, 10, 0.1]  # 低於 0.3
        boxes = V.parse_yolo(out, 0.5, 0.5)
        self.assertEqual(len(boxes), 2)
        self.assertEqual(boxes[0][:4], (160, 190, 80, 20))

    def test_hp_ratio(self):
        bar = np.zeros((8, 100, 3), np.uint8)
        bar[:, :37] = (230, 160, 40)
        r, c = V.hp_ratio(bar, (0, 0, 100, 8))
        self.assertAlmostEqual(r, 0.37, delta=0.02)
        self.assertGreater(c, 0.9)
        self.assertEqual(V.hp_ratio(bar, (0, 0, 0, 0)), (None, 0.0))

    def test_classic_enemy_bar(self):
        img = np.zeros((720, 1280, 3), np.uint8)
        cv2.rectangle(img, (300, 300), (340, 304), (30, 30, 230), -1)  # 紅色細長
        cv2.rectangle(img, (600, 300), (610, 340), (30, 30, 230), -1)  # 直的：不是血條
        d = V.ClassicEnemyDetector().detect(img)
        self.assertEqual([x.box[:2] for x in d], [(300, 300)])
        self.assertEqual(V.ClassicEnemyDetector(ignore_rois=[(290, 290, 60, 30)]).detect(img), [])

    def test_providers_keep_cpu_fallback(self):
        self.assertEqual(V.providers(True)[-1], "CPUExecutionProvider")
        self.assertEqual(V.providers(False), ["CPUExecutionProvider"])


class AdvisorTests(Base):
    def test_intercept_with_debounce(self):
        a = self.adv()
        s = self.st(cards=["斑点"], enemies=[enemy(2)])
        self.assertFalse([x for x in a.decide(s) if x.kind == "deploy"])  # 第一幀不動（抗誤偵測）
        acts = [x for x in a.decide(s) if x.kind == "deploy"]
        self.assertEqual((acts[0].oper, acts[0].tile, acts[0].direction, acts[0].reason), ("斑点", (4, 2), "left", "intercept"))

    def test_intercept_uses_plan_tile_on_path(self):
        a = self.adv([("山", (5, 2), "left", [0, 999])])
        s = self.st(cards=["山", "斑点"], enemies=[enemy(2)])
        a.decide(s)
        acts = [x for x in a.decide(s) if x.kind == "deploy"]
        self.assertEqual((acts[0].oper, acts[0].tile, acts[0].reason), ("山", (5, 2), "intercept_plan"))

    def test_planned_card_not_stolen_for_far_threat(self):
        a = self.adv([("山", (1, 2), "right", [99, 999])])  # 作業條件未到
        s = self.st(cards=["山"], enemies=[enemy(2)])
        a.decide(s)
        self.assertEqual([(x.kind, x.reason) for x in a.decide(s)], [("wait", "intercept_no_card")])
        s = self.st(cards=["山"], enemies=[enemy(4.5)])  # 距藍門 ≤ 2：允許挪用
        a.decide(s)
        self.assertEqual(a.decide(s)[0].oper, "山")

    def test_intercept_cost_short_and_blocked_or_flying_ignored(self):
        a = self.adv()
        s = self.st(cost=3, cards=["斑点"], enemies=[enemy(2)])
        a.decide(s)
        self.assertIn("intercept_cost_short", [x.reason for x in a.decide(s)])
        for e in (enemy(2, blocked=True), enemy(2, flying=True)):
            s = self.st(cards=["斑点"], enemies=[e])
            a.decide(s)
            self.assertFalse([x for x in a.decide(s) if x.kind == "deploy"])

    def test_rescue_respects_backstop_and_medic(self):
        a = self.adv()
        hurt = Unit("山", (2, 2), "left", 0.2, False, False, 1)
        e = Enemy(1, (2.0, 2.0), (1, 0), blocked=True)
        self.assertFalse([x for x in a.decide(self.st(units=[hurt], enemies=[e])) if x.kind == "retreat"])  # 身後沒人
        back = Unit("斑点", (4, 2), "left", 1.0, False, False, 0)
        acts = [x for x in a.decide(self.st(units=[hurt, back], enemies=[e])) if x.kind == "retreat"]
        self.assertEqual(acts[0].oper, "山")
        hurt.hp_ratio = 0.05  # 快死了：身後沒人也撤
        self.assertTrue([x for x in a.decide(self.st(units=[hurt], enemies=[e])) if x.kind == "retreat"])
        medic = Unit("闪灵", (1, 1), "right", 1.0, False, False, 0)  # 射程 3x3 涵蓋 (2,2)
        self.assertFalse([x for x in a.decide(self.st(units=[hurt, medic], enemies=[e])) if x.kind == "retreat"])

    def test_skill_never_pressed_when_active_or_unknown(self):
        a = self.adv()
        u = Unit("山", (2, 2), "right", 1.0, True, False, 1)
        self.assertEqual([x.kind for x in a.decide(self.st(units=[u]))], ["skill"])
        for active in (True, None):
            u.skill_active = active
            self.assertFalse([x for x in a.decide(self.st(units=[u])) if x.kind == "skill"])
        u.skill_active, u.blocking = False, 0
        self.assertFalse([x for x in a.decide(self.st(units=[u])) if x.kind == "skill"])  # 沒目標
        u.blocking = 1
        a0 = self.adv(usage={"山": 0})
        self.assertFalse([x for x in a0.decide(self.st(units=[u])) if x.kind == "skill"])

    def test_plan_order_cost_and_substitute(self):
        a = self.adv([("能天使", (1, 1), "down", [0, 999]), ("山", (2, 2), "left", [0, 999])])
        self.assertEqual(a.decide(self.st(cost=5, cards=["能天使", "山"]))[0].reason, "deploy_cost_short")
        acts = a.decide(self.st(cost=20, cards=["能天使", "山"]))
        self.assertEqual((acts[0].oper, acts[0].reason), ("能天使", "plan"))
        acts = a.decide(self.st(cost=20, cards=["斑点"], units=[Unit("能天使", (1, 1), "down", 1.0)]))
        self.assertEqual((acts[0].oper, acts[0].tile, acts[0].reason), ("斑点", (2, 2), "plan_sub"))

    def test_uses_recognized_cost_not_table(self):
        a = self.adv([("山", (2, 2), "left", [0, 999])])
        s = self.st(cost=5, cards=[Card("山", 4, True)])  # 收藏品減費後辨識到 4（資料表是 10）
        self.assertEqual(a.decide(s)[0].kind, "deploy")

    def test_low_confidence_does_nothing(self):
        a = self.adv([("山", (2, 2), "left", [0, 999])])
        acts = a.decide(self.st(cards=["山"], conf=0.3))
        self.assertEqual([(x.kind, x.reason) for x in acts], [("wait", "low_conf")])

    def test_relic_synergy_breaks_ties(self):
        relic = [{"name": "盾", "effect": "【重装】干员攻击力+20%"}]
        s = self.st(cards=["斑点", "桃金娘"], enemies=[enemy(2)])
        a = self.adv(rules=Rules(synergy_cost_slack=3))
        a.decide(s)
        self.assertEqual(a.decide(s)[0].oper, "桃金娘")  # 沒收藏品：最便宜
        a = self.adv(rules=Rules(synergy_cost_slack=3), relics=relic)
        a.decide(s)
        self.assertEqual(a.decide(s)[0].oper, "斑点")


class TrackerTests(Base):
    def deploy(self, tr, t=0.0):
        return tr.submit(Action("deploy", "山", (2, 2), "left", "plan", 3, {"cost": 10}), t)

    def test_confirm_only_after_observed(self):
        tr = Tracker()
        self.deploy(tr)
        self.assertEqual(tr.reserved()["opers"], {"山"})
        self.assertEqual(tr.reserved()["cost"], 10)
        tr.observe(self.st(t=0.6, cards=["山"]))
        self.assertEqual(len(tr.pending), 1)  # 還沒看到 → 不提交
        tr.observe(self.st(t=1.2, units=[Unit("山", (2, 2), "left", 1.0)]))
        self.assertEqual(tr.pending, [])
        self.assertEqual(tr.events[-1]["event"], "confirmed")

    def test_failure_causes_backoff_and_breaker(self):
        tr = Tracker(max_fail=3)
        self.deploy(tr)
        tr.observe(self.st(t=3.5, cost=2, cards=[Card("山", 10, True)]))
        self.assertEqual(tr.events[-1]["cause"], "cost_short")
        self.assertTrue(tr.gate(self.st(t=4.0), [Action("deploy", "山", (2, 2))]) == [])  # 退避中
        for i, s in enumerate([self.st(t=10, cards=["山"], units=[Unit("斑点", (2, 2))]), self.st(t=20, cards=["山"])]):
            self.deploy(tr, s.t - 4)
            tr.observe(s)
        self.assertEqual([e["cause"] for e in tr.events if e["event"] == "failed"], ["cost_short", "tile_occupied", "drag_failed"])
        self.assertTrue(tr.open)
        self.assertEqual(tr.gate(self.st(t=21), [Action("deploy", "斑点", (4, 2))])[0].kind, "native")

    def test_low_conf_streak_hands_back(self):
        tr = Tracker(low_conf_limit=3)
        for i in range(3):
            tr.observe(self.st(t=i, conf=0.2))
        self.assertTrue(tr.open)
        self.assertEqual(tr.events[-1]["cause"], "low_conf_streak")

    def test_optimistic_mode_keeps_ghosts(self):
        tr = Tracker(verify=False)
        self.deploy(tr)
        s = tr.observe(self.st(t=1.0, cards=["山"]))  # 實際沒放上去
        self.assertEqual([u.name for u in s.units], ["山"])  # 樂觀模式誤以為已部署


class SimLoopTests(Base):
    def plan(self, *entries):
        return [{"oper": o, "elite": 2, "tile": t, "direction": d, "condition": [0, 999999]} for o, t, d in entries]

    def test_closed_loop_intercepts_like_oracle(self):
        p = self.plan(("能天使", (1, 1), "up"))
        res = [{"oper": "斑点", "elite": 2}]
        native = sim.Battle(self.lv, self.gd, p, seed=0, sp_cap=True).run()
        r, pol = SL.run(self.lv, self.gd, p, res, seed=0, sp_cap=True)
        self.assertLess(r["leaks"], native["leaks"])
        self.assertTrue(any(e["event"] == "confirmed" and e["reason"] == "intercept" for e in pol.tr.events))

    def test_verification_recovers_from_failed_drags(self):
        p = self.plan(("山", (4, 2), "left"))
        ok, okp = SL.run(self.lv, self.gd, p, [], seed=1, fail=0.5, sp_cap=True)
        bad, badp = SL.run(self.lv, self.gd, p, [], seed=1, fail=0.5, verify=False, sp_cap=True)
        self.assertGreaterEqual(ok["deployed"], 1)
        self.assertLessEqual(ok["leaks"], bad["leaks"])

    def test_record_and_replay(self):
        p = self.plan(("能天使", (1, 1), "down"), ("山", (4, 2), "left"))
        rec = []
        _, pol = SL.run(self.lv, self.gd, p, [{"oper": "斑点", "elite": 2}], seed=0, record=rec,
                        noise=SL.Noise(hp_sigma=0.1, pos_sigma=0.2, miss=0.1), sp_cap=True)
        f = self.tmp / "rec.jsonl"
        SL.save_recording(rec, f)
        adv = Advisor(self.gd, self.lv, p, elites={"能天使": 2, "山": 2, "斑点": 2})
        r = SL.replay(f, adv)
        self.assertEqual(r["disagree"], 0)
        self.assertEqual(r["frames"], len(rec))

    def test_report_from_closed_loop(self):
        p = self.plan(("能天使", (1, 1), "up"))
        r, pol = SL.run(self.lv, self.gd, p, [], seed=0, sp_cap=True)
        rep = report.build(pol.states, pol.tr, result="lose", advisor=pol.adv)
        self.assertEqual(len(rep["leaks"]), r["leaks"])
        self.assertTrue(all(x["cause"] in ("intercept_no_card", "no_blocker_on_path") for x in rep["leaks"]))


class ReportTests(Base):
    def test_death_leak_and_hints(self):
        a = self.adv()
        s1 = self.st(t=1, units=[Unit("山", (5, 2), "left", 0.1, False, False, 2)], enemies=[enemy(5.4, 1), enemy(5.6, 2)])
        s1.life = 3
        s2 = self.st(t=2, enemies=[enemy(5.9, 2)])
        s2.life = 3
        s3 = self.st(t=3)
        s3.life = 2
        tr = Tracker()
        rep = report.build([s1, s2, s3], tr, result="lose", stage="测试关", advisor=a)
        self.assertEqual(rep["deaths"][0]["oper"], "山")
        self.assertEqual(rep["deaths"][0]["cause"], "over_block_no_medic")
        self.assertEqual([x["cause"] for x in rep["leaks"]], ["no_blocker_on_path"])
        agg = report.aggregate([rep] * 3)
        h = report.hints(agg)
        self.assertEqual(h["status"], "candidate")
        self.assertEqual(h["patch"]["stage_overrides"]["测试关"]["slots"], {"blocker_extra": 1, "healer": 2})
        self.assertEqual(learn.validate_patch(h["patch"]), [])


class ProtocolTests(Base):
    def server(self, delay=0.0):
        gd, lv = self.gd, self.lv

        def factory(hello):
            adv = Advisor(gd, lv, hello.get("plan", []))

            class Slow(protocol.Engine):
                def step(self, s):
                    time.sleep(delay)
                    return super().step(s)
            return Slow(adv, Tracker(), hello.get("stage", ""))
        srv = protocol.Server(factory)
        srv.start()
        self.addCleanup(srv.shutdown)
        self.addCleanup(srv.server_close)
        return srv

    def test_session_roundtrip(self):
        srv = self.server()
        self.assertEqual(srv.server_address[0], "127.0.0.1")
        c = protocol.Client(srv.port, timeout=2.0)
        self.addCleanup(c.close)
        plan = [{"oper": "山", "elite": 2, "tile": [4, 2], "direction": "left", "condition": [0, 999]}]
        self.assertEqual(c.call({"type": "hello", "v": 1, "stage": "测试关", "plan": plan})["type"], "ready")
        r = c.call({"type": "state", "state": self.st(cards=["山"]).to_dict()})
        self.assertEqual(r["type"], "actions")
        self.assertEqual((r["actions"][0]["kind"], r["actions"][0]["tile"]), ("deploy", [4, 2]))
        self.assertIsNone(c.call({"type": "result", "id": 1, "ok": True}, expect_reply=False))
        r = c.call({"type": "end", "result": "win"})
        self.assertEqual(r["type"], "report")
        self.assertEqual(r["report"]["stage"], "测试关")

    def test_errors_hand_back_to_native(self):
        srv = self.server()
        c = protocol.Client(srv.port, timeout=2.0)
        self.addCleanup(c.close)
        self.assertEqual(c.call({"type": "hello", "v": 99})["type"], "native")
        c2 = protocol.Client(srv.port, timeout=2.0)
        self.addCleanup(c2.close)
        c2.call({"type": "hello", "v": 1})
        self.assertEqual(c2.call({"type": "state", "state": {"t": "x", "cards": [{"bad": 1}]}})["type"], "native")
        self.assertEqual(c2.call({"type": "state", "state": self.st().to_dict()})["type"], "native")  # 本場不再接手

    def test_timeout_returns_none(self):
        srv = self.server(delay=0.5)
        c = protocol.Client(srv.port, timeout=0.1)
        self.addCleanup(c.close)
        c.sock.settimeout(2.0)
        c.call({"type": "hello", "v": 1})
        c.sock.settimeout(0.1)
        self.assertIsNone(c.call({"type": "state", "state": self.st().to_dict()}))


if __name__ == "__main__":
    unittest.main()
