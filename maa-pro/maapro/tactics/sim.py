"""離線近似戰鬥模擬器：用 ArknightsGameData 的真實路線、波次、敵我數值，評估「部署方案＋局內策略」。

用途是**比較**方案（相對指標），不是精確重現遊戲。已建模：
- 費用：initialCost、每 costIncreaseTime 秒 +1、maxCost；部署數上限 characterLimit。
- MAA 原生部署行為：依 deploy_plan 順序，擊殺數窗口內、費用足夠、格子空著才部署（RoguelikeBattleTaskPlugin.cpp:360-440），
  每次拖放約 1.5 秒；陣亡後再部署時間到了會依同一條目重新部署。
- 移動：tiles/s = moveSpeed × moveMultiplier（關卡 options，常為 0.5；與 Stronghold-Protocol MOVE_SCALE 相同）。
- 阻擋：近戰格上阻擋數未滿的幹員攔下地面敵人（敵人佔用 blockCnt）；飛行敵人不可阻擋。
- 傷害：物理 max(atk−def, 5%atk)、法術 atk×(1−res/100) 下限 5%（PRTS 公式；Stronghold-Protocol attack/calculation.js 相同）。
- 仇恨：未被阻擋的遠程敵人攻擊半徑內**最後部署**的幹員；幹員優先打自己阻擋的、再打最接近藍門的。
- 治療：醫療攻擊改為治療射程內血量比例最低的友方。
- 技能：SP 自然回復/攻擊回復/受擊回復；啟動後套 blackboard 的 atk、attack_speed、def（>0）、heal_scale，持續 duration；
  瞬發技能（duration≤0）下一次攻擊乘 atk_scale。天賦、模組、特性、收藏品、敵人技能**未建模**。
- 隨機出怪：weight<1 的行動以固定種子抽樣，多種子平均。
"""
from __future__ import annotations

import math
import random
from dataclasses import dataclass, field
from typing import Any

from maapro.gamedata import EnemyStats, GameData, Level, OperStats
from maapro.tactics import kb as K

DT = 0.2
# 分支預設的同時攻擊目標數（-1＝阻擋數）與濺射半徑（格）：PRTS 各分支特性
MULTI = {"centurion": -1, "reaper": 99, "chain": 3, "bard": 0}
SPLASH = {"splashcaster": 1.1, "bombarder": 1.0, "artilleryman": 1.0, "blastcaster": 1.1, "stalker": 0.0}
DEPLOY_DELAY = 1.5
ATTACK_PAUSE = 0.35  # 未被阻擋的遠程敵人每次攻擊停步秒數（Stronghold-Protocol constants.js 同值）
MIN_RATIO = 0.05


@dataclass
class Op:
    st: OperStats
    entry: int
    tile: tuple[int, int]
    direction: str
    cells: set
    hp: float
    seq: int
    skill: dict | None
    usage: int = 1
    sp: float = 0.0
    active_until: float = -1.0
    burst: float = 1.0
    cd: float = 0.0
    blocking: list = field(default_factory=list)
    alive: bool = True

    @property
    def melee_tile(self) -> bool:
        return self.st.block > 0


@dataclass
class Foe:
    st: EnemyStats
    cells: list
    s: float = 0.0
    hp: float = 0.0
    blocked_by: Op | None = None
    cd: float = 0.0
    alive: bool = True
    waits: dict = field(default_factory=dict)
    jumps: set = field(default_factory=set)
    wait_left: float = 0.0
    waited: set = field(default_factory=set)
    blocks: bool = True

    @property
    def cell(self) -> tuple[int, int]:
        return self.cells[min(int(self.s + 0.5), len(self.cells) - 1)]

    @property
    def remaining(self) -> float:
        return len(self.cells) - 1 - self.s


def phys(atk: float, d: float) -> float:
    return max(atk - d, MIN_RATIO * atk)


def arts(atk: float, res: float) -> float:
    return max(atk * (1 - min(res, 100.0) / 100.0), MIN_RATIO * atk)


