"""v0.5 模擬器閉環：模擬器 → BattleState（可加辨識雜訊）→ 顧問 → 追蹤器 → 模擬器執行（可注入拖曳失敗）。

這是離線驗證「確認後才更新狀態」與「交接回原生」的測試台；結果是模擬器上的相對比較，不是真實勝率。
"""
from __future__ import annotations

import json
import math
import random
from dataclasses import dataclass
from pathlib import Path

from maapro.battle.advisor import Action, Advisor
from maapro.battle.state import BattleState, Card, Enemy, Unit
from maapro.battle.tracker import Tracker
from maapro.tactics import sim


@dataclass
class Noise:
    """辨識雜訊模型（數值為假設，用於壓力測試；實際值須以合法錄影量測後替換）。"""
    hp_sigma: float = 0.0
    pos_sigma: float = 0.0
    miss: float = 0.0  # 敵人漏偵測率
    ghost: float = 0.0  # 每幀出現假敵人的機率
    cost_err: float = 0.0  # 費用讀錯機率（±1~3）
    skill_flip: float = 0.0  # 技能就緒誤判率
    low_conf: float = 0.0  # 整幀信心過低（例如轉場、特效遮擋）的機率
    honest: float = 0.5  # 讀錯時信心值隨之下降的比例


class Observer:
    """把模擬器內部狀態轉成辨識會看到的 BattleState（不暴露路線編號、敵人名稱、剩餘距離）。"""

    def __init__(self, cards: list[dict], noise: Noise | None = None, seed: int = 0, oracle_route: bool = False):
        self.cards = cards
        self.oracle_route = oracle_route  # 診斷用：直接給真實路線編號（辨識做不到）
        self.n = noise or Noise()
        self.rng = random.Random(seed + 7919)
        self.ids: dict[int, int] = {}
        self.frame = 0

    def _id(self, f) -> int:
        return self.ids.setdefault(id(f), len(self.ids) + 1)

    def observe(self, b: sim.Battle) -> BattleState:
        n, R = self.n, self.rng
        self.frame += 1
        conf = 1.0
        if n.low_conf and R.random() < n.low_conf:
            conf = R.uniform(0.2, 0.55)
        alive = {o.st.name: o for o in b.ops if o.alive}
        cards = []
        for c in self.cards:
            st = b.stats(c["oper"], c.get("elite", 2))
            if not st or c["oper"] in alive:
                continue
            cool = b.respawn.get(c["oper"], -1) > b.t
            cards.append(Card(c["oper"], st.cost, not cool, cool, max(0.0, b.respawn.get(c["oper"], 0) - b.t) if cool else None,
                              st.profession, c.get("elite", 2)))
        units = []
        for o in alive.values():
            hp = max(0.0, min(1.0, o.hp / o.st.hp + (R.gauss(0, n.hp_sigma) if n.hp_sigma else 0.0)))
            ready = b.skill_ready(o)
            active = bool(o.skill) and o.active_until >= b.t
            uconf = 1.0
            if n.skill_flip and R.random() < n.skill_flip:
                ready = not ready
                uconf = 0.5 if R.random() < n.honest else 0.9
            units.append(Unit(o.st.name, tuple(o.tile), o.direction, round(hp, 3), ready, active,
                              sum(1 for f in o.blocking if f.alive), uconf))
        enemies = []
        for f in b.foes:
            if not f.alive or (n.miss and R.random() < n.miss):
                continue
            i = min(int(f.s), len(f.cells) - 2)
            a, c = f.cells[i], f.cells[i + 1]
            frac = f.s - i
            x, y = a[0] + (c[0] - a[0]) * frac, a[1] + (c[1] - a[1]) * frac
            if n.pos_sigma:
                x, y = x + R.gauss(0, n.pos_sigma), y + R.gauss(0, n.pos_sigma)
            hd = (c[0] - a[0], c[1] - a[1])
            route = None
            if self.oracle_route:
                valid = [r for r in b.lv.routes if len(r.get("cells", [])) >= 2]
                route = next((i for i, r in enumerate(valid) if r["cells"] is f.cells), None)
            enemies.append(Enemy(self._id(f), (round(x, 2), round(y, 2)), hd, None, 1.0, f.blocked_by is not None,
                                 f.st.motion == "FLY", round(f.hp / max(f.st.hp, 1), 3), route=route))
        if n.ghost and R.random() < n.ghost and b.lv.routes:
            r = R.choice([r for r in b.lv.routes if len(r.get("cells", [])) >= 2])
            c = r["cells"][max(0, len(r["cells"]) - 1 - R.randint(1, 3))]
            enemies.append(Enemy(10_000 + self.frame, (float(c[0]), float(c[1])), (0, 0), None, 1.0, False, False,
                                 conf=0.5 if R.random() < n.honest else 0.9))
        cost, cconf = int(b.dp), 1.0
        if n.cost_err and R.random() < n.cost_err:
            cost = max(0, cost + R.choice([-3, -2, -1, 1, 2, 3]))
            cconf = 0.4 if R.random() < n.honest else 0.9
        return BattleState(t=round(b.t, 2), stage=b.lv.level_id, phase="running", cost=cost, cost_conf=cconf,
                           kills=b.kills, total=b.total, life=-b.life_lost, deploy_left=b.limit - len(alive),
                           cards=cards, units=units, enemies=enemies, conf=conf, source="sim", frame=self.frame)


