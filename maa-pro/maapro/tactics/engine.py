"""戰術決策引擎：依「實際幹員盒 + 地圖 + 原生組」以評分 + 集束搜尋決定部署位置、朝向、順序與擊殺數窗口，
輸出 MAA 原生 autopilot JSON（deploy_plan 的 groups 即替代清單，局內由 MaaCore 依組內順序自動遞補）。

為什麼在戰前決策：MaaCore 局內只讀資源 JSON，能依局內狀態切換的只有擊殺數窗口（condition）、撤退計畫與技能用法
（skill_usage 0 不用 / 1 好了就用 / 2 用 N 次，BattleHelper.cpp:817）。不改 MAA 的前提下，最接近「動態」的做法
是：戰前依幹員盒選出可用組與射程，局內交給原生組化部署遞補。
"""
from __future__ import annotations

import copy
import hashlib
import json
import math
from collections import Counter
from dataclasses import dataclass, field
from typing import Any

from maapro.tactics import kb as K
from maapro.tactics.geo import MapModel, Pt

DEFAULT_RULES: dict[str, Any] = {
    "version": 1,
    "weights": {"prior": 1.0, "coverage": 1.0, "block_choke": 2.0, "block_end": 1.0, "off_path_block": -5.0,
                "heal_cover": 1.5, "near_block": 0.6, "pioneer_adjacent": 1.5, "spread": -0.3,
                "aggro": -1.0, "heal_threat": 1.0},
    # 槽位數依官方人工作業統計（206 關平均：阻擋 3.9、遠程 2.8、治療 1.4、先鋒 0.7、輔助 0.3）
    "slots": {"blocker_extra": 1, "ranged": 3, "healer": 1, "healer_per_blockers": 3, "pioneer": 1, "support": 0,
              "special": 0},
    "block_end_peak": 1.5,  # 人工阻擋點多在藍門前 1–2 格，而非貼著藍門
    "pioneer_window": [0, 15],
    "max_groups_per_entry": 6,
    "beam": 6, "topn": 8,
    "stage_overrides": {},   # stage -> {"slots": {...}, "weights": {...}, "prefer_native": bool}
    "skill_overrides": {},   # 幹員 -> {"skill_usage": 0|1|2, "skill_times": n}（編譯成 recruitment 補丁）
}
# 有 ArknightsGameData 關卡資料時的預設（v0.5 在 142 關訓練集選定、64 關測試集驗證一次；使用者規則優先）
DATA_RULES: dict[str, Any] = {"block_end_peak": 1.0, "weights": {"aggro": 0.0}}
TEMPLATE_HEAD = [K.PIONEER, K.BLOCKER, K.RANGED, K.HEALER]


def merged_rules(rules: dict | None, stage: str | None = None) -> dict:
    r = copy.deepcopy(DEFAULT_RULES)
    for src in (rules or {}, (rules or {}).get("stage_overrides", {}).get(stage or "", {})):
        for k, v in src.items():
            if k in ("weights", "slots") and isinstance(v, dict):
                r[k].update(v)
            elif k != "stage_overrides":
                r[k] = copy.deepcopy(v)
    return r


@dataclass
class Placement:
    cls: str
    tile: Pt
    direction: str
    rep: str
    score: float
    why: dict[str, float] = field(default_factory=dict)


@dataclass
class _State:
    score: float = 0.0
    placed: list[Placement] = field(default_factory=list)
    used: frozenset = frozenset()
    seen: dict[Pt, float] = field(default_factory=dict)


class Priors:
    """P(地形特徵 | 戰術類別)，由人工作業統計（evaluate.train_priors）。沒有資料時為均勻分布。"""

    def __init__(self, table: dict[str, dict[str, int]] | None = None):
        self.table = {c: Counter(v) for c, v in (table or {}).items()}

    def logp(self, cls: str, feat: str) -> float:
        c = self.table.get(cls)
        if not c:
            return 0.0
        n, k = sum(c.values()), max(len(c), 1)
        return math.log((c.get(feat, 0) + 0.5) / (n + 0.5 * (k + 1))) - math.log(1.0 / (k + 1))


