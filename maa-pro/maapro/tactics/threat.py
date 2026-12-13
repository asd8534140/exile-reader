"""用真實關卡資料（路線、波次、敵人數值）取代 v0.4 的「地圖 BFS 全路徑」假設。

DataMapModel 與 MapModel 介面相同，差別在：
- 地面路徑＝實際出怪路線（去重），權重＝經過該格的敵人威脅（生命 × 期望出現次數，含隨機組權重）。
- 空中＝FLY 路線（不再用飛行出口→藍門直線猜）。
- through＝威脅占比 × 路線數（engine 的 choke 公式 through/len(paths) 因此變成「威脅占比」）。
- exposure＝遠程敵人沿路線的攻擊半徑覆蓋（仇恨保護用：遠程/治療位應避開）。
- arrival＝敵人最早到達各格的秒數（費用分配與部署順序用）。
"""
from __future__ import annotations

import math
from dataclasses import dataclass, field

from maapro.gamedata import Level
from maapro.tactics.geo import MapModel, Pt


def route_summary(level: Level) -> list[dict]:
    """每條有出怪的路線：cells、motion、threat（Σ 權重×生命）、ranged（[(半徑, 威脅)]）、first（最早出怪秒）、speed。"""
    by: dict[int, dict] = {}
    for s in level.spawns:
        r = level.routes[s.route] if s.route < len(level.routes) else None
        e = level.enemies.get(s.enemy)
        if not r or not e or len(r.get("cells", [])) < 2:
            continue
        d = by.setdefault(s.route, {"cells": r["cells"], "motion": r["motion"], "threat": 0.0, "ranged": [],
                                    "first": s.time, "speed": e.speed, "waits": r.get("waits", {}), "n": 0.0})
        d["threat"] += s.weight * e.hp
        d["n"] += s.weight
        d["first"] = min(d["first"], s.time)
        d["speed"] = max(d["speed"], e.speed)
        if e.apply_way == "RANGED" and e.range_radius > 0 and e.atk > 0:
            d["ranged"].append((e.range_radius, s.weight * e.atk))
    return list(by.values())


@dataclass
class DataMapModel(MapModel):
    level: Level | None = None
    exposure: dict[Pt, float] = field(default_factory=dict)
    arrival: dict[Pt, float] = field(default_factory=dict)

    def __post_init__(self) -> None:
        self.h, self.wd = len(self.tiles), len(self.tiles[0])
        lv = self.level
        mm = float(lv.options.get("moveMultiplier", 0.5) or 0.5)
        routes = route_summary(lv)
        ground: dict[tuple, dict] = {}
        air_routes = []
        for r in routes:
            if r["motion"] == "FLY":
                air_routes.append(r)
                continue
            k = tuple(r["cells"])
            g = ground.setdefault(k, {"cells": r["cells"], "threat": 0.0, "first": r["first"], "speed": r["speed"],
                                      "waits": r["waits"], "ranged": []})
            g["threat"] += r["threat"]
            g["first"] = min(g["first"], r["first"])
            g["speed"] = max(g["speed"], r["speed"])
            g["ranged"] += r["ranged"]
        self.paths = [g["cells"] for g in ground.values()]
        total = sum(g["threat"] for g in ground.values()) or 1.0
        share: dict[Pt, float] = {}
        self.w = {}
        for g in ground.values():
            p, n = g["cells"], len(g["cells"])
            t0, acc = g["first"], 0.0
            for i, c in enumerate(p):
                self.w[c] = self.w.get(c, 0.0) + g["threat"] / total * (1.0 + self.progress_weight * i / max(n - 1, 1))
                share[c] = share.get(c, 0.0) + g["threat"] / total
                acc += g["waits"].get(i, 0.0)
                tt = t0 + acc + i / max(g["speed"] * mm, 0.05)
                self.arrival[c] = min(self.arrival.get(c, 1e9), tt)
                for rad, thr in g["ranged"]:
                    rr = int(math.ceil(rad + 0.5))
                    for dx in range(-rr, rr + 1):
                        for dy in range(-rr, rr + 1):
                            if math.hypot(dx, dy) <= rad + 0.5:
                                q = (c[0] + dx, c[1] + dy)
                                self.exposure[q] = self.exposure.get(q, 0.0) + thr
        top = max(self.w.values(), default=1.0)
        self.w = {k: v / top for k, v in self.w.items()}
        self.through = {k: v * max(len(self.paths), 1) for k, v in share.items()}
        if self.exposure:
            top = max(self.exposure.values())
            self.exposure = {k: v / top for k, v in self.exposure.items()}
        self.end_dist = {}
        for p in self.paths:
            for i, c in enumerate(p):
                self.end_dist[c] = min(self.end_dist.get(c, 99), len(p) - 1 - i)
        self.air = {}
        for r in air_routes:
            for c in r["cells"]:
                self.air[c] = self.air.get(c, 0.0) + r["threat"]
        if self.air:
            top = max(self.air.values())
            self.air = {k: v / top for k, v in self.air.items()}
