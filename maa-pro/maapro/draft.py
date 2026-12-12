"""本機作業草稿生成器：只用 MAA 自帶的地圖資料（Arknights-Tile-Pos）與 recruitment 的組名，產生 MAA 原生 autopilot JSON。

用途：替「官方沒有作業、走泛用邏輯」的關卡產生候選作業。輸出一律標為 candidate，必須經實戰統計才能升級。
演算法（確定性、零 token）：
1. 從出怪點（tile_start / isStart）沿可行走地塊 BFS 到藍門（tile_end / isEnd），傳送門 telin→telout 視為相連。
2. 每個藍門取最短路徑上最靠近藍門、且可近戰部署的地塊當阻擋點（replacement_home），朝向面對來怪方向。
3. 阻擋點周圍（切比雪夫距離 ≤2）的可遠程部署地塊依距離排序，依序放輸出、治療、狙擊組。
4. 阻擋點相鄰的另一個近戰地塊放先鋒（回費），只在前段擊殺數內部署。
座標慣例：location=[x, y]、tiles[y][x]；MAA Point::up()={0,-1}，即 y 變小為「上」（AsstTypes.h）。
"""
from __future__ import annotations

from collections import deque
from typing import Any

from maapro.validate import MELEE_OK, RANGED_OK

BLOCK_GROUPS = ["地面阻挡", "棘刺", "地面单切", "银灰", "史尔特尔", "炮灰", "其他地面"]
PIONEER_GROUPS = ["回费"]
RANGED_SLOTS = [
    ["高台C", "高台输出", "盾法", "高台预备"],
    ["凯尔希", "浊心斯卡蒂", "奶"],
    ["速狙", "狙击", "高台输出", "高台预备"],
]
DIR_OF = {(0, -1): "up", (0, 1): "down", (-1, 0): "left", (1, 0): "right"}


def _passable(t: dict) -> bool:
    return t.get("heightType", 1) == 0 and t.get("tileKey") not in ("tile_forbidden", "tile_hole", "tile_empty")


def _toward(a: tuple[int, int], b: tuple[int, int]) -> str:
    dx, dy = b[0] - a[0], b[1] - a[1]
    if abs(dx) >= abs(dy):
        return "right" if dx > 0 else "left"
    return "down" if dy > 0 else "up"


def _bfs(cells, src, ends, tel_out):
    prev = {src: None}
    q = deque([src])
    while q:
        cur = q.popleft()
        nbrs = [(cur[0] + dx, cur[1] + dy) for dx, dy in DIR_OF]
        if cells[cur].get("tileKey") == "tile_telin":
            nbrs += tel_out
        for n in nbrs:
            if n in cells and n not in prev and (_passable(cells[n]) or n in ends):
                prev[n] = cur
                q.append(n)
    return prev


def all_paths(tiles: list[list[dict]]) -> list[list[tuple[int, int]]]:
    """每個（出怪點, 藍門）組合的最短路徑，座標為 (x, y)。"""
    h, w = len(tiles), len(tiles[0])
    cells = {(x, y): tiles[y][x] for y in range(h) for x in range(w)}
    # 飛行出怪點（tile_flystart）的敵人不走地面路徑，不能拿來選阻擋點
    starts = [p for p, t in cells.items()
              if (t.get("isStart") or t.get("tileKey") == "tile_start") and t.get("tileKey") != "tile_flystart"]
    ends = [p for p, t in cells.items() if t.get("isEnd") or t.get("tileKey") == "tile_end"]
    tel_out = [p for p, t in cells.items() if t.get("tileKey") == "tile_telout"]
    out = []
    for s in starts:
        prev = _bfs(cells, s, set(ends), tel_out)
        for e in ends:
            if e not in prev:
                continue
            path, p = [], e
            while p is not None:
                path.append(p)
                p = prev[p]
            out.append(list(reversed(path)))
    return out


