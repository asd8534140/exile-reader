"""格子 ↔ 螢幕座標（1280×720 基準）。

數學移植自 MAA 內建的 Arknights-Tile-Pos `TileCalc2.hpp`（MAA 3rdparty/include，隨 MAA 以 AGPL-3.0 散布）；
關卡 view 與 tiles 讀使用者本機 `<MAA>/resource/Arknights-Tile-Pos/*.json`，本 repo 不複製任何關卡資料。
這讓顧問不需要任何固定座標：部署拖曳終點、撤退／技能按鈕都由關卡相機參數算出。
"""
from __future__ import annotations

import json
import math
from pathlib import Path

W, H = 1280, 720
DEG = math.pi / 180
REL = (1.3143386840820312, 1.314337134361267, -0.3967874050140381)


class TileMap:
    def __init__(self, level: dict):
        self.level = level
        self.tiles = level["tiles"]
        self.h, self.w = len(self.tiles), len(self.tiles[0]) if self.tiles else 0
        self.view = level["view"]

    @classmethod
    def load(cls, maa_root: str | Path, level_id: str) -> "TileMap | None":
        d = Path(maa_root) / "resource" / "Arknights-Tile-Pos"
        key = level_id.lower().replace("/", "-")
        for f in d.glob(f"*{key}.json"):
            return cls(json.loads(f.read_text(encoding="utf-8")))
        return None

    # ---- TileCalc2 ----------------------------------------------------------------------------
    def _camera(self, side: bool, width=W, height=H) -> list[float]:
        x, y, z = self.view[1 if side else 0]
        t = (9 / 16 - height / width) / (9 / 16 - 3 / 4)
        return [x - 1.4 * t, y - 2.8 * t, z]

    @staticmethod
    def _matrix(pos, euler, ratio, fov=20 * DEG, far=1000.0, near=0.3) -> list[list[float]]:
        cy, sy, cx, sx, tf = math.cos(euler[0]), math.sin(euler[0]), math.cos(euler[1]), math.sin(euler[1]), math.tan(fov)
        tr = [[1, 0, 0, -pos[0]], [0, 1, 0, -pos[1]], [0, 0, 1, -pos[2]], [0, 0, 0, 1]]
        my = [[cy, 0, sy, 0], [0, 1, 0, 0], [-sy, 0, cy, 0], [0, 0, 0, 1]]
        mx = [[1, 0, 0, 0], [0, cx, -sx, 0], [0, -sx, -cx, 0], [0, 0, 0, 1]]
        pj = [[ratio / tf, 0, 0, 0], [0, 1 / tf, 0, 0],
              [0, 0, -(far + near) / (far - near), -(far * near * 2) / (far - near)], [0, 0, -1, 0]]
        return _mm(_mm(_mm(pj, mx), my), tr)

    def world_to_screen(self, world, side: bool = False, offset=(0.0, 0.0, 0.0)) -> tuple[int, int]:
        pos = [a + b for a, b in zip(self._camera(side), offset)]
        euler = (10 * DEG, 30 * DEG) if side else (0.0, 30 * DEG)
        m = self._matrix(pos, euler, H / W)
        v = [*world, 1.0]
        r = [sum(m[i][k] * v[k] for k in range(4)) for i in range(4)]
        r = [(x / r[3] + 1) / 2 for x in r]
        return int(round(r[0] * W)), int(round((1 - r[1]) * H))

    def world(self, x: float, y: float) -> tuple[float, float, float]:
        xi, yi = int(round(x)), int(round(y))
        ht = self.tiles[yi][xi].get("heightType", 0) if 0 <= yi < self.h and 0 <= xi < self.w else 0
        return x - (self.w - 1) / 2, (self.h - 1) / 2 - y, ht * -0.4

    def screen(self, x: float, y: float, side: bool = False) -> tuple[int, int]:
        """格子（可為浮點）→ 螢幕像素。side=True 為點選幹員後的側視角。"""
        return self.world_to_screen(self.world(x, y), side)

    def retreat_button(self) -> tuple[int, int]:
        return self.world_to_screen((-REL[0], REL[1], REL[2]), True)

    def skill_button(self) -> tuple[int, int]:
        return self.world_to_screen((REL[0], -REL[1], REL[2]), True)

    def tile_at(self, px: float, py: float, max_dist: float = 60.0) -> tuple[int, int] | None:
        """螢幕像素 → 最近的格子中心（反投影用最近鄰，避免解高度歧義）。"""
        best, bd = None, max_dist
        for y in range(self.h):
            for x in range(self.w):
                sx, sy = self.screen(x, y)
                d = math.hypot(sx - px, sy - py)
                if d < bd:
                    best, bd = (x, y), d
        return best

    def pos_at(self, px: float, py: float) -> tuple[float, float] | None:
        """螢幕像素 → 浮點格座標（地面高度 0 平面上的線性內插，供敵人位置使用）。"""
        t = self.tile_at(px, py, max_dist=200.0)
        if t is None:
            return None
        x0, y0 = t
        s0 = self.screen(x0, y0)
        sub = lambda p, q: (p[0] - q[0], p[1] - q[1])  # noqa: E731
        ex = sub(self.screen(x0 + 1, y0), s0) if x0 + 1 < self.w else sub(s0, self.screen(x0 - 1, y0))
        ey = sub(self.screen(x0, y0 + 1), s0) if y0 + 1 < self.h else sub(s0, self.screen(x0, y0 - 1))
        d = sub((px, py), s0)
        det = ex[0] * ey[1] - ey[0] * ex[1]
        if abs(det) < 1e-9:
            return float(x0), float(y0)
        a = (d[0] * ey[1] - ey[0] * d[1]) / det
        b = (ex[0] * d[1] - d[0] * ex[1]) / det
        return float(x0 + a), float(y0 + b)


def _mm(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]
