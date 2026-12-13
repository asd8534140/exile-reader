"""敵人路線與波次預測（只用關卡資料，不需辨識）。

MaaCore 只知道擊殺數；出怪順序在關卡檔裡是固定的（隨機組以期望權重處理）。
已出怪數 ≈ 擊殺＋漏怪＋場上存活，於是可以推得「接下來會從哪條路線來什麼敵人、多久走到藍門」。
用途：顧問預先保留攔截費用、辨識器把注意力放在即將有敵人的路線（滿血敵人沒有血條時的先驗）。
"""
from __future__ import annotations

from collections import defaultdict
from dataclasses import dataclass


@dataclass
class Upcoming:
    index: int
    wave: int
    route: int
    enemy: str
    weight: float
    flying: bool
    travel_s: float | None  # 從出口走到藍門的時間（不含停留、阻擋）
    gate: tuple[int, int] | None


class WavePredictor:
    def __init__(self, level):
        self.lv = level
        self.move_mul = float(level.options.get("moveMultiplier", 0.5)) or 0.5
        valid = {i for i, r in enumerate(level.routes) if len(r.get("cells", [])) >= 2}
        self.order = sorted((s for s in level.spawns if s.route in valid), key=lambda s: (s.wave, s.offset, s.time))
        self.total = sum(min(1.0, s.weight) for s in self.order)

    def _travel(self, s) -> float | None:
        r = self.lv.routes[s.route]
        st = self.lv.enemies.get(s.enemy)
        if not st or st.speed <= 0:
            return None
        waits = sum(r.get("waits", {}).values())
        return round((len(r["cells"]) - 1) / (st.speed * self.move_mul) + waits, 1)

    def spawned_estimate(self, kills: int, leaks: int = 0, alive: int = 0) -> float:
        return float(kills + leaks + alive)

    def upcoming(self, kills: int, leaks: int = 0, alive: int = 0, horizon: int = 5) -> list[Upcoming]:
        done = self.spawned_estimate(kills, leaks, alive)
        acc, out = 0.0, []
        for i, s in enumerate(self.order):
            w = min(1.0, s.weight)
            acc += w
            if acc <= done + 1e-9:
                continue
            st = self.lv.enemies.get(s.enemy)
            cells = self.lv.routes[s.route]["cells"]
            out.append(Upcoming(i, s.wave, s.route, s.enemy, round(w, 3), bool(st and st.motion == "FLY"),
                                self._travel(s), tuple(cells[-1]) if cells else None))
            if len(out) >= horizon:
                break
        return out

    def route_load(self, kills: int, leaks: int = 0, alive: int = 0, horizon: int = 8) -> dict[int, float]:
        """接下來 horizon 隻敵人在各路線的期望數量。"""
        load: dict[int, float] = defaultdict(float)
        for u in self.upcoming(kills, leaks, alive, horizon):
            load[u.route] += u.weight
        return dict(load)

    def progress(self, kills: int, leaks: int = 0) -> float:
        return round(min(1.0, (kills + leaks) / self.total), 3) if self.total else 1.0
