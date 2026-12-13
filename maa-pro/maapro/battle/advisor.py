"""即時戰術顧問：只讀 BattleState（＋關卡資料、遊戲資料），輸出排序過的動作。

優先順序（依 v0.5 消融：攔截 −25% 漏怪、救援 −38% 陣亡、技能時機 −1%）：
  1. intercept  漏怪攔截：未被阻擋的地面敵人接近藍門、前方路線無近戰 → 在其前方可部署近戰格部署最便宜的可用阻擋者
  2. rescue     殘血救援：阻擋中、血量低於門檻且無醫療覆蓋 → 撤退（返還費用，之後可再部署）
  3. deploy     費用分配與動態部署：依作業順序；指定幹員不可用時以同類可用卡替補；有攔截需求時保留費用
  4. skill      技能時機：射程內有敵人／被阻擋／醫療有傷員才開；技能啟動中或狀態未知絕不按（防止誤關持續技能）
  5. synergy    收藏品協同：替補與攔截候選同分時，優先收藏品效果涵蓋的分支／職業
不含任何固定陣容、座標或費用：卡片費用取自辨識（缺值時才查遊戲資料），格子取自關卡資料。
"""
from __future__ import annotations

import math
from dataclasses import asdict, dataclass, field
from typing import Any

from maapro.battle.state import BattleState, Card, Enemy, Unit
from maapro.tactics import kb as K

CLASS_OF = {"PIONEER": K.PIONEER, "WARRIOR": K.BLOCKER, "TANK": K.BLOCKER, "SPECIAL": K.SPECIAL,
            "SNIPER": K.RANGED, "CASTER": K.RANGED, "MEDIC": K.HEALER, "SUPPORT": K.SUPPORT}
PRIORITY = {"intercept": 1, "rescue": 2, "deploy": 3, "skill": 4, "wait": 9, "native": 0}


@dataclass
class Action:
    kind: str  # deploy / retreat / skill / wait / native
    oper: str = ""
    tile: tuple[int, int] | None = None
    direction: str = "right"
    reason: str = ""
    priority: int = 9
    detail: dict = field(default_factory=dict)
    id: int = 0

    def to_dict(self) -> dict[str, Any]:
        d = asdict(self)
        d["tile"] = list(self.tile) if self.tile else None
        return d

    @classmethod
    def from_dict(cls, d: dict) -> "Action":
        d = dict(d)
        if d.get("tile") is not None:
            d["tile"] = tuple(d["tile"])
        return cls(**{k: v for k, v in d.items() if k in cls.__dataclass_fields__})

    @property
    def hand(self) -> bool:
        """需要拖曳／點選地圖（一次只能做一個）。"""
        return self.kind in ("deploy", "retreat", "skill")


@dataclass
class Rules:
    intercept_tiles: float = 4.0
    reserve_tiles: float = 5.5  # 敵人在此距離內且路線無人擋 → 低優先部署須保留攔截費用
    plan_card_tiles: float = 2.0  # 作業內幹員只在敵人距藍門 ≤ 此值且無後備時才挪去攔截
    rescue_hp: float = 0.25  # 身後有其他阻擋者（撤退不會放怪）時的撤退門檻
    rescue_hp_alone: float = 0.1  # 身後沒有阻擋者時：撤退會直接放走被擋的敵人，撐到更低才撤
    medic_need_hp: float = 0.7
    min_conf: float = 0.6
    debounce: int = 2  # 敵人須連續出現幾幀才觸發攔截（抗誤偵測）
    synergy_cost_slack: int = 2


