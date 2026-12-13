"""合成的最小 ArknightsGameData（zh_CN/gamedata）結構，對應 tests/fixture.py 的 7x5 地圖。

不含任何真實遊戲資料：數值是為了讓測試可預期而編的。
地圖第 2 列（y=2）是道路：左邊 (0,2) 出怪、右邊 (6,2) 藍門。關卡 JSON 的 row 由下往上，y=2 ↔ row=2（H=5）。
"""
import json
from pathlib import Path

from tests import fixture

H = len(fixture.MAP)


def pos(x, y):
    return {"row": H - 1 - y, "col": x}


def _attrs(hp, atk, d, cost, block, interval=1.0, res=0.0):
    return {"maxHp": hp, "atk": atk, "def": d, "magicResistance": res, "cost": cost, "blockCnt": block,
            "baseAttackTime": interval, "attackSpeed": 100.0, "respawnTime": 30}


def char(name, prof, sub, position, attrs, range_id, skills=()):
    ph = {"rangeId": range_id, "attributesKeyFrames": [{"level": 1, "data": attrs}]}
    return {"name": name, "profession": prof, "subProfessionId": sub, "position": position,
            "phases": [ph, ph, ph], "skills": [{"skillId": s, "unlockCond": {"phase": "PHASE_0"}} for s in skills],
            "favorKeyFrames": [{"level": 0, "data": {"maxHp": 0, "atk": 0, "def": 0}},
                               {"level": 50, "data": {"maxHp": 100, "atk": 20, "def": 10}}]}


def enemy_db_entry(key, hp, atk=0, speed=1.0, motion="WALK", apply="MELEE", radius=-1.0, d=0):
    def v(x):
        return {"m_defined": True, "m_value": x}
    return {"Key": key, "Value": [{"level": 0, "enemyData": {
        "name": v(key), "attributes": {"maxHp": v(hp), "atk": v(atk), "def": v(d), "magicResistance": v(0.0),
                                       "moveSpeed": v(speed), "baseAttackTime": v(1.0), "blockCnt": v(1)},
        "motion": v(motion), "applyWay": v(apply), "rangeRadius": v(radius), "lifePointReduce": v(1),
        "levelType": v("NORMAL")}}]}


def spawn(key, route, count=1, interval=1.0, pre=0.0, **kw):
    a = {"actionType": "SPAWN", "key": key, "routeIndex": route, "count": count, "interval": interval,
         "preDelay": pre, "hiddenGroup": None, "randomSpawnGroupKey": None, "weight": 1}
    a.update(kw)
    return a


def level(waves, routes):
    tiles, idx, grid = [], {}, []
    for row in fixture.MAP:
        r = []
        for t in row:
            bt = {0: "NONE", 1: "MELEE", 2: "RANGED", 3: "ALL"}[t["buildableType"]]
            passable = "ALL" if t["tileKey"] in ("tile_road", "tile_start", "tile_end", "tile_floor") else "FLY_ONLY"
            k = (t["tileKey"], bt, passable)
            if k not in idx:
                idx[k] = len(tiles)
                tiles.append({"tileKey": t["tileKey"], "buildableType": bt, "passableMask": passable,
                              "heightType": "HIGHLAND" if t["heightType"] else "LOWLAND"})
            r.append(idx[k])
        grid.append(r)
    return {"options": {"characterLimit": 6, "initialCost": 99, "maxCost": 99, "costIncreaseTime": 1.0,
                        "moveMultiplier": 0.5},
            "levelId": None, "mapData": {"map": grid, "tiles": tiles},
            "routes": routes, "enemyDbRefs": [{"useDb": True, "id": k, "level": 0, "overwrittenData": None}
                                              for k in ("enemy_t", "enemy_fast", "enemy_archer", "enemy_statue")],
            "waves": waves}


def route(start, end, checkpoints=(), motion="WALK"):
    return {"motionMode": motion, "startPosition": pos(*start), "endPosition": pos(*end),
            "checkpoints": list(checkpoints)}


