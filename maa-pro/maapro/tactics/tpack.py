"""把戰術引擎的決策轉成 maapro schema-2 策略包（MAA 原生格式），沿用既有 build/install/rollback 管線。

- tactics_new：官方沒有作業的關卡 → 引擎依幹員盒產生的作業（create_from，官方已有則略過）。
- tactics_adapt：官方已有作業的關卡 → adapt_native 只在「組內無任何擁有幹員」的條目後追加替代組（set_entry）。
- tactics_skill：rules.skill_overrides → recruitment set_oper（技能用法）。
全部 deployable=false：未經實戰驗證一律為候選，只能 --allow-candidate 做 A/B。
"""
from __future__ import annotations

import json
from pathlib import Path
from typing import Any

import re

from maapro import __version__, jsonio, maares, validate
from maapro.tactics import kb as K
from maapro.tactics.engine import Planner, Priors, adapt_native, add_backstops, merged_rules, skill_ops

COMPAT = {"maa_core": ">=6.23.3,<6.24.0", "resource_last_updated_min": "2026-12-02 07:13:25.000"}


def load_kb(maa: maares.MaaTree, theme: str) -> tuple[K.KB, dict]:
    bd = json.loads(maa.official_path("battle_data.json")[0].read_text(encoding="utf-8"))
    kb = K.KB.from_battle_data(bd)
    rec = maa.load_official(maares.rel_recruitment(theme))[0]
    kb.load_groups(rec)
    return kb, rec


def generate(maa: maares.MaaTree, theme: str, roster: K.Roster, rules: dict | None = None,
             priors: dict | None = None, stages: list[str] | None = None, gamedata=None) -> dict[str, Any]:
    """回傳 {"pack": pack.json, "patches": {id: patch}, "stages": {檔名: doc}, "report": [...]}。
    gamedata：maapro.gamedata.GameData（可選）→ 引擎用真實路線/波次（v0.5），並產生 tactics_backstop 設定檔。"""
    rules = rules or {}
    kb, rec = load_kb(maa, theme)
    planner = Planner(kb, roster, Priors(priors), rules)
    official = maa.autopilot_files(theme)
    rgroups = {g["name"] for g in rec.get("priority", [])}
    positions = validate.group_positions(rec, maa.chars_by_name())
    names = stages or maa.theme_stage_names(theme)
    patches: dict[str, dict] = {}
    files: dict[str, dict] = {}
    report = []
    new_ids, adapt_ids, back_ids = [], [], []
    stage_levels = gamedata.stage_levels(theme) if gamedata else {}
    for stage in names:
        maps = maa.stage_maps(theme, stage)
        if not maps:
            continue
        tiles = maps[0]["tiles"]
        level = gamedata.level(stage_levels[stage]) if stage in stage_levels else None
        if level is not None and ((level.height, level.width) != (len(tiles), len(tiles[0])) or not level.spawns):
            level = None
        r = merged_rules(rules, stage)
        if stage in official and level is not None and r.get("prefer_native", True) is not False:
            bdoc = maa.load_official(official[stage])[0]
            _, bch = add_backstops(kb, roster, bdoc, tiles, level)
            if bch:
                bad_ops = _defect_ops(bdoc, official[stage], rgroups, maps, positions)
                pid = f"TB{len(back_ids) + 1:03d}"
                patches[pid] = {"id": pid, "version": 1, "target": "autopilot", "stage": stage, "status": "candidate",
                                "kind": "backstop", "risk": "low", "evidence_level": "research_hypothesis",
                                "rationale": "路線靠藍門段（≤3 格）沒有阻擋條目：在作業最後追加後備阻擋（戰前近似局內漏怪攔截；"
                                             "離線模擬漏怪 −5%，見 docs/V0.5.md）。",
                                "evidence": [f"{c['location']}" for c in bch],
                                "ops": bad_ops + [{"op": "insert_entry", "entry": {"groups": c["groups"],
                                                   "location": c["location"],
                                                   "direction": _dir_of(bdoc, c, tiles, level)}} for c in bch]}
                back_ids.append(pid)
        if stage in official and r.get("prefer_native", True) is not False:
            doc = maa.load_official(official[stage])[0]
            _, changes = adapt_native(kb, roster, doc, tiles)
            if not changes:
                continue
            pid = f"TA{len(adapt_ids) + 1:03d}"
            ops = []
            for c in changes:
                e = doc["deploy_plan"][c["index"]]
                ops.append({"op": "set_entry", "match": {"location": e["location"], "groups": e["groups"]},
                            "all": True, "fields": {"groups": e["groups"] + c["added"]}})
            # 官方檔原有的硬錯誤條目（不可部署地塊／位置不符，同 v0.3 F 補丁的 static_verified 修正）：
            # 只要本補丁碰到該檔，建置驗證就會擋下，所以一併移除（BattleHelper.cpp:516 這些條目本來就永不成功）
            bad = set()
            for i in validate.autopilot(doc, official[stage], groups=rgroups, maps=maps, positions=positions):
                mm = re.search(r"deploy_plan\[(\d+)\]", i.where)
                if i.level == "error" and mm and i.code in ("unbuildable", "position_mismatch"):
                    bad.add(int(mm.group(1)))
            for c in changes:
                if c["index"] in bad:
                    ops = [o for o in ops if o["match"]["location"] != c["location"]]
            for bi in sorted(bad):
                e = doc["deploy_plan"][bi]
                ops.append({"op": "remove_entry", "match": {"location": e["location"], "groups": e["groups"]},
                            "all": True})
            ops = [o for i, o in enumerate(ops) if o not in ops[:i]]
            if not any(o["op"] == "set_entry" for o in ops):
                continue
            patches[pid] = {"id": pid, "version": 1, "target": "autopilot", "stage": stage, "status": "candidate",
                            "kind": "roster_substitute", "risk": "low", "evidence_level": "research_hypothesis",
                            "rationale": "幹員盒中原條目所有組都沒有擁有幹員，追加同類別、地塊相容且有擁有幹員的組（只追加不刪除）。",
                            "evidence": [f"{c['location']} {c['class']} +{c['added']}" for c in changes],
                            "ops": ops}
            adapt_ids.append(pid)
            report.append({"stage": stage, "mode": "adapt", "patch": pid, "changes": len(changes)})
            continue
        try:
            res = planner.plan(stage, tiles, level=level)
        except (IndexError, KeyError, ValueError) as e:  # 無路徑的特殊地圖等
            report.append({"stage": stage, "mode": "skip", "reason": repr(e)})
            continue
        if not res["doc"]["deploy_plan"]:
            report.append({"stage": stage, "mode": "skip", "reason": "無可部署條目"})
            continue
        pid = f"TN{len(new_ids) + 1:03d}"
        fname = f"stages/{stage}.json"
        files[fname] = res["doc"]
        override = stage in official
        patches[pid] = {"id": pid, "version": 1, "target": "autopilot", "stage": stage, "status": "candidate",
                        "kind": "tactics_engine_plan", "risk": "medium", "evidence_level": "map_heuristic",
                        "rationale": f"戰術引擎（評分＋集束搜尋，幹員盒 {res['roster']}）產生；"
                                     + ("規則指定 prefer_native=false，取代官方作業。" if override else "官方沒有此關作業。"),
                        "evidence": [f"score={res['score']}"], "create_from": fname,
                        "on_official_exists": "override" if override else "skip", "ops": [],
                        "explain": res["explain"]}
        new_ids.append(pid)
        report.append({"stage": stage, "mode": "override" if override else "new", "patch": pid,
                       "entries": len(res["doc"]["deploy_plan"])})
    sk = skill_ops(rules, rec)
    skill_ids = []
    if sk:
        patches["TS001"] = {"id": "TS001", "version": 1, "target": "recruitment", "status": "candidate",
                            "kind": "skill_usage", "risk": "low", "evidence_level": "research_hypothesis",
                            "rationale": "rules.skill_overrides（盤後分析或人工指定）", "ops": sk}
        skill_ids = ["TS001"]
    profiles = {
        "baseline": {"description": "純原版（A/B 對照組）", "deployable": True, "patches": []},
        "tactics_new": {"description": "引擎作業：只補官方沒有的關卡", "deployable": False, "patches": new_ids},
        "tactics_adapt": {"description": "幹員盒替代：只在官方作業後追加可用組", "deployable": False,
                          "patches": adapt_ids},
        "tactics_all": {"description": "new + adapt + skill", "deployable": False,
                        "patches": new_ids + adapt_ids + skill_ids},
    }
    if back_ids:
        profiles["tactics_backstop"] = {"description": "官方作業＋路線尾端後備阻擋（需 ArknightsGameData）",
                                        "deployable": False, "patches": back_ids}
    if skill_ids:
        profiles["tactics_skill"] = {"description": "只改技能用法", "deployable": False, "patches": skill_ids}
    pack = {"name": f"maapro-tactics-{theme.lower()}", "version": __version__, "schema": 2, "theme": theme,
            "description": "MAA Pro 戰術引擎依幹員盒產生的候選策略包（maapro tactics pack）。",
            "compat": COMPAT, "profiles": profiles}
    return {"pack": pack, "patches": patches, "stages": files, "report": report}