class Advisor:
    def __init__(self, gd, level=None, plan: list[dict] | None = None, *, elites: dict[str, int] | None = None,
                 skill_usage: dict[str, int] | None = None, relics: list[dict] | None = None, rules: Rules | None = None,
                 ranges: dict | None = None):
        self.gd, self.lv = gd, level
        self.plan = plan or []
        self.elites = dict(elites or {})
        for e in self.plan:
            self.elites.setdefault(e["oper"], e.get("elite", 2))
        self.skill_usage = skill_usage or {}
        self.rules = rules or Rules()
        self.ranges = ranges if ranges is not None else getattr(gd, "range_table", {})
        self._st: dict[str, Any] = {}
        self.seen: dict[int, int] = {}
        self.scopes = _relic_scopes(relics or [])
        self.routes = [r["cells"] for r in (level.routes if level else []) if len(r.get("cells", [])) >= 2]
        self.fly = [r.get("motion") == "FLY" for r in (level.routes if level else []) if len(r.get("cells", [])) >= 2]

    # ---- 資料查詢 -------------------------------------------------------------------------------
    def stats(self, name: str):
        if name not in self._st:
            self._st[name] = self.gd.oper(name, self.elites.get(name, 2)) if self.gd else None
        return self._st[name]

    def cost_of(self, c: Card) -> int | None:
        if c.cost is not None:
            return c.cost
        st = self.stats(c.name)
        return st.cost if st else None

    def cls_of(self, name: str) -> str:
        st = self.stats(name)
        return CLASS_OF.get(st.profession, "") if st else ""

    def blocks(self, name: str) -> bool:
        st = self.stats(name)
        return bool(st and st.block > 0 and st.position == "MELEE")

    def buildable(self, tile, melee: bool) -> bool:
        if not self.lv:
            return True
        x, y = tile
        if not (0 <= x < self.lv.width and 0 <= y < self.lv.height):
            return False
        return bool(self.lv.tiles[y][x]["buildableType"] & (1 if melee else 2))

    def cells(self, u: Unit) -> set:
        st = self.stats(u.name)
        if not st:
            return {tuple(u.tile)}
        rng = self.ranges.get(st.range_id) or K.DEFAULT_RANGE.get(st.profession, [(0, 0)])
        return {(u.tile[0] + dx, u.tile[1] + dy) for dx, dy in K.rotate(rng, u.direction)}

    def synergy(self, name: str) -> int:
        st = self.stats(name)
        if not st:
            return 0
        return sum(1 for sc in self.scopes if (st.sub if sc["field"] == "subProfessionId" else st.profession) in sc["ids"])

    def path_of(self, e: Enemy) -> tuple[list, float] | None:
        """敵人所在路線的前方格子與距藍門格數。路線由最近的路線格推定（辨識不需知道路線編號）。"""
        if e.route is not None and 0 <= e.route < len(self.routes):
            cand = [e.route]
        else:
            cand = [i for i in range(len(self.routes)) if self.fly[i] == e.flying] or list(range(len(self.routes)))
        best = None
        for i in cand:
            cells = self.routes[i]
            for j, c in enumerate(cells):
                d = math.hypot(c[0] - e.pos[0], c[1] - e.pos[1])
                # 移動方向一致的路線優先（同一格可能屬於多條路線）
                if j + 1 < len(cells) and (e.heading[0] or e.heading[1]):
                    nx, ny = cells[j + 1][0] - c[0], cells[j + 1][1] - c[1]
                    d += 0.3 * (1 - (nx * e.heading[0] + ny * e.heading[1]) / max(math.hypot(*e.heading), 1e-6))
                if best is None or d < best[0]:
                    best = (d, i, j)
        if best is None or best[0] > 1.5:
            return None
        _, i, j = best
        cells = self.routes[i]
        return cells[j + 1:], float(len(cells) - 1 - j)

    # ---- 決策 ---------------------------------------------------------------------------------
    def decide(self, s: BattleState, reserved: dict | None = None) -> list[Action]:
        """reserved：追蹤器回報、尚未確認的動作佔用（opers/tiles/cost），避免重複下指令。"""
        r = self.rules
        res = reserved or {}
        busy_opers, busy_tiles, held = set(res.get("opers", ())), set(res.get("tiles", ())), int(res.get("cost", 0))
        if s.phase not in ("running", "start") or s.conf < r.min_conf:
            return [Action("wait", reason="low_conf" if s.conf < r.min_conf else f"phase_{s.phase}", priority=9)]
        cost = (s.cost if s.cost is not None and s.cost_conf >= r.min_conf else None)
        cost_left = None if cost is None else cost - held
        units = {u.name: u for u in s.units}
        cards = [c for c in s.cards if c.available and not c.cooling and c.name not in units and c.name not in busy_opers
                 and c.conf >= r.min_conf]
        occupied = {tuple(u.tile) for u in s.units} | busy_tiles
        slots_left = s.deploy_left if s.deploy_left is not None else 99
        acts: list[Action] = []

        for e in s.enemies:
            self.seen[e.id] = self.seen.get(e.id, 0) + 1
        live = {e.id for e in s.enemies}
        self.seen = {k: v for k, v in self.seen.items() if k in live}

        # 1. 漏怪攔截
        threats = self._threats(s, units)
        reserve_need = 0
        for e, ahead, dist in threats:
            if dist > r.reserve_tiles:
                continue
            planned = {p["oper"] for p in self.plan}
            key = lambda c: ((self.cost_of(c) or 99) - r.synergy_cost_slack * min(self.synergy(c.name), 1),
                             self.cost_of(c) or 99)
            blockers = sorted((c for c in cards if self.blocks(c.name) and c.name not in planned), key=key)
            if not blockers and dist <= r.plan_card_tiles:
                blockers = sorted((c for c in cards if self.blocks(c.name)), key=key)
            if not blockers:
                acts.append(Action("wait", reason="intercept_no_card", priority=PRIORITY["intercept"], detail={"enemy": e.id}))
                continue
            if self.seen.get(e.id, 0) < r.debounce:
                continue
            # 作業本來就要放在這條路上的阻擋者 → 直接用它攔截（不打亂作業、不多花費用）
            ahead_set = set(ahead[:-1])
            hit = None
            for idx, pe in enumerate(self.plan):
                lo, hi = pe.get("condition", [0, 999999])
                t = tuple(pe["tile"])
                c = next((c for c in cards if c.name == pe["oper"]), None)
                if c and t in ahead_set and t not in occupied and self.blocks(c.name) and \
                        (s.kills is None or lo <= s.kills <= hi):
                    hit = (idx, pe, c)
                    break
            if hit and dist <= r.reserve_tiles:
                idx, pe, c = hit
                if cost_left is not None and (self.cost_of(c) or 99) <= cost_left and slots_left > 0:
                    acts.append(Action("deploy", c.name, tuple(pe["tile"]), pe.get("direction", "right"), "intercept_plan",
                                       PRIORITY["intercept"], {"enemy": e.id, "entry": idx, "cost": self.cost_of(c)}))
                    cost_left -= self.cost_of(c) or 0
                    occupied.add(tuple(pe["tile"]))
                    cards = [x for x in cards if x.name != c.name]
                    slots_left -= 1
                    continue
            reserve_need = max(reserve_need, self.cost_of(blockers[0]) or 0)
            if dist > r.intercept_tiles:
                continue
            tile = next((c for c in ahead[:-1] if tuple(c) not in occupied and self.buildable(c, True)), None)
            if tile is None:
                acts.append(Action("wait", reason="intercept_no_tile", priority=PRIORITY["intercept"], detail={"enemy": e.id}))
                continue
            pick = next((c for c in blockers if cost_left is not None and (self.cost_of(c) or 99) <= cost_left), None)
            if pick is None or slots_left <= 0:
                acts.append(Action("wait", reason="intercept_cost_short" if slots_left > 0 else "intercept_no_slot",
                                   priority=PRIORITY["intercept"], detail={"enemy": e.id, "cost": cost_left}))
                continue
            i = ahead.index(tile)
            prev = ahead[i - 1] if i > 0 else (round(e.pos[0]), round(e.pos[1]))
            acts.append(Action("deploy", pick.name, tuple(tile), _face(tile, prev), "intercept", PRIORITY["intercept"],
                               {"enemy": e.id, "dist": round(dist, 2), "cost": self.cost_of(pick)}))
            cost_left -= self.cost_of(pick) or 0
            occupied.add(tuple(tile))
            cards = [c for c in cards if c.name != pick.name]
            slots_left -= 1
            reserve_need = 0

        # 2. 殘血救援
        medics = [u for u in s.units if (st := self.stats(u.name)) and st.profession == "MEDIC"]
        for u in s.units:
            if u.name in busy_opers or u.hp_ratio is None or u.conf < r.min_conf or u.hp_ratio >= r.rescue_hp:
                continue
            engaged = (u.blocking or 0) > 0 or (u.blocking is None and self._enemy_near(s, u.tile, 0.8))
            if not engaged or any(tuple(u.tile) in self.cells(m) for m in medics if m.name != u.name):
                continue
            backed = self._backstop(s, u)
            if backed or u.hp_ratio < r.rescue_hp_alone:
                acts.append(Action("retreat", u.name, tuple(u.tile), u.direction, "rescue", PRIORITY["rescue"],
                                   {"hp": u.hp_ratio, "backstop": backed}))

        # 3. 費用分配與動態部署（依作業順序；買不起就等，與 MAA 原生一致；有攔截需求時保留費用）
        used_plan = set(units) | busy_opers
        for idx, e in enumerate(self.plan):
            lo, hi = e.get("condition", [0, 999999])
            if s.kills is not None and not lo <= s.kills <= hi:
                continue
            tile = tuple(e["tile"])
            if e["oper"] in used_plan or tile in occupied:
                continue
            card = next((c for c in cards if c.name == e["oper"]), None)
            sub = False
            if card is None:
                if s.card(e["oper"]) and s.card(e["oper"]).cooling:
                    continue  # 再部署冷卻中：先做後面的
                card = self._substitute(e, cards, tile)
                sub = card is not None
                if card is None:
                    continue
            c_cost = self.cost_of(card)
            if slots_left <= 0:
                acts.append(Action("wait", reason="deploy_no_slot", priority=PRIORITY["deploy"]))
                break
            if cost_left is None or c_cost is None or c_cost + reserve_need > cost_left:
                acts.append(Action("wait", reason="deploy_cost_short" if not reserve_need else "deploy_reserved",
                                   priority=PRIORITY["deploy"], detail={"oper": card.name, "need": c_cost,
                                                                        "have": cost_left, "reserve": reserve_need}))
                break
            acts.append(Action("deploy", card.name, tile, e.get("direction", "right"), "plan_sub" if sub else "plan",
                               PRIORITY["deploy"], {"entry": idx, "cost": c_cost}))
            break  # 一次一張：部署後等確認再決定下一張

        # 4. 技能時機（AUTO 技能由遊戲自動觸發，不處理）
        for u in s.units:
            if u.name in busy_opers or u.skill_ready is not True or u.skill_active is not False or u.conf < r.min_conf:
                continue
            st = self.stats(u.name)
            usage = self.skill_usage.get(u.name, 1)
            if usage not in (1, 2) or not st or not st.skills:
                continue
            sk = st.skills[-1]
            if sk.get("type") in ("AUTO", "PASSIVE") or not sk.get("sp_cost"):
                continue
            if self._want_skill(s, u, st):
                acts.append(Action("skill", u.name, tuple(u.tile), u.direction, "skill", PRIORITY["skill"]))

        acts.sort(key=lambda a: a.priority)
        return acts

    def _threats(self, s: BattleState, units: dict[str, Unit]) -> list[tuple[Enemy, list, float]]:
        out = []
        melee_tiles = {tuple(u.tile) for u in s.units if self.blocks(u.name) and (u.hp_ratio is None or u.hp_ratio > 0.1)}
        for e in s.enemies:
            if e.blocked or e.flying or e.conf < self.rules.min_conf:
                continue
            p = self.path_of(e)
            if not p:
                continue
            ahead, dist = p
            if e.dist_to_gate is not None:
                dist = e.dist_to_gate
            if any(tuple(c) in melee_tiles for c in ahead):
                continue
            out.append((e, [tuple(c) for c in ahead], dist))
        out.sort(key=lambda x: x[2])
        return out

    def _substitute(self, e: dict, cards: list[Card], tile) -> Card | None:
        want = self.cls_of(e["oper"])
        melee = (self.stats(e["oper"]).position == "MELEE") if self.stats(e["oper"]) else None
        planned = {p["oper"] for p in self.plan}
        cand = []
        for c in cards:
            st = self.stats(c.name)
            if not st or c.name in planned or self.cls_of(c.name) != want:
                continue
            if not self.buildable(tile, st.position == "MELEE") or (melee is not None and (st.position == "MELEE") != melee):
                continue
            cand.append(c)
        cand.sort(key=lambda c: (-self.synergy(c.name), self.cost_of(c) or 99))
        return cand[0] if cand else None

    def _backstop(self, s: BattleState, u: Unit) -> bool:
        """被 u 擋住的敵人，其前方路線上是否還有其他近戰阻擋者。"""
        mine = [e for e in s.enemies if math.hypot(e.pos[0] - u.tile[0], e.pos[1] - u.tile[1]) <= 0.8 and not e.flying]
        if not mine:
            return True
        others = {tuple(x.tile) for x in s.units if x.name != u.name and self.blocks(x.name)}
        for e in mine:
            p = self.path_of(e)
            if p is None or not any(tuple(c) in others for c in p[0]):
                return False
        return True

    def _enemy_near(self, s: BattleState, tile, radius: float) -> bool:
        return any(math.hypot(e.pos[0] - tile[0], e.pos[1] - tile[1]) <= radius for e in s.enemies)

    def _want_skill(self, s: BattleState, u: Unit, st) -> bool:
        cells = self.cells(u)
        if st.profession == "MEDIC":
            return any(x.hp_ratio is not None and x.hp_ratio < self.rules.medic_need_hp and tuple(x.tile) in cells
                       for x in s.units)
        if (u.blocking or 0) > 0:
            return True
        return any((round(e.pos[0]), round(e.pos[1])) in cells for e in s.enemies)


def _face(p, q) -> str:
    dx, dy = q[0] - p[0], q[1] - p[1]
    if abs(dx) >= abs(dy):
        return "right" if dx > 0 else "left"
    return "down" if dy > 0 else "up"


def _relic_scopes(relics: list[dict]) -> list[dict]:
    from maapro import synergy
    out = []
    for it in relics:
        sc = synergy.relic_scope(it)
        if sc:
            out.append(sc)
    return out