class AdvisorPolicy(sim.Policy):
    """把顧問接進模擬器。period＝感知週期（截圖＋推論＋決策），fail＝每次拖曳／點擊失敗的機率。"""
    name = "advisor"

    def __init__(self, advisor: Advisor, observer: Observer, tracker: Tracker | None = None, *, period: float = 0.6,
                 fail: float = 0.0, seed: int = 0, record: list | None = None):
        self.adv, self.obs = advisor, observer
        self.tr = tracker or Tracker()
        self.period, self.fail = period, fail
        self.rng = random.Random(seed + 104729)
        self.next_t = 0.0
        self.record = record
        self.states: list[BattleState] = []
        self.native = sim.Policy()

    def tick(self, b: sim.Battle) -> None:
        for o in b.ops:  # AUTO 技能由遊戲自動觸發
            if b.skill_ready(o) and o.skill["type"] == "AUTO":
                b.fire(o)
        if self.tr.open:
            self.native.tick(b)
            return
        if b.t + 1e-9 < self.next_t:
            return
        self.next_t = b.t + self.period
        s = self.obs.observe(b)
        s = self.tr.observe(s)
        self.states.append(s)
        reserved = self.tr.reserved()
        raw = self.adv.decide(s, reserved)
        acts = self.tr.gate(s, raw)
        if self.record is not None:
            self.record.append({"state": s.to_dict(), "reserved": {"opers": sorted(reserved["opers"]),
                                "tiles": [list(t) for t in reserved["tiles"]], "cost": reserved["cost"]},
                                "decided": [a.to_dict() for a in raw], "actions": [a.to_dict() for a in acts]})
        hand_free = b.t >= b.busy_until
        for a in acts:
            if a.kind == "native":
                self.native.tick(b)
                return
            if a.kind in ("deploy", "retreat"):
                if not hand_free:
                    continue
                hand_free = False
            self.tr.submit(a, b.t)
            self.execute(b, a)

    def execute(self, b: sim.Battle, a: Action) -> bool:
        if self.fail and self.rng.random() < self.fail:
            if a.kind == "deploy":
                b.busy_until = b.t + sim.DEPLOY_DELAY  # 失敗的拖曳一樣花時間
            return False
        if a.kind == "deploy":
            st = b.can_deploy(a.oper, self.adv.elites.get(a.oper, 2), tuple(a.tile))
            if not st:
                b.busy_until = b.t + sim.DEPLOY_DELAY
                return False
            b.deploy(st, tuple(a.tile), a.direction)
            return True
        op = next((o for o in b.ops if o.alive and o.st.name == a.oper), None)
        if op is None:
            return False
        if a.kind == "retreat":
            b.retreat(op)
            return True
        if a.kind == "skill" and b.skill_ready(op):
            b.fire(op)
            return True
        return False


def run(level, gd, plan: list[dict], reserves: list[dict], *, seed: int = 0, noise: Noise | None = None,
        fail: float = 0.0, verify: bool = True, period: float = 0.6, rules=None, relics=None,
        record: list | None = None, oracle_route: bool = False, **kw) -> tuple[dict, AdvisorPolicy]:
    cards = plan + [r for r in reserves if r["oper"] not in {p["oper"] for p in plan}]
    adv = Advisor(gd, level, plan, elites={c["oper"]: c.get("elite", 2) for c in cards}, rules=rules, relics=relics)
    pol = AdvisorPolicy(adv, Observer(cards, noise, seed, oracle_route), Tracker(verify=verify), period=period, fail=fail, seed=seed,
                        record=record)
    b = sim.Battle(level, gd, plan, seed=seed, policy=pol, **kw)
    r = b.run()
    end = pol.obs.observe(b)  # 戰鬥結束幀（戰報需要最後的生命值）
    end.phase = "end"
    pol.states.append(end)
    r["handoff"] = int(pol.tr.open)
    return r, pol


def save_recording(rec: list, path: str | Path) -> None:
    with open(path, "w", encoding="utf-8") as fh:
        for x in rec:
            fh.write(json.dumps(x, ensure_ascii=False) + "\n")


def replay(path: str | Path, advisor: Advisor) -> dict:
    """回放錄製的狀態序列，比對顧問目前輸出與錄製時的動作（回歸測試；也可回放真實錄影轉出的狀態）。"""
    same = diff = 0
    diffs = []
    for i, line in enumerate(Path(path).read_text(encoding="utf-8").splitlines()):
        x = json.loads(line)
        s = BattleState.from_dict(x["state"])
        rs = x.get("reserved") or {}
        rs = {"opers": set(rs.get("opers", [])), "tiles": {tuple(t) for t in rs.get("tiles", [])}, "cost": rs.get("cost", 0)}
        got = [(a.kind, a.oper, list(a.tile) if a.tile else None) for a in advisor.decide(s, rs) if a.kind != "wait"]
        want = [(a["kind"], a["oper"], a["tile"]) for a in x.get("decided", x["actions"]) if a["kind"] != "wait"]
        if got[:1] == want[:1]:
            same += 1
        else:
            diff += 1
            if len(diffs) < 20:
                diffs.append({"frame": i, "want": want[:1], "got": got[:1]})
    return {"frames": same + diff, "agree": same, "disagree": diff, "examples": diffs}
