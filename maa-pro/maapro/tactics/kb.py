"""知識層：幹員（職業、分支、各精英階段射程）、組分類、幹員盒、原生作業先驗。全部讀 MAA 自帶資料，零 token。

MAA v6.23.3 資料可得性（實測）：
- battle_data.json：name/profession/subProfessionId/position/rarity/rangeId[精零,精一,精二] + ranges 表。
- 沒有：部署費用、技能數值與冷卻、天賦、模組、敵人波次。引擎不假設這些數值；敵人資訊只用地圖可推得的部分
  （地面/飛行出怪點、路徑），另可由使用者提供 enemy_profile（目前只用 has_air）。
射程座標慣例照 MaaCore：Point(x, y) 朝右，依 Right→Up→Left→Down 逐次逆時針旋轉 (x, y)→(y, -x)
（RoguelikeBattleTaskPlugin.cpp get_attack_range），y 往下為正（Point::up()={0,-1}）。
"""
from __future__ import annotations

import json
from collections import Counter
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Iterable

OPER_PROFESSIONS = {"PIONEER", "WARRIOR", "TANK", "SNIPER", "CASTER", "MEDIC", "SUPPORT", "SPECIAL"}
DIRECTIONS = ("right", "up", "left", "down")

# MaaCore 找不到射程時的預設（同檔 get_attack_range），我們同樣沿用
DEFAULT_RANGE = {
    "SUPPORT": [(x, y) for y in (-1, 0, 1) for x in (-1, 0, 1, 2)],
    "CASTER": [(0, -1), (1, -1), (2, -1), (0, 0), (1, 0), (2, 0), (3, 0), (0, 1), (1, 1), (2, 1)],
    "MEDIC": [(x, y) for y in (-1, 0, 1) for x in (0, 1, 2, 3)],
    "SNIPER": [(x, y) for y in (-1, 0, 1) for x in (0, 1, 2, 3)],
    "WARRIOR": [(0, 0), (1, 0), (2, 0)],
    "SPECIAL": [(0, 0), (1, 0)], "TANK": [(0, 0), (1, 0)], "PIONEER": [(0, 0), (1, 0)],
}

# 組的戰術類別（依組內幹員職業占比判定，不依組名）
BLOCKER, PIONEER, RANGED, HEALER, SUPPORT, SPECIAL, DEVICE = (
    "blocker", "pioneer", "ranged", "healer", "support", "special", "device")


def rotate(points: Iterable[tuple[int, int]], direction: str) -> list[tuple[int, int]]:
    pts = list(points)
    for d in DIRECTIONS:
        if d == direction:
            return pts
        pts = [(y, -x) for x, y in pts]
    return pts


@dataclass
class Oper:
    name: str
    profession: str
    sub: str
    position: str
    rarity: int
    range_ids: list[str]


@dataclass
class Group:
    name: str
    cls: str
    position: str  # MELEE / RANGED / ALL
    members: list[str]
    order: int


@dataclass
class Roster:
    """幹員盒：name -> elite。None 表示「不限制」（未提供幹員盒時，視為全部擁有、精二）。"""
    elite: dict[str, int] | None = None

    def owns(self, name: str) -> bool:
        return self.elite is None or name in self.elite

    def elite_of(self, name: str) -> int:
        return 2 if self.elite is None else self.elite.get(name, 0)

    @classmethod
    def load(cls, path: Path | None) -> "Roster":
        """支援 MAA OperBoxInfo 回調（details.own_opers[{name,elite,...}]，OperBoxRecognitionTask.cpp:91-99）、
        其外層 {"details": ...}，或簡單 {"幹員": 精英} / [{"name","elite"}]。"""
        if path is None:
            return cls(None)
        data = json.loads(Path(path).read_text(encoding="utf-8"))
        if isinstance(data, dict) and "details" in data:
            data = data["details"]
        if isinstance(data, dict) and "own_opers" in data:
            data = data["own_opers"]
        if isinstance(data, dict):
            return cls({k: int(v) for k, v in data.items()})
        return cls({o["name"]: int(o.get("elite", 0)) for o in data if o.get("own", True)})