class Planner:
    def __init__(self, kb: K.KB, roster: K.Roster, priors: Priors | None = None, rules: dict | None = None):
        self.kb, self.roster, self.priors = kb, roster, priors or Priors()
        self.base_rules = rules or {}

    # ---- 評分 -----------------------------------------------------------------------------
    def _local(self, m: MapModel, st: _State, cls: str, p: Pt, rep: str, w: dict) -> tuple[float, str, dict]:
        rng = self.kb.attack_range(rep, self.roster.elite_of(rep))
        why: dict[str, float] = {"prior": w["prior"] * self.priors.logp(cls, m.feature(p))}
        blocks = [x.tile for x in st.placed if x.cls in (K.BLOCKER, K.PIONEER)]
        near = min((abs(p[0] - b[0]) + abs(p[1] - b[1]) for b in blocks), default=9)
        if cls in (K.BLOCKER, K.PIONEER, K.SPECIAL):
            on = p in m.w
            d = m.face_upstream(p) or m.best_direction(p, rng)[0]
            if cls == K.BLOCKER:
                why["choke"] = w["block_choke"] * (m.through.get(p, 0) / max(len(m.paths), 1)) if on else 0.0
                why["end"] = (w["block_end"] / (1 + abs(m.end_dist.get(p, 9) - self._peak))) if on else 0.0
                why["off_path"] = 0.0 if on else w["off_path_block"]
            if cls == K.PIONEER:
                why["adjacent"] = w["pioneer_adjacent"] * (1.0 if near <= 1 else 0.0) + (0.5 if on else 0.0)
            why["coverage"] = w["coverage"] * 0.3 * m.coverage(p, rng, d, seen=st.seen)
            return sum(why.values()), d, why
        if cls == K.HEALER:
            best = None
            for d in K.DIRECTIONS:
                cells = {(p[0] + dx, p[1] + dy) for dx, dy in K.rotate(rng, d)}
                v = sum(1 for b in blocks if b in cells)
                if best is None or v > best[0]:
                    best = (v, d)
            why["heal"] = w["heal_cover"] * best[0]
            if hasattr(m, "exposure"):  # v0.5：依阻擋點承受的威脅加權、避開遠程敵人射程
                cells = {(p[0] + dx, p[1] + dy) for dx, dy in K.rotate(rng, best[1])}
                why["heal_threat"] = w.get("heal_threat", 0.0) * sum(m.w.get(b, 0.0) for b in blocks if b in cells)
                why["aggro"] = w.get("aggro", 0.0) * m.exposure.get(p, 0.0)
            why["near"] = w["near_block"] * (1.0 / (1 + near))
            return sum(why.values()), best[1], why
        d, cov = m.best_direction(p, rng, air=True, seen=st.seen)
        cells = {(p[0] + dx, p[1] + dy) for dx, dy in K.rotate(rng, d)}
        why["coverage"] = w["coverage"] * cov
        why["near"] = w["near_block"] * sum(1 for b in blocks if b in cells)
        if cls == K.SUPPORT:
            why["coverage"] *= 0.5
        if hasattr(m, "exposure"):
            why["aggro"] = w.get("aggro", 0.0) * m.exposure.get(p, 0.0)
        why["spread"] = w["spread"] * sum(1 for x in st.placed if abs(x.tile[0] - p[0]) + abs(x.tile[1] - p[1]) <= 1)
        return sum(why.values()), d, why

    # ---- 搜尋 -----------------------------------------------------------------------------
    def slots(self, m: MapModel, r: dict, avail: dict[str, list]) -> list[str]:
        from maapro.draft import choose_blocks
        nb = max(1, min(3, len(choose_blocks(m.tiles)))) + int(r["slots"].get("blocker_extra", 0))
        nh = r["slots"]["healer"] + (nb - 1) // max(int(r["slots"].get("healer_per_blockers", 3)), 1)
        want = {K.PIONEER: r["slots"]["pioneer"], K.BLOCKER: nb, K.RANGED: r["slots"]["ranged"],
                K.HEALER: nh, K.SUPPORT: r["slots"]["support"], K.SPECIAL: r["slots"]["special"]}
        seq, left = [], {c: n for c, n in want.items() if avail.get(c)}
        for c in TEMPLATE_HEAD:
            if left.get(c, 0) > 0:
                seq.append(c)
                left[c] -= 1
        for c in (K.BLOCKER, K.RANGED, K.SPECIAL, K.SUPPORT, K.HEALER):
            seq += [c] * max(left.get(c, 0), 0)
        return seq

    def plan(self, stage: str, tiles: list[list[dict]], rules: dict | None = None, level=None) -> dict[str, Any]:
        """level：maapro.gamedata.Level（有 ArknightsGameData 時）→ 用真實路線/波次/遠程敵人與到達時間。"""
        user = rules if rules is not None else self.base_rules
        if level is not None:
            base = copy.deepcopy(DATA_RULES)
            for k, v in (user or {}).items():
                if k in ("weights", "slots") and isinstance(v, dict):
                    base.setdefault(k, {}).update(v)
                else:
                    base[k] = copy.deepcopy(v)
            user = base
        r = merged_rules(user, stage)
        w = r["weights"]
        self._peak = float(r.get("block_end_peak", 1.5))
        if level is not None:
            from maapro.tactics.threat import DataMapModel
            m = DataMapModel(tiles, level=level)
        else:
            m = MapModel(tiles)
        avail = {c: K.usable_groups(self.kb, self.roster, c) for c in
                 (K.BLOCKER, K.PIONEER, K.RANGED, K.HEALER, K.SUPPORT, K.SPECIAL)}
        beam = [_State()]
        for cls in self.slots(m, r, avail):
            groups = avail[cls]
            rep = groups[0][1]
            position = groups[0][0].position if groups[0][0].position != "ALL" else (
                "MELEE" if cls in (K.BLOCKER, K.PIONEER, K.SPECIAL) else "RANGED")
            cand_tiles = m.melee_tiles if position == "MELEE" else m.ranged_tiles
            nxt = []
            for st in beam:
                scored = []
                for p in cand_tiles:
                    if p in st.used:
                        continue
                    s, d, why = self._local(m, st, cls, p, rep, w)
                    scored.append((s, p, d, why))
                scored.sort(key=lambda t: (-t[0], t[1][1], t[1][0]))
                for s, p, d, why in scored[: r["topn"]]:
                    seen = dict(st.seen)
                    for dx, dy in K.rotate(self.kb.attack_range(rep, self.roster.elite_of(rep)), d):
                        c = (p[0] + dx, p[1] + dy)
                        if c in m.w:
                            seen[c] = seen.get(c, 0.0) + 1.0
                    nxt.append(_State(st.score + s, st.placed + [Placement(cls, p, d, rep, s, why)],
                                      st.used | {p}, seen))
            if nxt:
                nxt.sort(key=lambda s: -s.score)
                beam = nxt[: r["beam"]]
        best = beam[0]
        return self.compile(stage, best, avail, r, m)

    # ---- 輸出 MAA 原生作業 -----------------------------------------------------------------
    def order(self, st: _State, m: MapModel) -> list[Placement]:
        """v0.5 費用分配：有到達時間時依「最早到敵」排部署順序（MAA 依條目順序等費用），先鋒固定最前，
        治療排在它覆蓋的阻擋之後。沒有關卡資料時維持 v0.4 的模板順序。"""
        arr = getattr(m, "arrival", None)
        if not arr:
            return st.placed

        def cells(x: Placement) -> set:
            rng = self.kb.attack_range(x.rep, self.roster.elite_of(x.rep))
            return {(x.tile[0] + dx, x.tile[1] + dy) for dx, dy in K.rotate(rng, x.direction)}

        urg: dict[int, float] = {}
        for i, x in enumerate(st.placed):
            if x.cls in (K.BLOCKER, K.SPECIAL):
                urg[i] = arr.get(x.tile, min((arr.get(c, 1e9) for c in cells(x)), default=1e9))
            elif x.cls == K.PIONEER:
                urg[i] = -1.0
            elif x.cls != K.HEALER:
                urg[i] = min((arr.get(c, 1e9) for c in cells(x)), default=1e9) + 1.0
        for i, x in enumerate(st.placed):
            if x.cls == K.HEALER:
                cov = cells(x)
                bl = [urg[j] for j, y in enumerate(st.placed) if j in urg and y.cls == K.BLOCKER and y.tile in cov]
                urg[i] = (min(bl) if bl else 1e9) + 2.0
        return [st.placed[i] for i in sorted(range(len(st.placed)), key=lambda i: (urg[i], i))]

    def compile(self, stage: str, st: _State, avail: dict, r: dict, m: MapModel) -> dict[str, Any]:
        plan, homes, explain = [], [], []
        for x in self.order(st, m):
            pos_ok = [g.name for g, _ in avail[x.cls] if g.position == "ALL" or m.fits(x.tile, g.position)]
            groups = pos_ok[: r["max_groups_per_entry"]]
            if not groups:
                continue
            e: dict[str, Any] = {"groups": groups, "location": list(x.tile), "direction": x.direction}
            if x.cls == K.PIONEER:
                e["condition"] = list(r["pioneer_window"])
            plan.append(e)
            if x.cls == K.BLOCKER and not any(h["location"] == list(x.tile) for h in homes):
                homes.append({"location": list(x.tile), "direction": x.direction})
            ex = {"cls": x.cls, "tile": list(x.tile), "rep": x.rep, "score": round(x.score, 3),
                  "why": {k: round(v, 3) for k, v in x.why.items()}}
            if getattr(m, "arrival", None) and x.tile in m.arrival:
                ex["arrival_s"] = round(m.arrival[x.tile], 1)
            explain.append(ex)
        roster_key = "all" if self.roster.elite is None else hashlib.sha256(
            json.dumps(sorted(self.roster.elite.items()), ensure_ascii=False).encode()).hexdigest()[:12]
        doc = {"stage_name": stage,
               "doc": f"maapro tactics v{2 if getattr(m, 'level', None) else 1}（幹員盒 {roster_key}）：評分＋集束搜尋產生的候選作業，未經實戰驗證",
               "replacement_home": homes or ([{"location": plan[0]["location"], "direction": plan[0]["direction"]}]
                                             if plan else []),
               "deploy_plan": plan}
        return {"doc": doc, "explain": explain, "score": round(st.score, 3), "roster": roster_key}