def paths_to_ends(tiles: list[list[dict]]) -> dict[tuple[int, int], list[tuple[int, int]]]:
    """藍門 -> 最短的一條路徑（相容舊介面）。"""
    best: dict = {}
    for p in all_paths(tiles):
        if p[-1] not in best or len(p) < len(best[p[-1]]):
            best[p[-1]] = p
    return best


def choose_blocks(tiles: list[list[dict]]) -> list[tuple[tuple[int, int], tuple[int, int]]]:
    """選阻擋點：覆蓋最多條路徑、且離藍門最近（至少 1 格）的近戰地塊；重複直到所有路徑都被擋住。
    回傳 [(阻擋點, 上游鄰格)]。"""
    bt = lambda p: tiles[p[1]][p[0]].get("buildableType", 0)  # noqa: E731
    paths = [p for p in all_paths(tiles) if len(p) >= 3]
    blocks = []
    while paths:
        score: dict = {}
        for idx, p in enumerate(paths):
            for i in range(1, len(p) - 1):
                if bt(p[i]) in MELEE_OK:
                    d = len(p) - 1 - i
                    cov, dist, ups = score.get(p[i], (set(), 99, p[i - 1]))
                    cov.add(idx)
                    score[p[i]] = (cov, min(dist, d), ups if dist <= d else p[i - 1])
        if not score:
            break
        tile, (cov, _, ups) = max(score.items(), key=lambda kv: (len(kv[1][0]), -kv[1][1], -kv[0][1], -kv[0][0]))
        blocks.append((tile, ups))
        paths = [p for i, p in enumerate(paths) if i not in cov]
    return blocks


def generate(stage_name: str, tiles: list[list[dict]], groups: set[str]) -> dict[str, Any] | None:
    """回傳 autopilot JSON；地圖沒有可用阻擋點時回傳 None。"""
    h, w = len(tiles), len(tiles[0])
    bt = lambda p: tiles[p[1]][p[0]].get("buildableType", 0)  # noqa: E731
    keep = lambda gs: [g for g in gs if g in groups]  # noqa: E731
    homes, plan, used = [], [], set()
    for block, upstream in choose_blocks(tiles):
        if block in used:
            continue
        face = _toward(block, upstream)
        homes.append({"location": list(block), "direction": face})
        used.add(block)
        side = [(block[0] + dx, block[1] + dy) for dx, dy in DIR_OF]
        side = [p for p in side if 0 <= p[0] < w and 0 <= p[1] < h and bt(p) in MELEE_OK and p not in used]
        if side and keep(PIONEER_GROUPS):
            plan.append({"groups": keep(PIONEER_GROUPS), "location": list(side[0]), "direction": face,
                         "condition": [0, 15]})
            used.add(side[0])
        if keep(BLOCK_GROUPS):
            plan.append({"groups": keep(BLOCK_GROUPS), "location": list(block), "direction": face})
        ranged = sorted(
            ((x, y) for y in range(h) for x in range(w)
             if bt((x, y)) in RANGED_OK and bt((x, y)) not in MELEE_OK
             and max(abs(x - block[0]), abs(y - block[1])) <= 2 and (x, y) not in used),
            key=lambda p: (abs(p[0] - block[0]) + abs(p[1] - block[1]), p[1], p[0]))
        for slot, p in zip(RANGED_SLOTS, ranged):
            gs = keep(slot)
            if gs:
                plan.append({"groups": gs, "location": list(p), "direction": _toward(p, upstream)})
                used.add(p)
    if not homes:
        return None
    return {"stage_name": stage_name,
            "doc": "maapro draft v0.1：由地圖自動產生的候選作業，未經實戰驗證",
            "replacement_home": homes, "deploy_plan": plan}


def home_agreement(generated: dict, human: dict) -> bool:
    """草稿阻擋點是否落在人工作業任一 replacement_home 的曼哈頓距離 1 內（用來量化草稿品質）。"""
    hs = [tuple(h["location"]) for h in human.get("replacement_home", [])]
    gs = [tuple(h["location"]) for h in generated.get("replacement_home", [])]
    return any(abs(a[0] - b[0]) + abs(a[1] - b[1]) <= 1 for a in gs for b in hs)