@dataclass
class KB:
    opers: dict[str, Oper]
    ranges: dict[str, list[tuple[int, int]]]
    groups: list[Group] = field(default_factory=list)

    @classmethod
    def from_battle_data(cls, bd: dict) -> "KB":
        opers: dict[str, Oper] = {}
        for v in bd.get("chars", {}).values():
            n = v.get("name", "")
            if n in opers and opers[n].profession in OPER_PROFESSIONS:
                continue
            opers[n] = Oper(n, v.get("profession", ""), v.get("subProfessionId", ""), v.get("position", ""),
                            int(v.get("rarity", 0)), list(v.get("rangeId", [])))
        ranges = {k: [(int(p[0]), int(p[1])) for p in pts] for k, pts in bd.get("ranges", {}).items()}
        return cls(opers, ranges)

    def attack_range(self, name: str, elite: int) -> list[tuple[int, int]]:
        o = self.opers.get(name)
        if o is None:
            return [(0, 0)]
        if o.range_ids:
            rid = o.range_ids[min(max(elite, 0), len(o.range_ids) - 1)]
            if rid in self.ranges:
                return self.ranges[rid]
        return DEFAULT_RANGE.get(o.profession, [(0, 0)])

    def load_groups(self, recruitment: dict) -> list[Group]:
        out = []
        for i, g in enumerate(recruitment.get("priority", [])):
            names = [o["name"] for o in g.get("opers", [])]
            prof = Counter(self.opers[n].profession for n in names if n in self.opers)
            pos = Counter(self.opers[n].position for n in names if n in self.opers
                          and self.opers[n].profession in OPER_PROFESSIONS)
            out.append(Group(g["name"], classify(prof), _position(pos), names, i))
        self.groups = out
        return out


def classify(prof: Counter) -> str:
    total = sum(prof.values())
    if total == 0:
        return DEVICE
    real = {k: v for k, v in prof.items() if k in OPER_PROFESSIONS}
    if sum(real.values()) < total / 2:
        return DEVICE
    n = sum(real.values())
    share = lambda *ks: sum(real.get(k, 0) for k in ks) / n  # noqa: E731
    if share("MEDIC") >= 0.3:
        return HEALER
    top = max(real, key=real.get)
    if top == "PIONEER" and share("PIONEER") >= 0.5:
        return PIONEER
    if share("TANK", "WARRIOR") >= 0.5 or (top in ("TANK", "WARRIOR")):
        return BLOCKER
    if share("SNIPER", "CASTER") >= 0.5 or top in ("SNIPER", "CASTER"):
        return RANGED
    if top == "SPECIAL":
        return SPECIAL
    return SUPPORT


def _position(pos: Counter) -> str:
    if not pos:
        return "ALL"
    m, r = pos.get("MELEE", 0), pos.get("RANGED", 0)
    if m and r and min(m, r) / (m + r) >= 0.25:
        return "ALL"
    return "MELEE" if m >= r else "RANGED"


def representative(kb: KB, group: Group, roster: Roster) -> str | None:
    """組內第一個擁有的幹員（MAA 同條目內依組內順序遞補，order_in_group）。"""
    for n in group.members:
        o = kb.opers.get(n)
        if o and o.profession in OPER_PROFESSIONS and roster.owns(n):
            return n
    return None


def usable_groups(kb: KB, roster: Roster, cls: str | None = None) -> list[tuple[Group, str]]:
    out = []
    for g in kb.groups:
        if cls is not None and g.cls != cls:
            continue
        rep = representative(kb, g, roster)
        if rep:
            out.append((g, rep))
    return out


def native_priors(entries: Iterable[dict[str, Any]]) -> dict[str, Counter]:
    """從人工作業統計各戰術類別落在哪種地形特徵（供評分用的先驗）。entries 由 evaluate.extract_features 產生。"""
    out: dict[str, Counter] = {}
    for e in entries:
        out.setdefault(e["cls"], Counter())[e["feature"]] += 1
    return out
