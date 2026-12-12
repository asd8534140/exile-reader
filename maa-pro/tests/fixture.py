"""測試用的迷你 MAA 目錄（結構與 v6.23.3 相同，內容精簡）。"""
from __future__ import annotations

import json
from pathlib import Path


def _w(path: Path, obj) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=4), encoding="utf-8")


def tile(key: str, bt: int = 0, height: int = 0, **kw) -> dict:
    return {"tileKey": key, "buildableType": bt, "heightType": height, "isStart": key == "tile_start",
            "isEnd": key == "tile_end", **kw}


# 7x5 地圖：第 2 列是道路，左邊出怪、右邊藍門；第 1、3 列是高台
F = tile("tile_forbidden", 0, 1)
R = tile("tile_road", 1, 0)
H = tile("tile_wall", 2, 1)
S = tile("tile_start", 0, 0)
E = tile("tile_end", 0, 0)
FL = tile("tile_floor", 0, 0)
MAP = [
    [F, F, F, F, F, F, F],
    [F, H, H, H, H, H, F],
    [S, R, R, FL, R, R, E],
    [F, H, H, H, H, H, F],
    [F, F, F, F, F, F, F],
]

RECRUIT = {
    "theme": "Phantom",
    "priority": [
        {"name": "地面阻挡", "opers": [{"name": "山", "recruit_priority": 800}, {"name": "斑点"}]},
        {"name": "高台输出", "opers": [{"name": "能天使", "recruit_priority": 900, "skill": 3}]},
        {"name": "奶", "opers": [{"name": "闪灵", "recruit_priority": 700}]},
        {"name": "回费", "opers": [{"name": "桃金娘"}]},
        {"name": "地面单切", "opers": [{"name": "山"}]},
    ],
    "team_complete_condition": [{"groups": ["地面阻挡"], "threshold": 1}],
}
CHARS = {"chars": {
    "c1": {"name": "山", "position": "MELEE", "profession": "WARRIOR"},
    "c2": {"name": "斑点", "position": "MELEE", "profession": "TANK"},
    "c3": {"name": "能天使", "position": "RANGED", "profession": "SNIPER"},
    "c4": {"name": "闪灵", "position": "RANGED", "profession": "MEDIC"},
    "c5": {"name": "桃金娘", "position": "MELEE", "profession": "PIONEER"},
}}
STAGE = {
    "stage_name": "测试关",
    "replacement_home": [{"location": [5, 2], "direction": "left"}],
    "deploy_plan": [
        {"groups": ["地面阻挡"], "location": [5, 2], "direction": "left"},
        {"groups": ["高台输出"], "location": [4, 1], "direction": "down"},
        {"groups": ["奶"], "location": [3, 2], "direction": "left"},       # tile_floor：不可部署（缺陷）
        {"groups": ["处决者"], "location": [2, 2], "direction": "left"},    # 不存在的組（dead_entry）
    ],
}


def make(root: Path) -> Path:
    res = root / "resource"
    _w(res / "version.json", {"last_updated": "2026-12-02 07:13:25.000"})
    _w(res / "battle_data.json", CHARS)
    _w(res / "roguelike/Phantom/recruitment.json", RECRUIT)
    _w(res / "roguelike/Phantom/shopping.json",
       {"theme": "Phantom", "priority": [{"name": "金酒之杯"}, {"name": "锈蚀的铁锤"}, {"name": "《大静谧》"}]})
    _w(res / "roguelike/Phantom/encounter/default.json",
       {"theme": "Phantom", "stage": [{"name": "扎营", "option_num": 2, "choose": 1}]})
    _w(res / "roguelike/Phantom/autopilot/测试关.json", STAGE)
    _w(res / "Arknights-Tile-Pos/overview.json", {
        "k1": {"code": "ISW-NO", "filename": "t1.json", "levelId": "obt/roguelike/ro1/level_t1", "name": "测试关"},
        "k2": {"code": "ISW-NO", "filename": "t2.json", "levelId": "obt/roguelike/ro1/level_t2", "name": "无作业关"},
    })
    _w(res / "Arknights-Tile-Pos/t1.json", {"tiles": MAP})
    _w(res / "Arknights-Tile-Pos/t2.json", {"tiles": MAP})
    return root


def make_pack(root: Path, patches: list[dict], profiles: dict | None = None, stages: dict | None = None) -> Path:
    _w(root / "pack.json", {"name": "t", "version": "0.0.1", "theme": "Phantom",
                            "compat": {"maa_core": ">=6.23.3,<6.24.0"},
                            "profiles": profiles or {"all": {"patches": [p["id"] for p in patches]},
                                                     "baseline": {"patches": []}}})
    for p in patches:
        _w(root / "patches" / f"{p['id']}.json", p)
    for name, doc in (stages or {}).items():
        _w(root / "stages" / f"{name}.json", doc)
    (root / "patches").mkdir(parents=True, exist_ok=True)
    return root
