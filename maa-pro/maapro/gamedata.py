"""讀取使用者本機的 Kengxxiao/ArknightsGameData（zh_CN）補齊 MAA 資源沒有的數值：

- 幹員：各精英最高等級的生命/攻/防/法抗、**部署費用**、阻擋數、攻擊間隔、再部署時間、射程（character_table）
- 技能：SP 類型、初始/消耗 SP、持續時間、手動/自動、blackboard（skill_table，取最高等級＝專三或 7 級）
- 關卡：**敵人路線、波次出怪時間**、初始/上限費用、回費速度、生命值（levels/obt/roguelike/roN/*.json）
- 敵人：生命/攻/防/法抗/移速/攻擊方式/飛行/漏怪扣血（levels/enemydata/enemy_database.json + 關卡覆寫）
- 收藏品：名稱、效果文字、buff key（roguelike_topic_table details.rogue_N.items / relics）

授權：該倉庫**沒有授權檔**，資料版權屬鷹角。因此本專案不複製、不散布任何資料，只在執行時讀取使用者自行 clone 的路徑。
座標：關卡 JSON 的 row 0 在最下方；MAA Arknights-Tile-Pos 的 y 0 在最上方 → y = height - 1 - row（已用 level_rogue1_1-1 核對）。
"""
from __future__ import annotations

import json
from collections import deque
from dataclasses import dataclass, field
from functools import cached_property
from pathlib import Path
from typing import Any

Pt = tuple[int, int]
THEME_TOPIC = {"Phantom": "rogue_1", "Mizuki": "rogue_2", "Sami": "rogue_3", "Sarkaz": "rogue_4",
               "JieGarden": "rogue_5", "BlackFlow": "rogue_6"}
ARTS_PROFESSIONS = {"CASTER"}
ARTS_SUBPROF = {"craftsman": False, "bard": True, "ritualist": True, "underminer": True, "blessing": True,
                "artsfghter": True, "artsprotector": True, "incantationmedic": True, "funnel": True, "slower": True,
                "summoner": True, "chain": True, "geek": False}


@dataclass
class OperStats:
    name: str
    char_id: str
    profession: str
    sub: str
    position: str
    elite: int
    hp: float
    atk: float
    defense: float
    res: float
    cost: int
    block: int
    interval: float
    respawn: float
    range_id: str
    arts: bool
    skills: list[dict] = field(default_factory=list)


@dataclass
class EnemyStats:
    key: str
    name: str
    hp: float
    atk: float
    defense: float
    res: float
    speed: float
    interval: float
    motion: str          # WALK | FLY
    apply_way: str       # MELEE | RANGED | NONE
    range_radius: float
    life_reduce: int
    weight: int          # 佔用阻擋數（massLevel 無關，遊戲以 blockCnt 欄位表示敵人佔用量；缺省 1）
    level_type: str


@dataclass
class Spawn:
    time: float
    enemy: str
    route: int
    weight: float = 1.0  # 隨機組的期望權重（0–1）
    wave: int = 0        # 所屬波次
    offset: float = 0.0  # 相對波次開始的時間
    blocks: bool = True  # False：dontBlockWave / isUnharmfulAndAlwaysCountAsKilled（不阻擋下一波）


@dataclass
class Level:
    level_id: str
    width: int
    height: int
    options: dict
    routes: list[dict]       # {"motion", "cells": [Pt], "start", "end"}
    spawns: list[Spawn]
    waves: list[dict]        # [{"pre", "post", "max_wait"}]；max_wait<0 表示等清場才開下一波
    enemies: dict[str, EnemyStats]
    tiles: list[list[dict]]  # Tile-Pos 相容（y 由上而下），buildableType 為整數


def _num(v: dict | Any) -> Any:
    return v.get("m_value") if isinstance(v, dict) else v


def _merge(base: dict, over: dict | None) -> dict:
    """m_defined=True 的欄位覆寫。"""
    out = dict(base)
    for k, v in (over or {}).items():
        if k == "attributes" and isinstance(v, dict):
            attrs = dict(out.get("attributes", {}))
            for ak, av in v.items():
                if isinstance(av, dict) and av.get("m_defined"):
                    attrs[ak] = av
            out["attributes"] = attrs
        elif isinstance(v, dict) and v.get("m_defined"):
            out[k] = v
    return out


