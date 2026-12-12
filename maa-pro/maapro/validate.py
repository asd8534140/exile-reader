"""驗證器：鏡像 MaaCore v6.23.3 的解析規則（會讓 MAA 載入失敗的 = error），再加語意檢查（不會失敗但策略無效 = warning/error）。

依據：
- RoguelikeRecruitConfig::parse（必填 theme / priority[].name / opers[].name / team_complete_condition[].groups, threshold）
- RoguelikeCopilotConfig::parse（必填 stage_name；deploy_plan[].location / groups；方向字串對照表；role_order 不可重複/未知）
- RoguelikeShoppingConfig::parse_legacy（roles 走 RoleMap.at，未知職業會丟例外）
- RoguelikeStageEncounterConfig::parse（必填 theme / stage[].name）
- RoguelikeBattleTaskPlugin::do_best_deploy（deploy_plan 只認 recruitment 裡存在的組名；未知組、黑名單座標靜默略過）
- BattleHelper::deploy_oper（拖放後無條件登記格子為已佔用，BattleHelper.cpp:516）

等級：error = MAA 載入失敗，或執行時會做出必然失敗的動作（不可部署地塊、位置不符）；
warning = 靜默失效但無副作用（dead_entry）或可疑設定。建置只在 error 時中止。
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Any

DIRECTIONS = {"Right", "RIGHT", "right", "右", "Left", "LEFT", "left", "左", "Up", "UP", "up", "上",
              "Down", "DOWN", "down", "下", "None", "NONE", "none", "无"}
ROLES_LOWER = {"warrior", "pioneer", "medic", "tank", "sniper", "caster", "support", "special", "drone"}
SHOP_ROLES = {"CASTER", "MEDIC", "PIONEER", "SNIPER", "SPECIAL", "SUPPORT", "TANK", "WARRIOR"}
# Tile-Pos buildableType：0 不可部署、1 近戰、2 遠程、3 皆可（以 v6.23.3 傀影作業 440/442 座標實測吻合）
MELEE_OK = {1, 3}
RANGED_OK = {2, 3}


@dataclass(frozen=True)
class Issue:
    level: str  # error | warning
    code: str
    where: str
    message: str

    def __str__(self) -> str:
        return f"[{self.level}] {self.code} @ {self.where}: {self.message}"


def errors(issues: list[Issue]) -> list[Issue]:
    return [i for i in issues if i.level == "error"]


def _is_int(v: Any) -> bool:
    return isinstance(v, int) and not isinstance(v, bool)


def _point(v: Any) -> bool:
    return isinstance(v, list) and len(v) == 2 and all(_is_int(x) for x in v)


# ---- recruitment ------------------------------------------------------------------------------

def recruitment(doc: Any, where: str = "recruitment", chars: dict[str, dict] | None = None) -> list[Issue]:
    out: list[Issue] = []
    E = lambda c, w, m: out.append(Issue("error", c, w, m))  # noqa: E731
    W = lambda c, w, m: out.append(Issue("warning", c, w, m))  # noqa: E731
    if not isinstance(doc, dict) or not isinstance(doc.get("theme"), str):
        E("schema", where, "缺少 theme（MAA 會解析失敗）")
        return out
    pri = doc.get("priority")
    if not isinstance(pri, list):
        E("schema", where, "缺少 priority 陣列")
        return out
    names: list[str] = []
    seen_fields: dict[str, dict[str, tuple[str, Any]]] = {}
    for gi, g in enumerate(pri):
        gw = f"{where}.priority[{gi}]"
        if not isinstance(g, dict) or not isinstance(g.get("name"), str) or not isinstance(g.get("opers"), list):
            E("schema", gw, "組需要 name 與 opers")
            continue
        if g["name"] in names:
            W("duplicate_group", gw, f"組名重複：{g['name']}（MAA 以後者覆蓋組資訊）")
        names.append(g["name"])
        for oi, o in enumerate(g["opers"]):
            ow = f"{gw}.opers[{oi}]"
            if not isinstance(o, dict) or not isinstance(o.get("name"), str):
                E("schema", ow, "幹員需要 name")
                continue
            if chars is not None and o["name"] not in chars:
                W("unknown_oper", ow, f"battle_data 找不到幹員：{o['name']}")
            for k in ("recruit_priority", "promote_priority", "skill", "is_key", "is_start"):
                if k in o:
                    prev = seen_fields.setdefault(o["name"], {}).get(k)
                    if prev is not None and prev[1] != o[k]:
                        W("override_conflict", ow, f"{o['name']}.{k}：{prev[0]} 設 {prev[1]}，此處改為 {o[k]}（後者生效）")
                    seen_fields[o["name"]][k] = (g["name"], o[k])
            for off in o.get("recruit_priority_offsets", []) or []:
                for gg in off.get("groups", []):
                    if gg not in [x.get("name") for x in pri if isinstance(x, dict)]:
                        E("unknown_group_ref", ow, f"recruit_priority_offsets 引用不存在的組：{gg}（靜默失效）")
    tcc = doc.get("team_complete_condition")
    if not isinstance(tcc, list):
        E("schema", where, "缺少 team_complete_condition 陣列（MAA 用 at() 讀取）")
    else:
        for ti, t in enumerate(tcc):
            tw = f"{where}.team_complete_condition[{ti}]"
            if not isinstance(t, dict) or not isinstance(t.get("groups"), list) or not _is_int(t.get("threshold")):
                E("schema", tw, "需要 groups 與整數 threshold")
                continue
            missing = [gg for gg in t["groups"] if gg not in names]
            if missing:
                # MaaCore get_group_info 對不存在的組回傳空組：整條都不存在才會使條件永遠無法滿足
                if len(missing) == len(t["groups"]) and t["threshold"] > 0:
                    E("unknown_group_ref", tw, f"條件的組全部不存在，陣容永遠不完備：{missing}")
                else:
                    W("unknown_group_ref", tw, f"引用不存在的組（視為空組）：{missing}")
    return out


def group_positions(rec: dict, chars: dict[str, dict]) -> dict[str, set[str]]:
    """組名 -> 組內幹員的部署位置集合（MELEE / RANGED / ALL），用來檢查地塊相容性。"""
    out: dict[str, set[str]] = {}
    for g in rec.get("priority", []):
        s = out.setdefault(g["name"], set())
        for o in g.get("opers", []):
            pos = chars.get(o.get("name", ""), {}).get("position")
            if pos:
                s.add(pos)
    return out


# ---- autopilot --------------------------------------------------------------------------------

def autopilot(doc: Any, where: str, *, groups: set[str] | None = None, maps: list[dict] | None = None,
              positions: dict[str, set[str]] | None = None) -> list[Issue]:
    out: list[Issue] = []
    E = lambda c, w, m: out.append(Issue("error", c, w, m))  # noqa: E731
    W = lambda c, w, m: out.append(Issue("warning", c, w, m))  # noqa: E731
    if not isinstance(doc, dict) or not isinstance(doc.get("stage_name"), str):
        E("schema", where, "缺少 stage_name")
        return out
    tiles_list = [m["tiles"] for m in (maps or [])]

    def tile_types(p: list[int]) -> list[int | None]:
        x, y = p
        res: list[int | None] = []
        for t in tiles_list:
            if 0 <= y < len(t) and 0 <= x < len(t[0]):
                res.append(t[y][x].get("buildableType", 0))
            else:
                res.append(None)
        return res

    for hi, h in enumerate(doc.get("replacement_home", []) or []):
        hw = f"{where}.replacement_home[{hi}]"
        if not isinstance(h, dict) or not _point(h.get("location")):
            E("schema", hw, "location 需要 [x, y] 整數")
            continue
        if h.get("direction", "none") not in DIRECTIONS:
            W("direction", hw, f"未知方向 {h.get('direction')}（MAA 當作 none）")
        if tiles_list and all(t is None for t in tile_types(h["location"])):
            E("out_of_map", hw, f"{h['location']} 超出地圖（MAA 記錄 No replacement homes point）")
    for bi, b in enumerate(doc.get("blacklist_location", []) or []):
        if not _point(b):
            E("schema", f"{where}.blacklist_location[{bi}]", "需要 [x, y] 整數")
    ro = doc.get("role_order")
    if ro is not None:
        if not isinstance(ro, list) or not all(isinstance(r, str) for r in ro):
            E("schema", f"{where}.role_order", "role_order 必須是字串陣列")
        else:
            low = [r.lower() for r in ro]
            if any(r not in ROLES_LOWER for r in low) or len(set(low)) != len(low):
                E("schema", f"{where}.role_order", "role_order 有未知或重複職業（MAA 解析失敗）")
    for key in ("deploy_plan", "retreat_plan"):
        for pi, p in enumerate(doc.get(key, []) or []):
            pw = f"{where}.{key}[{pi}]"
            if not isinstance(p, dict) or not _point(p.get("location")):
                E("schema", pw, "location 需要 [x, y] 整數")
                continue
            cond = p.get("condition")
            if cond is not None:
                if not (isinstance(cond, list) and len(cond) == 2 and all(_is_int(c) for c in cond)):
                    E("schema", pw, "condition 需要 [下限, 上限] 整數")
                elif cond[0] > cond[1]:
                    W("condition", pw, f"condition 下限大於上限 {cond}，永遠不觸發")
            if key == "retreat_plan":
                continue
            if p.get("direction", "none") not in DIRECTIONS:
                W("direction", pw, f"未知方向 {p.get('direction')}")
            gs = p.get("groups")
            if not isinstance(gs, list) or not gs or not all(isinstance(g, str) for g in gs):
                E("schema", pw, "groups 需要非空字串陣列（MAA 以 at() 讀取）")
                continue
            if groups is not None:
                missing = [g for g in gs if g not in groups]
                if missing:
                    code = "dead_entry" if len(missing) == len(gs) else "unknown_group"
                    out.append(Issue("warning", code, pw, f"recruitment 沒有這些組，永不命中：{missing}"))
            if p.get("location") in (doc.get("blacklist_location") or []):
                W("dead_entry", pw, f"{p['location']} 在 blacklist_location，此條永不執行（無副作用）")
            types = tile_types(p["location"])
            if tiles_list:
                valid = [t for t in types if t is not None]
                if not valid:
                    E("out_of_map", pw, f"{p['location']} 超出地圖")
                    continue
                if all(t == 0 for t in valid):
                    E("unbuildable", pw, f"{p['location']} 不可部署地塊，此條永不成功")
                    continue
                if positions is not None:
                    known = [g for g in gs if groups is None or g in groups]

                    def fits(g: str, bt: int) -> bool:
                        pos = positions.get(g, set())
                        if not pos or "ALL" in pos:
                            return True
                        return ("MELEE" in pos and bt in MELEE_OK) or ("RANGED" in pos and bt in RANGED_OK)
                    # 多個地圖變體時，只要任一變體放得上就不算錯（避免變體差異造成誤報）
                    bad = [g for g in known if not any(fits(g, bt) for bt in valid if bt != 0)]
                    bts = sorted(set(valid))
                    if bad and len(bad) == len(known):
                        E("position_mismatch", pw, f"地塊類型 {bts} 與所有組的位置不符：{bad}")
                    elif bad:
                        W("position_mismatch", pw, f"地塊類型 {bts} 與部分組不符（這些組放不上）：{bad}")
        if key == "deploy_plan":
            seen: set = set()
            for pi, p in enumerate(doc.get(key, []) or []):
                if isinstance(p, dict) and _point(p.get("location")) and isinstance(p.get("groups"), list):
                    sig = (tuple(p["location"]), tuple(p["groups"]), tuple(p.get("condition") or ()))
                    if sig in seen:
                        W("redundant_entry", f"{where}.{key}[{pi}]", f"與前面條目座標、組、條件完全相同：{p['location']}")
                    seen.add(sig)
    return out


# ---- shopping / encounter ---------------------------------------------------------------------

def shopping(doc: Any, where: str = "shopping") -> list[Issue]:
    out: list[Issue] = []
    if not isinstance(doc, dict) or not isinstance(doc.get("theme"), str) or not isinstance(doc.get("priority"), list):
        return [Issue("error", "schema", where, "需要 theme 與 priority")]
    names = set()
    for i, g in enumerate(doc["priority"]):
        w = f"{where}.priority[{i}]"
        if not isinstance(g, dict) or not isinstance(g.get("name"), str):
            out.append(Issue("error", "schema", w, "商品需要 name"))
            continue
        if g["name"] in names:
            out.append(Issue("warning", "duplicate_item", w, f"重複商品：{g['name']}"))
        names.add(g["name"])
        for r in g.get("roles", []) or []:
            if r not in SHOP_ROLES:
                out.append(Issue("error", "schema", w, f"未知職業 {r}（MAA RoleMap.at 會丟例外）"))
    return out


def encounter(doc: Any, where: str = "encounter") -> list[Issue]:
    out: list[Issue] = []
    if not isinstance(doc, dict) or not isinstance(doc.get("theme"), str) or not isinstance(doc.get("stage"), list):
        return [Issue("error", "schema", where, "需要 theme 與 stage")]
    for i, e in enumerate(doc["stage"]):
        w = f"{where}.stage[{i}]"
        if not isinstance(e, dict) or not isinstance(e.get("name"), str):
            out.append(Issue("error", "schema", w, "事件需要 name"))
            continue
        n, c = e.get("option_num"), e.get("choose")
        if _is_int(n) and _is_int(c) and not (1 <= c <= n or c == -1):
            out.append(Issue("warning", "choose_range", w, f"choose={c} 不在 1..{n}"))
    return out