def adapt_native(kb: K.KB, roster: K.Roster, doc: dict, tiles: list[list[dict]] | None = None) -> tuple[dict, list[dict]]:
    """沿用成熟的人工作業，只補「幹員盒裡一個人都沒有」的條目：追加同類別、地塊相容、有擁有幹員的組。
    不刪任何組（肉鴿可臨時招募未擁有的幹員），只在原清單後面追加，所以原作者的優先順序不變。"""
    groups = {g.name: g for g in kb.groups}
    m = MapModel(tiles) if tiles else None
    out = copy.deepcopy(doc)
    changes = []
    for i, e in enumerate(out.get("deploy_plan", [])):
        gs = [groups[g] for g in e.get("groups", []) if g in groups]
        if not gs or any(K.representative(kb, g, roster) for g in gs):
            continue
        cls = Counter(g.cls for g in gs).most_common(1)[0][0]
        if cls == K.DEVICE:
            continue
        loc = tuple(e["location"])
        add = [g.name for g, _ in K.usable_groups(kb, roster, cls)
               if g.name not in e["groups"] and (m is None or g.position == "ALL" or m.fits(loc, g.position))][:3]
        if add:
            e["groups"] = e["groups"] + add
            changes.append({"index": i, "location": list(loc), "class": cls, "added": add})
    return out, changes