BUILDABLE = {"NONE": 0, "MELEE": 1, "RANGED": 2, "ALL": 3}


class GameData:
    def __init__(self, root: Path):
        root = Path(root)
        self.base = root / "zh_CN" / "gamedata" if (root / "zh_CN").is_dir() else root
        if not (self.base / "excel" / "character_table.json").is_file():
            raise FileNotFoundError(f"不是 ArknightsGameData 目錄：{root}")

    def _load(self, rel: str) -> Any:
        return json.loads((self.base / rel).read_text(encoding="utf-8"))

    @cached_property
    def version(self) -> str:
        p = self.base / "excel" / "data_version.txt"
        return p.read_text(encoding="utf-8").strip().replace("\n", " ") if p.is_file() else "?"

    @cached_property
    def characters(self) -> dict[str, dict]:
        return self._load("excel/character_table.json")

    @cached_property
    def by_name(self) -> dict[str, str]:
        out: dict[str, str] = {}
        for cid, v in self.characters.items():
            if cid.startswith("char_") and v.get("profession") not in ("TOKEN", "TRAP"):
                out.setdefault(v["name"], cid)
        return out

    @cached_property
    def skill_table(self) -> dict[str, dict]:
        return self._load("excel/skill_table.json")

    @cached_property
    def range_table(self) -> dict[str, list[Pt]]:
        """range_table grids: row 向上為正 → 轉成 MAA 的 (x, y)（y 向下）。"""
        out = {}
        for rid, r in self._load("excel/range_table.json").items():
            out[rid] = [(g["col"], -g["row"]) for g in r.get("grids", [])]
        return out

    @cached_property
    def enemy_db(self) -> dict[str, list[dict]]:
        d = self._load("levels/enemydata/enemy_database.json")
        return {e["Key"]: e["Value"] for e in d["enemies"]}

    # ---- 幹員 ---------------------------------------------------------------------------------
    def oper(self, name: str, elite: int = 2, trust: float = 1.0) -> OperStats | None:
        cid = self.by_name.get(name)
        if cid is None:
            return None
        v = self.characters[cid]
        phases = v["phases"]
        ph = phases[min(max(elite, 0), len(phases) - 1)]
        a = dict(ph["attributesKeyFrames"][-1]["data"])
        fav = (v.get("favorKeyFrames") or [{}])[-1].get("data") or {}  # 信賴 100% 加成（真實資料）
        for k in ("maxHp", "atk", "def"):
            a[k] = a[k] + (fav.get(k) or 0) * trust
        skills = []
        for i, s in enumerate(v.get("skills") or []):
            need = int(str(s.get("unlockCond", {}).get("phase", "PHASE_0"))[-1])
            if need > elite or s.get("skillId") not in self.skill_table:
                continue
            lv = self.skill_table[s["skillId"]]["levels"][-1]
            sp = lv.get("spData") or {}
            skills.append({"index": i + 1, "id": s["skillId"], "name": lv.get("name"), "type": lv.get("skillType"),
                           "sp_type": sp.get("spType"), "sp_cost": sp.get("spCost", 0), "init_sp": sp.get("initSp", 0),
                           "charges": sp.get("maxChargeTime", 1), "duration": lv.get("duration", 0.0),
                           "range_id": lv.get("rangeId"),
                           "bb": {b["key"]: b.get("value") for b in lv.get("blackboard") or []}})
        sub = v.get("subProfessionId", "")
        arts = v.get("profession") in ARTS_PROFESSIONS or ARTS_SUBPROF.get(sub, False)
        if v.get("profession") == "MEDIC":
            arts = False
        return OperStats(name, cid, v.get("profession", ""), sub, v.get("position", ""), phases.index(ph),
                         a["maxHp"], a["atk"], a["def"], a["magicResistance"], int(a["cost"]), int(a["blockCnt"]),
                         a["baseAttackTime"] * 100.0 / max(a.get("attackSpeed", 100.0), 1.0), a["respawnTime"],
                         ph.get("rangeId") or "", arts, skills)

    # ---- 收藏品 -------------------------------------------------------------------------------
    @cached_property
    def topic(self) -> dict:
        return self._load("excel/roguelike_topic_table.json")

    def relics(self, theme: str) -> list[dict]:
        d = self.topic["details"][THEME_TOPIC[theme]]
        rel = d.get("relics", {})
        out = []
        for k, it in d.get("items", {}).items():
            if it.get("type") != "RELIC":
                continue
            out.append({"id": k, "name": it.get("name"), "usage": it.get("usage"), "rarity": it.get("rarity"),
                        "buffs": [b.get("key") for b in rel.get(k, {}).get("buffs", [])]})
        return out

    def stage_levels(self, theme: str) -> dict[str, str]:
        """關卡名 → levelId（小寫，與 Tile-Pos 一致）。同名多關（普通/緊急）取第一個。"""
        out: dict[str, str] = {}
        for s in self.topic["details"][THEME_TOPIC[theme]].get("stages", {}).values():
            out.setdefault(s["name"], s["levelId"].lower())
        return out

    # ---- 敵人 ---------------------------------------------------------------------------------
    def enemy(self, ref: dict) -> EnemyStats | None:
        vals = self.enemy_db.get(ref["id"])
        if not vals:
            return None
        data = vals[0]["enemyData"]
        for v in vals[1:]:
            if v.get("level", v.get("Level", 0)) <= ref.get("level", 0):
                data = _merge(data, v["enemyData"])
        data = _merge(data, ref.get("overwrittenData"))
        at = {k: _num(v) for k, v in data["attributes"].items()}
        return EnemyStats(ref["id"], _num(data.get("name")) or ref["id"], float(at.get("maxHp") or 0),
                          float(at.get("atk") or 0), float(at.get("def") or 0), float(at.get("magicResistance") or 0),
                          float(at.get("moveSpeed") or 0), float(at.get("baseAttackTime") or 1.0) or 1.0,
                          _num(data.get("motion")) or "WALK", _num(data.get("applyWay")) or "MELEE",
                          float(_num(data.get("rangeRadius")) or -1), int(_num(data.get("lifePointReduce")) or 1),
                          max(int(at.get("blockCnt") or 1), 1), _num(data.get("levelType")) or "NORMAL")

    # ---- 關卡 ---------------------------------------------------------------------------------
    def level_path(self, level_id: str) -> Path | None:
        rel = level_id.lower().removeprefix("obt/")
        p = self.base / "levels" / "obt" / f"{rel}.json"
        return p if p.is_file() else None

    def level(self, level_id: str, *, include_hidden: bool = False) -> Level | None:
        p = self.level_path(level_id)
        if p is None:
            return None
        lv = json.loads(p.read_text(encoding="utf-8"))
        md = lv["mapData"]
        H, W = len(md["map"]), len(md["map"][0])
        tiles = []
        for row in md["map"]:
            out_row = []
            for idx in row:
                t = md["tiles"][idx]
                k = t["tileKey"]
                out_row.append({"tileKey": k, "buildableType": BUILDABLE.get(t.get("buildableType"), 0),
                                "heightType": 1 if t.get("heightType") == "HIGHLAND" else 0,
                                "passable": t.get("passableMask"),
                                "isStart": k in ("tile_start", "tile_flystart"), "isEnd": k == "tile_end"})
            tiles.append(out_row)
        to_xy = lambda pos: (pos["col"], H - 1 - pos["row"])  # noqa: E731
        routes = []
        for r in lv.get("routes") or []:
            if not r:
                routes.append({"motion": "NONE", "cells": []})
                continue
            motion = r.get("motionMode", "WALK")
            start, end = to_xy(r["startPosition"]), to_xy(r["endPosition"])
            cells, waits, jumps = [start], {}, set()

            def go(dst, cells=cells, motion=motion):
                seg = _line(cells[-1], dst) if motion == "FLY" else (_bfs(tiles, cells[-1], dst) or _line(cells[-1], dst))
                cells.extend(seg[1:])

            for c in r.get("checkpoints") or []:
                ty = c.get("type")
                if ty == "MOVE":
                    go(to_xy(c["position"]))
                elif ty in ("WAIT_FOR_SECONDS", "WAIT_CURRENT_FRAGMENT_TIME", "WAIT_CURRENT_WAVE_TIME"):
                    i = len(cells) - 1
                    waits[i] = waits.get(i, 0.0) + float(c.get("time") or 0.0)
                elif ty == "APPEAR_AT_POS":
                    jumps.add(len(cells))
                    cells.append(to_xy(c["position"]))
            go(end)
            routes.append({"motion": motion, "cells": cells, "start": start, "end": end, "waits": waits,
                           "jumps": sorted(jumps)})
        refs = {r["id"]: r for r in lv.get("enemyDbRefs") or []}
        enemies = {}
        for k, ref in refs.items():
            e = self.enemy(ref)
            if e:
                enemies[k] = e
        raw_waves = lv.get("waves") or []
        spawns = _flatten_waves(raw_waves, set(enemies), include_hidden)
        waves = [{"pre": w.get("preDelay", 0.0), "post": w.get("postDelay", 0.0),
                  "max_wait": w.get("maxTimeWaitingForNextWave", -1.0)} for w in raw_waves]
        return Level(lv.get("levelId") or level_id, W, H, lv.get("options", {}), routes, spawns, waves, enemies,
                     tiles)