def _defect_ops(doc: dict, rel: str, rgroups: set, maps: list, positions: dict) -> list[dict]:
    bad = set()
    for i in validate.autopilot(doc, rel, groups=rgroups, maps=maps, positions=positions):
        mm = re.search(r"deploy_plan\[(\d+)\]", i.where)
        if i.level == "error" and mm and i.code in ("unbuildable", "position_mismatch"):
            bad.add(int(mm.group(1)))
    ops = []
    for bi in sorted(bad):
        e = doc["deploy_plan"][bi]
        op = {"op": "remove_entry", "match": {"location": e["location"], "groups": e["groups"]}, "all": True}
        if op not in ops:
            ops.append(op)
    return ops


def _dir_of(doc: dict, change: dict, tiles, level) -> str:
    from maapro.tactics.threat import DataMapModel
    return DataMapModel(tiles, level=level).face_upstream(tuple(change["location"])) or "left"


def write(gen: dict[str, Any], out: Path) -> Path:
    out = Path(out)
    (out / "patches").mkdir(parents=True, exist_ok=True)
    (out / "stages").mkdir(parents=True, exist_ok=True)
    jsonio.dump(gen["pack"], out / "pack.json")
    for pid, p in gen["patches"].items():
        jsonio.dump(p, out / "patches" / f"{pid}.json")
    for fname, doc in gen["stages"].items():
        jsonio.dump(doc, out / fname)
    jsonio.dump(gen["report"], out / "report.json")
    return out
