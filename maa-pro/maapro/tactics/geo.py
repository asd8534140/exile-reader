"""地圖模型：路徑、危險度權重、射程覆蓋、朝向。只用 Arknights-Tile-Pos（MaaCore 自己也用這份）。"""
from __future__ import annotations

from dataclasses import dataclass, field
from functools import cached_property

from maapro.draft import DIR_OF, all_paths
from maapro.tactics.kb import DIRECTIONS, rotate
from maapro.validate import MELEE_OK, RANGED_OK

Pt = tuple[int, int]


def _line(a: Pt, b: Pt) -> list[Pt]:
    """Bresenham：飛行敵人近似直線飛向藍門。"""
    (x0, y0), (x1, y1) = a, b
    dx, dy = abs(x1 - x0), -abs(y1 - y0)
    sx, sy = (1 if x0 < x1 else -1), (1 if y0 < y1 else -1)
    err, out = dx + dy, []
    while True:
        out.append((x0, y0))
        if (x0, y0) == (x1, y1):
            return out
        e2 = 2 * err
        if e2 >= dy:
            err += dy
            x0 += sx
        if e2 <= dx:
            err += dx
            y0 += sy


@dataclass
class MapModel:
    tiles: list[list[dict]]
    progress_weight: float = 1.0  # 越接近藍門越危險
    w: dict[Pt, float] = field(default_factory=dict)

    def __post_init__(self) -> None:
        self.h, self.wd = len(self.tiles), len(self.tiles[0])
        self.paths = [p for p in all_paths(self.tiles) if len(p) >= 2]
        through: dict[Pt, int] = {}
        for p in self.paths:
            n = len(p)
            for i, c in enumerate(p):
                self.w[c] = self.w.get(c, 0.0) + 1.0 + self.progress_weight * i / max(n - 1, 1)
                through[c] = through.get(c, 0) + 1
        self.through = through
        top = max(self.w.values(), default=1.0)
        self.w = {k: v / top for k, v in self.w.items()}
        self.end_dist: dict[Pt, int] = {}
        for p in self.paths:
            for i, c in enumerate(p):
                d = len(p) - 1 - i
                self.end_dist[c] = min(self.end_dist.get(c, 99), d)
        ends = [(x, y) for y in range(self.h) for x in range(self.wd) if self.key((x, y)) == "tile_end"
                or self.tiles[y][x].get("isEnd")]
        flys = [(x, y) for y in range(self.h) for x in range(self.wd) if self.key((x, y)) == "tile_flystart"]
        self.air: dict[Pt, float] = {}
        for s in flys:
            for e in ends:
                for c in _line(s, e):
                    self.air[c] = self.air.get(c, 0) + 1
        if self.air:
            top = max(self.air.values())
            self.air = {k: v / top for k, v in self.air.items()}

    # ---- 地塊 -----------------------------------------------------------------------------
    def inside(self, p: Pt) -> bool:
        return 0 <= p[0] < self.wd and 0 <= p[1] < self.h

    def key(self, p: Pt) -> str:
        return self.tiles[p[1]][p[0]].get("tileKey", "")

    def bt(self, p: Pt) -> int:
        return self.tiles[p[1]][p[0]].get("buildableType", 0)

    @cached_property
    def melee_tiles(self) -> list[Pt]:
        return [(x, y) for y in range(self.h) for x in range(self.wd) if self.bt((x, y)) in MELEE_OK]

    @cached_property
    def ranged_tiles(self) -> list[Pt]:
        return [(x, y) for y in range(self.h) for x in range(self.wd) if self.bt((x, y)) in RANGED_OK]

    def fits(self, p: Pt, position: str) -> bool:
        b = self.bt(p)
        return b in (MELEE_OK if position == "MELEE" else RANGED_OK if position == "RANGED" else MELEE_OK | RANGED_OK)

    def path_dist(self, p: Pt) -> int:
        if p in self.w:
            return 0
        return min((abs(p[0] - c[0]) + abs(p[1] - c[1]) for c in self.w), default=99)

    def upstream(self, p: Pt) -> Pt | None:
        """路徑上 p 的上游鄰格（敵人從哪裡來）。"""
        for path in self.paths:
            if p in path:
                i = path.index(p)
                if i > 0:
                    return path[i - 1]
        return None

    # ---- 覆蓋 -----------------------------------------------------------------------------
    def coverage(self, p: Pt, rng: list[Pt], direction: str, *, air: bool = False,
                 seen: dict[Pt, float] | None = None) -> float:
        """射程內危險度總和；seen 記錄已被其他單位覆蓋的格子（重複覆蓋遞減）。"""
        s = 0.0
        for dx, dy in rotate(rng, direction):
            c = (p[0] + dx, p[1] + dy)
            v = self.w.get(c, 0.0) + (self.air.get(c, 0.0) * 0.5 if air else 0.0)
            if v and seen is not None:
                v /= 1.0 + seen.get(c, 0.0)
            s += v
        return s

    def best_direction(self, p: Pt, rng: list[Pt], *, air: bool = False,
                       seen: dict[Pt, float] | None = None, prefer: str | None = None) -> tuple[str, float]:
        best = max(DIRECTIONS, key=lambda d: (self.coverage(p, rng, d, air=air, seen=seen), d == prefer))
        return best, self.coverage(p, rng, best, air=air, seen=seen)

    def face_upstream(self, p: Pt) -> str | None:
        u = self.upstream(p)
        if u is None:
            return None
        return DIR_OF.get((u[0] - p[0], u[1] - p[1]))

    def feature(self, p: Pt) -> str:
        """先驗用的離散特徵：在路徑上與否、距藍門（路徑距離分桶）、離路徑距離。"""
        if p in self.end_dist:
            return f"path:e{min(self.end_dist[p], 8) // 2}:t{min(self.through.get(p, 0), 3)}"
        return f"off:d{min(self.path_dist(p), 4)}"