def skill_ops(rules: dict, recruitment: dict) -> list[dict]:
    """rules.skill_overrides → recruitment set_oper（每個出現的組設一次；MaaCore 以後出現者覆蓋已設定的欄位）。"""
    ops = []
    for g in recruitment.get("priority", []):
        for o in g.get("opers", []):
            ov = rules.get("skill_overrides", {}).get(o["name"])
            if ov and not any(x["group"] == g["name"] and x["oper"] == o["name"] for x in ops):
                ops.append({"op": "set_oper", "group": g["name"], "oper": o["name"],
                            "fields": {k: ov[k] for k in ("skill", "skill_usage", "skill_times") if k in ov}})
    return ops


def add_backstops(kb: K.KB, roster: K.Roster, doc: dict, tiles: list[list[dict]], level, *,
                  max_end_dist: int = 3, max_groups: int = 4) -> tuple[dict, list[dict]]:
    """v0.5「戰前攔截」：局內漏怪攔截（模擬中最有效的局內動作）的原生近似。
    對每條有出怪的地面路線，若作業在距藍門 ≤ max_end_dist 的路段沒有阻擋類條目，就在**最後**追加一條
    後備阻擋（同類可用組，面向上游）。MAA 依條目順序部署，所以它只在前面條目都部署完、費用足夠時才會上場。"""
    from maapro.tactics.threat import DataMapModel
    m = DataMapModel(tiles, level=level)
    groups = {g.name: g for g in kb.groups}
    out = copy.deepcopy(doc)
    plan = out.setdefault("deploy_plan", [])
    blocker_locs = set()
    for e in plan:
        gs = [groups[g] for g in e.get("groups", []) if g in groups]
        if gs and Counter(g.cls for g in gs).most_common(1)[0][0] in (K.BLOCKER, K.PIONEER, K.SPECIAL):
            blocker_locs.add(tuple(e["location"]))
    used = {tuple(e["location"]) for e in plan}
    cand = [(g, rep) for g, rep in K.usable_groups(kb, roster, K.BLOCKER) + K.usable_groups(kb, roster, K.PIONEER)]
    changes = []
    for path in m.paths:
        tail = [c for c in path if m.end_dist.get(c, 99) <= max_end_dist]
        if any(c in blocker_locs for c in tail):
            continue
        spots = [c for c in reversed(tail) if m.fits(c, "MELEE") and c not in used]
        if not spots:
            continue
        spot = max(spots, key=lambda c: (m.end_dist.get(c, 0), -abs(m.end_dist.get(c, 0) - 1)))
        gnames = [g.name for g, _ in cand if g.position in ("MELEE", "ALL")][:max_groups]
        if not gnames:
            break
        e = {"groups": gnames, "location": list(spot), "direction": m.face_upstream(spot) or "left"}
        plan.append(e)
        used.add(spot)
        blocker_locs.add(spot)
        changes.append({"location": list(spot), "groups": gnames})
    return out, changes