def _line(a: Pt, b: Pt) -> list[Pt]:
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


def _walkable(t: dict) -> bool:
    if t.get("passable") is not None:
        return t["passable"] == "ALL"
    return t.get("heightType", 0) == 0 and t.get("tileKey") not in ("tile_forbidden", "tile_hole", "tile_empty")


def _bfs(tiles: list[list[dict]], a: Pt, b: Pt) -> list[Pt] | None:
    H, W = len(tiles), len(tiles[0])
    prev: dict[Pt, Pt | None] = {a: None}
    q = deque([a])
    while q:
        p = q.popleft()
        if p == b:
            out = []
            while p is not None:
                out.append(p)
                p = prev[p]
            return out[::-1]
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            n = (p[0] + dx, p[1] + dy)
            if 0 <= n[0] < W and 0 <= n[1] < H and n not in prev and (n == b or _walkable(tiles[n[1]][n[0]])):
                prev[n] = p
                q.append(n)
    return None


def _flatten_waves(waves: list[dict], known: set[str], include_hidden: bool) -> list[Spawn]:
    """波次 → 出怪時間表。假設：上一波最後一隻出現後 postDelay 秒開始下一波（不等清場，偏嚴格）；
    同一 fragment 內同 randomSpawnGroupKey 的行動依 weight 取期望值。"""
    out: list[Spawn] = []
    t = 0.0
    for wi, w in enumerate(waves):
        t += w.get("preDelay", 0.0)
        wave_start = t
        wave_end = t
        for f in w.get("fragments") or []:
            t += f.get("preDelay", 0.0)
            acts = [a for a in f.get("actions") or [] if a.get("actionType") == "SPAWN" and a.get("key") in known
                    and (include_hidden or not a.get("hiddenGroup"))]
            grp_w: dict[str, float] = {}
            for a in acts:
                if a.get("randomSpawnGroupKey"):
                    grp_w[a["randomSpawnGroupKey"]] = grp_w.get(a["randomSpawnGroupKey"], 0) + a.get("weight", 1)
            frag_end = t
            for a in acts:
                g = a.get("randomSpawnGroupKey")
                wt = a.get("weight", 1) / grp_w[g] if g and grp_w.get(g) else 1.0
                for i in range(int(a.get("count", 1))):
                    st = t + a.get("preDelay", 0.0) + i * a.get("interval", 0.0)
                    out.append(Spawn(st, a["key"], int(a.get("routeIndex", 0)), wt, wi, st - wave_start,
                                     not (a.get("dontBlockWave") or a.get("isUnharmfulAndAlwaysCountAsKilled"))))
                    frag_end = max(frag_end, st)
            t = frag_end
            wave_end = max(wave_end, t)
        t = wave_end + w.get("postDelay", 0.0)
    out.sort(key=lambda s: s.time)
    return out
