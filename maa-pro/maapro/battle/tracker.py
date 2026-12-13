"""動作確認與保護：動作送出後**不**更新戰場狀態，直到下一幀辨識到結果才算成功。

- 部署：該幹員出現在已部署清單（同格）→ 成功；逾時 → 失敗並判斷原因（費用不足／格子被佔／卡片不見／拖曳失敗）
- 撤退：幹員從已部署清單消失 → 成功
- 技能：技能啟動中或不再就緒 → 成功
- 未確認的動作佔用幹員、格子與費用（reserved），顧問不會重複下同一指令
- 退避：同一幹員連續失敗，等待時間加倍
- 斷路器：時間窗內失敗達上限，或辨識信心連續過低 → 交回 MaaCore 原生邏輯（Action native），本場不再接手
verify=False 只供對照實驗（樂觀提交：送出即當成功，複現「辨識錯誤導致連續錯誤操作」的問題）。
"""
from __future__ import annotations

from dataclasses import dataclass, field

from maapro.battle.advisor import Action
from maapro.battle.state import BattleState, Unit


@dataclass
class Pending:
    action: Action
    t0: float
    deadline: float
    cost: int = 0


@dataclass
class Tracker:
    timeout: float = 3.0
    skill_timeout: float = 2.0
    max_fail: int = 4
    window: float = 30.0
    low_conf_limit: int = 15
    min_conf: float = 0.6
    backoff: float = 2.0
    verify: bool = True
    pending: list[Pending] = field(default_factory=list)
    events: list[dict] = field(default_factory=list)
    fails: list[float] = field(default_factory=list)
    streak: dict[str, int] = field(default_factory=dict)
    hold_until: dict[str, float] = field(default_factory=dict)
    assumed: list[Unit] = field(default_factory=list)
    gone: set = field(default_factory=set)
    open: bool = False
    low_conf_run: int = 0
    _next_id: int = 0

    def log(self, t: float, event: str, **kw) -> None:
        self.events.append({"t": round(t, 2), "event": event, **kw})

    # ---- 觀測：確認或判定失敗 ------------------------------------------------------------------
    def observe(self, s: BattleState) -> BattleState:
        if s.conf < self.min_conf:
            self.low_conf_run += 1
            self.log(s.t, "low_conf", conf=round(s.conf, 3))
            if self.low_conf_run >= self.low_conf_limit and not self.open:
                self._trip(s.t, "low_conf_streak")
        else:
            self.low_conf_run = 0
        if not self.verify:
            return self._belief(s)
        keep = []
        for p in self.pending:
            a = p.action
            ok, why = self._check(a, s)
            if ok:
                self.log(s.t, "confirmed", kind=a.kind, oper=a.oper, reason=a.reason, latency=round(s.t - p.t0, 2), **why)
                self.streak[a.oper] = 0
            elif s.t >= p.deadline:
                cause = self._cause(a, s)
                self.log(s.t, "failed", kind=a.kind, oper=a.oper, reason=a.reason, cause=cause)
                self._fail(s.t, a.oper)
            else:
                keep.append(p)
        self.pending = keep
        return s

    def _check(self, a: Action, s: BattleState) -> tuple[bool, dict]:
        u = s.unit(a.oper)
        if a.kind == "deploy":
            if u is None:
                return False, {}
            return True, ({} if tuple(u.tile) == tuple(a.tile) else {"misplaced": list(u.tile)})
        if a.kind == "retreat":
            return u is None, {}
        if a.kind == "skill":
            return (u is None or u.skill_active is True or u.skill_ready is False), {}
        return True, {}

    def _cause(self, a: Action, s: BattleState) -> str:
        if a.kind != "deploy":
            return "no_effect"
        c = s.card(a.oper)
        if c is None:
            return "card_missing"
        if s.occupied(a.tile):
            return "tile_occupied"
        need = c.cost if c.cost is not None else a.detail.get("cost")
        if need is not None and s.cost is not None and s.cost < need and c.available:
            return "cost_short"
        if c.cooling:
            return "cooling"
        return "drag_failed"

    def _fail(self, t: float, oper: str) -> None:
        self.fails = [x for x in self.fails if t - x <= self.window] + [t]
        n = self.streak.get(oper, 0) + 1
        self.streak[oper] = n
        self.hold_until[oper] = t + self.backoff * (2 ** (n - 1))
        if len(self.fails) >= self.max_fail and not self.open:
            self._trip(t, "action_failures")

    def _trip(self, t: float, why: str) -> None:
        self.open = True
        self.log(t, "handoff_native", cause=why)

    # ---- 閘門：過濾顧問輸出 -------------------------------------------------------------------
    def reserved(self) -> dict:
        return {"opers": {p.action.oper for p in self.pending} | {k for k, v in self.hold_until.items() if v > self._now},
                "tiles": {tuple(p.action.tile) for p in self.pending if p.action.kind == "deploy" and p.action.tile},
                "cost": sum(p.cost for p in self.pending if p.action.kind == "deploy")}

    _now: float = 0.0

    def gate(self, s: BattleState, actions: list[Action]) -> list[Action]:
        self._now = s.t
        if self.open:
            return [Action("native", reason="breaker_open", priority=0)]
        out = []
        for a in actions:
            if a.kind == "wait":
                self.log(s.t, "wait", reason=a.reason, **{k: v for k, v in a.detail.items() if k in ("need", "have", "enemy")})
                continue
            if a.oper and self.hold_until.get(a.oper, -1) > s.t:
                continue
            if any(p.action.oper == a.oper for p in self.pending):
                continue
            out.append(a)
        return out

    def submit(self, a: Action, t: float) -> Action:
        self._next_id += 1
        a.id = self._next_id
        dl = t + (self.skill_timeout if a.kind == "skill" else self.timeout)
        self.log(t, "issued", kind=a.kind, oper=a.oper, reason=a.reason, tile=list(a.tile) if a.tile else None, id=a.id)
        if self.verify:
            self.pending.append(Pending(a, t, dl, int(a.detail.get("cost") or 0)))
        else:  # 樂觀提交：直接當作已發生
            if a.kind == "deploy":
                self.assumed.append(Unit(a.oper, tuple(a.tile), a.direction, 1.0, False, False, 0, 1.0))
            elif a.kind == "retreat":
                self.gone.add(a.oper)
        return a

    def _belief(self, s: BattleState) -> BattleState:
        """樂觀模式：把「以為已部署」的幹員疊進狀態、把「以為已撤退」的拿掉（不管辨識看到什麼）。"""
        names = {u.name for u in s.units}
        s.units = [u for u in s.units if u.name not in self.gone] + [u for u in self.assumed if u.name not in names]
        self.gone &= names
        return s

    def summary(self) -> dict:
        from collections import Counter
        c = Counter(e["event"] for e in self.events)
        causes = Counter(e.get("cause") for e in self.events if e["event"] == "failed")
        return {"events": dict(c), "fail_causes": dict(causes), "handoff": self.open}