ROUTES = [
    route((0, 2), (6, 2)),
    route((0, 2), (6, 2), [{"type": "WAIT_FOR_SECONDS", "time": 5.0, "position": pos(0, 0)}]),
    None,  # 無效路線（E_NUM 位置）
    route((0, 2), (6, 2), [{"type": "WAIT_FOR_SECONDS", "time": 9999.0, "position": pos(0, 0)}]),
]
WAVES = [
    {"preDelay": 0.0, "postDelay": 0.0, "maxTimeWaitingForNextWave": -1.0, "fragments": [
        {"preDelay": 0.0, "actions": [
            spawn("enemy_t", 0, count=3, interval=2.0),
            spawn("enemy_t", 1, randomSpawnGroupKey="g", weight=1),
            spawn("enemy_fast", 1, randomSpawnGroupKey="g", weight=3),
            spawn("enemy_statue", 3, dontBlockWave=True),
            spawn("enemy_t", 2),  # 無效路線：忽略
        ]}]},
    {"preDelay": 1.0, "postDelay": 0.0, "maxTimeWaitingForNextWave": -1.0, "fragments": [
        {"preDelay": 0.0, "actions": [spawn("enemy_archer", 0)]}]},
]


def make(root: Path) -> Path:
    g = root / "zh_CN" / "gamedata"

    def w(rel, obj):
        p = g / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(obj, ensure_ascii=False), encoding="utf-8")

    w("excel/character_table.json", {
        "char_1": char("山", "WARRIOR", "fighter", "MELEE", _attrs(2000, 600, 200, 10, 2), "1-1", ["sk_atk"]),
        "char_2": char("能天使", "SNIPER", "fastshot", "RANGED", _attrs(1200, 400, 100, 12, 1), "3-1"),
        "char_3": char("闪灵", "MEDIC", "physician", "RANGED", _attrs(1500, 300, 120, 15, 1), "3-1"),
        "char_4": char("斑点", "TANK", "protector", "MELEE", _attrs(3000, 200, 400, 8, 3), "1-1"),
        "char_5": char("桃金娘", "PIONEER", "bearer", "MELEE", _attrs(1300, 300, 150, 6, 1), "1-1"),
        "token_1": char("山", "TOKEN", "", "MELEE", _attrs(1, 1, 1, 1, 0), "1-1"),
    })
    w("excel/skill_table.json", {"sk_atk": {"levels": [{"name": "强击", "skillType": "MANUAL", "duration": 10.0,
                                                       "rangeId": None,
                                                       "spData": {"spType": "INCREASE_WITH_TIME", "spCost": 5,
                                                                  "initSp": 5, "maxChargeTime": 1},
                                                       "blackboard": [{"key": "atk", "value": 1.0}]}]}})
    w("excel/range_table.json", {"1-1": {"grids": [{"row": 0, "col": 0}]},
                                 "3-1": {"grids": [{"row": r, "col": c} for r in (-1, 0, 1) for c in (0, 1, 2)]}})
    w("excel/roguelike_topic_table.json", {"details": {"rogue_1": {
        "stages": {"s1": {"name": "测试关", "levelId": "Obt/Roguelike/RO1/level_t1"},
                   "s2": {"name": "无作业关", "levelId": "Obt/Roguelike/RO1/level_t2"}},
        "items": {"r1": {"type": "RELIC", "name": "测试藏品", "usage": "攻击力+10%", "rarity": "NORMAL"},
                  "x1": {"type": "GOLD", "name": "源石锭"}},
        "relics": {"r1": {"buffs": [{"key": "char_attribute_mul"}]}}}}})
    (g / "excel" / "data_version.txt").write_text("fixture\n", encoding="utf-8")
    w("levels/enemydata/enemy_database.json", {"enemies": [
        enemy_db_entry("enemy_t", 1000),
        enemy_db_entry("enemy_fast", 500, speed=2.0),
        enemy_db_entry("enemy_archer", 800, atk=300, apply="RANGED", radius=2.0),
        enemy_db_entry("enemy_statue", 99999),
    ]})
    lv = level(WAVES, ROUTES)
    w("levels/obt/roguelike/ro1/level_t1.json", lv)
    w("levels/obt/roguelike/ro1/level_t2.json", lv)
    return root