class Battle:
    def __init__(self, level: Level, gd: GameData, plan: list[dict], *, seed: int = 0, policy: "Policy | None" = None,
                 skill_usage: dict[str, int] | None = None, ranges: dict | None = None, limit_bonus: int = 0,
                 power: float = 1.0, sp_cap: bool = False):
        self.lv, self.gd = level, gd
        self.sp_cap = sp_cap  # v0.6：SP 上限＝技能消耗（遊戲行為）；預設關閉以保留 v0.5 數據可重現
        self.plan = plan  # [{"oper", "elite", "tile", "direction", "condition"}]
        self.policy = policy or Policy()
        self.skill_usage = skill_usage or {}
        self.ranges = ranges or gd.range_table
        self.rng = random.Random(seed)
        o = level.options
        self.dp = float(o.get("initialCost", 10))
        self.dp_max = float(o.get("maxCost", 99))
        self.dp_rate = 1.0 / max(float(o.get("costIncreaseTime", 1.0)), 0.01)
        self.power = power  # 全域戰力係數：補償未建模的天賦/模組/潛能（離線校準，見 docs/V0.5.md）
        self.limit = (int(o.get("characterLimit", 8)) or 8) + limit_bonus
        self.move_mul = float(o.get("moveMultiplier", 0.5)) or 0.5
        self.t = 0.0
        self.ops: list[Op] = []
        self.foes: list[Foe] = []
        self.kills = 0
        self.leaks = 0
        self.life_lost = 0
        self.deaths = 0
        self.busy_until = 0.0
        self.respawn: dict[str, float] = {}
        self.seq = 0
        self.events: list[tuple] = []
        valid = [i for i, r in enumerate(level.routes) if len(r.get("cells", [])) >= 2]
        chosen = [s for s in level.spawns if s.route in valid and (s.weight >= 1 or self.rng.random() < s.weight)]
        self.by_wave: dict[int, list] = {}
        for s in chosen:
            self.by_wave.setdefault(s.wave, []).append(s)
        for v in self.by_wave.values():
            v.sort(key=lambda s: s.offset)
        self.waves = level.waves or [{"pre": 0.0, "post": 0.0, "max_wait": -1.0}]
        self.wave = -1
        self.wave_start = 0.0
        self.wave_spawned = 0.0  # 本波最後一隻出現的時間
        self.next_wave_at = self.waves[0]["pre"] if self.waves else 0.0
        self.pending: list = []
        self.total = len(chosen)
        self.stats_cache: dict[tuple, OperStats | None] = {}

    # ---- 部署 ---------------------------------------------------------------------------------
    def stats(self, name: str, elite: int) -> OperStats | None:
        k = (name, elite)
        if k not in self.stats_cache:
            self.stats_cache[k] = self.gd.oper(name, elite)
        return self.stats_cache[k]

    def occupied(self, tile) -> bool:
        return any(o.alive and o.tile == tile for o in self.ops)

    def deployed(self, name: str) -> bool:
        return any(o.alive and o.st.name == name for o in self.ops)

    def can_deploy(self, name: str, elite: int, tile) -> OperStats | None:
        st = self.stats(name, elite)
        if st is None or self.t < self.busy_until or self.deployed(name) or self.occupied(tile):
            return None
        if self.respawn.get(name, -1) > self.t or st.cost > self.dp:
            return None
        if sum(o.alive for o in self.ops) >= self.limit:
            return None
        bt = self.lv.tiles[tile[1]][tile[0]]["buildableType"] if self.inside(tile) else 0
        need = 1 if st.position == "MELEE" else 2
        if not bt & need:
            return None
        return st

    def inside(self, p) -> bool:
        return 0 <= p[0] < self.lv.width and 0 <= p[1] < self.lv.height

    def deploy(self, st: OperStats, tile, direction: str, entry: int = -1) -> Op:
        rng = self.ranges.get(st.range_id) or K.DEFAULT_RANGE.get(st.profession, [(0, 0)])
        cells = {(tile[0] + dx, tile[1] + dy) for dx, dy in K.rotate(rng, direction)}
        sk = None
        usage = self.skill_usage.get(st.name, 1)
        if st.skills:
            sk = st.skills[-1]
        self.seq += 1
        op = Op(st, entry, tile, direction, cells, st.hp, self.seq, sk, usage, float(sk["init_sp"]) if sk else 0.0)
        self.dp -= st.cost
        self.busy_until = self.t + DEPLOY_DELAY
        self.ops.append(op)
        self.events.append((round(self.t, 1), "deploy", st.name, tile))
        return op

    def retreat(self, op: Op) -> None:
        if not op.alive:
            return
        op.alive = False
        for f in op.blocking:
            f.blocked_by = None
        op.blocking.clear()
        self.dp = min(self.dp_max, self.dp + op.st.cost // 2)
        self.respawn[op.st.name] = self.t + op.st.respawn
        self.events.append((round(self.t, 1), "retreat", op.st.name))

    # ---- 主迴圈 -------------------------------------------------------------------------------
    def _waves(self) -> None:
        """波次：本波出完且（清場或等待逾時 max_wait）後，postDelay＋下一波 preDelay 再開下一波。"""
        if self.wave >= 0 and not self.pending and self.next_wave_at is None:
            w = self.waves[self.wave]
            cleared = not any(f.alive and f.blocks for f in self.foes)
            timeout = w["max_wait"] >= 0 and self.t - self.wave_spawned >= w["max_wait"]
            if cleared or timeout:
                nxt = self.wave + 1
                pre = self.waves[nxt]["pre"] if nxt < len(self.waves) else 0.0
                self.next_wave_at = self.t + w["post"] + pre
        if self.next_wave_at is not None and self.t >= self.next_wave_at and self.wave + 1 < len(self.waves):
            self.wave += 1
            self.wave_start = self.t
            self.next_wave_at = None
            self.pending = list(self.by_wave.get(self.wave, []))
        while self.pending and self.wave_start + self.pending[0].offset <= self.t:
            s = self.pending.pop(0)
            st = self.lv.enemies[s.enemy]
            r = self.lv.routes[s.route]
            self.foes.append(Foe(st, r["cells"], 0.0, st.hp, waits=r.get("waits", {}), jumps=set(r.get("jumps", [])),
                                 blocks=s.blocks))
            self.wave_spawned = self.t

    def finished(self) -> bool:
        return self.wave + 1 >= len(self.waves) and not self.pending and \
            not any(f.alive and f.blocks for f in self.foes)

    def run(self, cap: float = 900.0) -> dict[str, Any]:
        while self.t < cap:
            self.step()
            if self.finished():
                break
        unresolved = sum(1 for f in self.foes if f.alive)  # 結束時仍在場（待命/不阻擋波次）：不算漏怪
        return {"unresolved": unresolved, "leaks": self.leaks, "life_lost": self.life_lost, "kills": self.kills, "total": self.total,
                "deaths": self.deaths, "time": round(self.t, 1), "deployed": len(self.ops)}

    def step(self) -> None:
        self.dp = min(self.dp_max, self.dp + self.dp_rate * DT)
        self._waves()
        self.policy.tick(self)
        self._foes()
        self._ops()
        self.t += DT

    def _foes(self) -> None:
        for f in self.foes:
            if not f.alive:
                continue
            if f.blocked_by is not None and not f.blocked_by.alive:
                f.blocked_by = None
            f.cd -= DT
            if f.blocked_by is not None:
                if f.cd <= 0 and f.st.atk > 0:
                    self._hit_op(f.blocked_by, f.st.atk)
                    f.cd = f.st.interval
                continue
            if f.st.apply_way == "RANGED" and f.st.range_radius > 0 and f.st.atk > 0 and f.cd <= 0:
                tgt = self._ranged_target(f)
                if tgt is not None:
                    self._hit_op(tgt, f.st.atk)
                    f.cd = f.st.interval
                    f.wait_left = max(f.wait_left, ATTACK_PAUSE)  # 只在攻擊動作期間停步
            if f.wait_left > 0:
                f.wait_left -= DT
                continue
            i0 = int(f.s)
            if i0 in f.waits and i0 not in f.waited:
                f.waited.add(i0)
                f.wait_left = f.waits[i0]
                continue
            f.s += f.st.speed * self.move_mul * DT
            if int(f.s) + 1 in f.jumps:  # 傳送：直接到出口
                f.s = float(int(f.s) + 1)
            if f.s >= len(f.cells) - 1:
                f.alive = False
                self.leaks += 1
                self.life_lost += f.st.life_reduce
                self.events.append((round(self.t, 1), "leak", f.st.name))
                continue
            if f.st.motion != "FLY":
                c = f.cell
                for o in self.ops:
                    if o.alive and o.tile == c and o.melee_tile and \
                            sum(b.st.weight for b in o.blocking if b.alive) + f.st.weight <= o.st.block:
                        f.blocked_by = o
                        o.blocking.append(f)
                        break

    def _ranged_target(self, f: Foe) -> Op | None:
        fx, fy = f.cell
        best = None
        for o in self.ops:
            if o.alive and math.hypot(o.tile[0] - fx, o.tile[1] - fy) <= f.st.range_radius + 0.25:
                if best is None or o.seq > best.seq:
                    best = o
        return best

    def _hit_op(self, o: Op, atk: float) -> None:
        o.hp -= phys(atk, self._mod(o, "def", o.st.defense)) / self.power
        if o.skill and o.skill["sp_type"] == "INCREASE_WHEN_TAKEN_DAMAGE" and o.active_until < self.t:
            o.sp += 1
            self._cap(o)
        if o.hp <= 0 and o.alive:
            o.alive = False
            self.deaths += 1
            for b in o.blocking:
                b.blocked_by = None
            o.blocking.clear()
            self.respawn[o.st.name] = self.t + o.st.respawn
            self.events.append((round(self.t, 1), "death", o.st.name))

    def _mod(self, o: Op, key: str, base: float) -> float:
        if o.skill and o.active_until >= self.t:
            v = o.skill["bb"].get(key)
            if isinstance(v, (int, float)) and (key != "def" or v > 0):
                return base * (1 + v)
        return base

    def skill_ready(self, o: Op) -> bool:
        return bool(o.skill) and o.alive and o.active_until < self.t and o.skill["sp_cost"] > 0 and \
            o.sp >= o.skill["sp_cost"] and o.skill["type"] != "PASSIVE"

    def fire(self, o: Op) -> None:
        sk = o.skill
        o.sp -= sk["sp_cost"]
        if sk["duration"] and sk["duration"] > 0:
            o.active_until = self.t + sk["duration"]
        else:
            o.burst = float(sk["bb"].get("atk_scale") or 1.0)
        self.events.append((round(self.t, 1), "skill", o.st.name))

    def targets(self, o: Op) -> list[Foe]:
        return [f for f in self.foes if f.alive and f.cell in o.cells]

    def _ops(self) -> None:
        for o in self.ops:
            if not o.alive:
                continue
            if o.skill and o.skill["sp_type"] == "INCREASE_WITH_TIME" and o.active_until < self.t:
                o.sp += DT
            self._cap(o)
            o.cd -= DT
            if o.cd > 0:
                continue
            interval = o.st.interval
            if o.skill and o.active_until >= self.t:
                asp = o.skill["bb"].get("attack_speed")
                if isinstance(asp, (int, float)):
                    interval = interval * 100.0 / max(100.0 + asp, 10.0)
            if o.st.profession == "MEDIC":
                hurt = [x for x in self.ops if x.alive and x.tile in o.cells and x.hp < x.st.hp]
                if not hurt:
                    continue
                x = min(hurt, key=lambda x: x.hp / x.st.hp)
                x.hp = min(x.st.hp, x.hp + self._mod(o, "heal_scale", self._mod(o, "atk", o.st.atk)) * self.power)
                o.cd = interval
                self._sp_on_attack(o)
                continue
            fs = self.targets(o)
            if not fs:
                continue
            mine = [f for f in fs if f.blocked_by is o]
            order = mine + sorted((f for f in fs if f.blocked_by is not o), key=lambda f: f.remaining)
            n = self._n_targets(o)
            hit = order[:n]
            if SPLASH.get(o.st.sub):
                c0 = hit[0].cell
                hit += [f for f in self.foes if f.alive and f not in hit and
                        math.hypot(f.cell[0] - c0[0], f.cell[1] - c0[1]) <= SPLASH[o.st.sub]]
            atk = self._mod(o, "atk", o.st.atk) * o.burst * self.power
            o.burst = 1.0
            for f in hit:
                f.hp -= arts(atk, f.st.res) if o.st.arts else phys(atk, f.st.defense)
                if f.hp <= 0 and f.alive:
                    f.alive = False
                    self.kills += 1
                    if f.blocked_by is not None:
                        f.blocked_by.blocking = [b for b in f.blocked_by.blocking if b is not f]
            o.cd = interval
            self._sp_on_attack(o)

    def _n_targets(self, o: Op) -> int:
        n = MULTI.get(o.st.sub, 1)
        if n == -1:
            n = max(o.st.block, 1)
        if o.skill and o.active_until >= self.t:
            for k in ("attack@max_target", "max_target", "attack@times"):
                v = o.skill["bb"].get(k)
                if isinstance(v, (int, float)) and v > n:
                    n = int(v)
        return max(n, 1)

    def _sp_on_attack(self, o: Op) -> None:
        if o.skill and o.skill["sp_type"] == "INCREASE_WHEN_ATTACK" and o.active_until < self.t:
            o.sp += 1
            self._cap(o)

    def _cap(self, o: Op) -> None:
        if self.sp_cap and o.skill and o.skill["sp_cost"] > 0:
            o.sp = min(o.sp, float(o.skill["sp_cost"]))


# ---- 局內策略 -------------------------------------------------------------------------------------
class Policy:
    """MAA 原生行為：依 deploy_plan 順序部署；技能 skill_usage=1 好了就用（AUTO 技能一律自動）。"""
    name = "native"

    def tick(self, b: Battle) -> None:
        self.deploy(b)
        for o in b.ops:
            if b.skill_ready(o) and (o.skill["type"] == "AUTO" or o.usage in (1, 2)) and self.want_skill(b, o):
                b.fire(o)

    def want_skill(self, b: Battle, o: Op) -> bool:
        return True

    def deploy(self, b: Battle) -> None:
        if b.t < b.busy_until:
            return
        for i, e in enumerate(b.plan):
            lo, hi = e.get("condition", [0, 999999])
            if not lo <= b.kills <= hi:
                continue
            st = b.can_deploy(e["oper"], e.get("elite", 2), tuple(e["tile"]))
            if st:
                b.deploy(st, tuple(e["tile"]), e.get("direction", "right"), i)
                return
            st = b.stats(e["oper"], e.get("elite", 2))
            if st and not b.deployed(e["oper"]) and b.respawn.get(e["oper"], -1) <= b.t and \
                    not b.occupied(tuple(e["tile"])) and st.cost > b.dp:
                return  # MAA：買不起就等費用，不跳過（RoguelikeBattleTaskPlugin）


class SmartPolicy(Policy):
    """局內動態決策原型（需要額外辨識，見 docs/V0.5.md）：
    - 技能時機：手動技能只在射程內有敵人（或被阻擋）時開。
    - 殘血救援：阻擋中的幹員血量 < rescue_hp 且無醫療覆蓋 → 撤退（返還一半費用，之後依計畫再部署）。
    - 漏怪攔截：敵人前方路線上已無阻擋者且剩餘距離 < intercept_tiles → 在其前方可部署的近戰格部署後備近戰。
    """
    name = "smart"

    def __init__(self, reserves: list[dict] | None = None, rescue_hp: float = 0.25, intercept_tiles: float = 4.0):
        self.reserves = reserves or []
        self.rescue_hp, self.intercept_tiles = rescue_hp, intercept_tiles

    def want_skill(self, b: Battle, o: Op) -> bool:
        if o.skill["type"] == "AUTO":
            return True
        if o.st.profession == "MEDIC":
            return any(x.alive and x.tile in o.cells and x.hp < 0.7 * x.st.hp for x in b.ops)
        return bool(b.targets(o)) or bool(o.blocking)

    def tick(self, b: Battle) -> None:
        super().tick(b)
        for o in b.ops:
            if o.alive and o.blocking and o.hp < self.rescue_hp * o.st.hp and \
                    not any(m.alive and m.st.profession == "MEDIC" and o.tile in m.cells for m in b.ops):
                b.retreat(o)
        self.intercept(b)

    def intercept(self, b: Battle) -> None:
        if b.t < b.busy_until:
            return
        for f in sorted((f for f in b.foes if f.alive and f.blocked_by is None and f.st.motion != "FLY"),
                        key=lambda f: f.remaining):
            if f.remaining > self.intercept_tiles:
                return
            ahead = f.cells[int(f.s + 1):]
            if any(o.alive and o.melee_tile and o.tile in ahead for o in b.ops):
                continue
            for r in self.reserves:
                for c in ahead[:-1]:
                    st = b.can_deploy(r["oper"], r.get("elite", 2), c)
                    if st and st.block > 0:
                        nxt = ahead[ahead.index(c) - 1] if ahead.index(c) > 0 else f.cell
                        b.deploy(st, c, _face(c, nxt))
                        return


def _face(p, q) -> str:
    dx, dy = q[0] - p[0], q[1] - p[1]
    if abs(dx) >= abs(dy):
        return "right" if dx > 0 else "left"
    return "down" if dy > 0 else "up"


# ---- MAA 作業 → 模擬計畫 ------------------------------------------------------------------------
def plan_from_doc(doc: dict, kb: K.KB, roster: K.Roster, gd: GameData,
                  tiles: list[list[dict]] | None = None) -> tuple[list[dict], list[dict]]:
    """deploy_plan 每條取第一個「組內有擁有、且尚未被前面條目用掉」的幹員（近似 MaaCore 依組內順序選人）。
    回傳 (plan, reserves)：reserves 是計畫沒用到的近戰/先鋒代表，供攔截策略使用。"""
    groups = {g.name: g for g in kb.groups}
    used: set[str] = set()
    plan = []

    def bt_ok(position: str, loc) -> bool:
        if tiles is None:
            return True
        x, y = loc
        if not (0 <= y < len(tiles) and 0 <= x < len(tiles[0])):
            return False
        return bool(tiles[y][x]["buildableType"] & (1 if position == "MELEE" else 2))
    for e in doc.get("deploy_plan", []):
        pick = None
        for gname in e.get("groups", []):
            g = groups.get(gname)
            if not g:
                continue
            for m in g.members:
                o = gd.oper(m, roster.elite_of(m)) if roster.owns(m) and m not in used else None
                if o and bt_ok(o.position, e["location"]):
                    pick = m
                    break
            if pick:
                break
        if not pick:
            continue
        used.add(pick)
        plan.append({"oper": pick, "elite": roster.elite_of(pick), "tile": tuple(e["location"]),
                     "direction": e.get("direction", "right"), "condition": e.get("condition", [0, 999999])})
    reserves = []
    for g in kb.groups:
        if g.cls in (K.BLOCKER, K.PIONEER):
            for m in g.members:
                if roster.owns(m) and m not in used and gd.by_name.get(m):
                    reserves.append({"oper": m, "elite": roster.elite_of(m)})
                    used.add(m)
                    break
    reserves.sort(key=lambda r: (gd.oper(r["oper"], r["elite"]) or OperStats("", "", "", "", "", 0, 0, 0, 0, 0, 99, 0, 1, 0, "", False)).cost)
    return plan, reserves[:4]


def simulate(level: Level, gd: GameData, plan: list[dict], *, seeds: int = 2, policy_factory=Policy,
             **kw) -> dict[str, float]:
    agg: dict[str, float] = {}
    for s in range(seeds):
        r = Battle(level, gd, plan, seed=s, policy=policy_factory(), **kw).run()
        for k, v in r.items():
            agg[k] = agg.get(k, 0.0) + v / seeds
    agg["clean"] = 1.0 if agg.get("leaks", 0) < 0.5 else 0.0
    return {k: round(v, 3) for k, v in agg.items()}
