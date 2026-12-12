"""審計官方（或已覆蓋的）肉鴿資源：找出會靜默失效、或永遠不會成功的設定。零 token、唯讀。"""
from __future__ import annotations

from typing import Any

from maapro import maares, validate


FIX_MIN_MAP_FIT = 0.8   # 其餘條目至少 80% 吻合地圖，才把錯誤視為「單一條目寫錯」而非「地圖版本不符」
FIX_MAX_ERRORS = 2


def fix_eligible(fit: dict) -> bool:
    """可產生 static_verified 刪除補丁的條件：有地圖、錯誤條目少、整體吻合率高。"""
    return fit["has_map"] and 0 < fit["error_entries"] <= FIX_MAX_ERRORS and fit["map_fit"] >= FIX_MIN_MAP_FIT


def audit(maa: maares.MaaTree, theme: str) -> dict[str, Any]:
    chars = maa.chars_by_name()
    rec, _, _ = maa.load_official(maares.rel_recruitment(theme))
    issues = validate.recruitment(rec, maares.rel_recruitment(theme), chars)
    groups = {g["name"] for g in rec.get("priority", [])}
    positions = validate.group_positions(rec, chars)
    files = maa.autopilot_files(theme)
    stage_fit: dict[str, dict] = {}
    for stage, rel in sorted(files.items()):
        doc, _, _ = maa.load_official(rel)
        maps = maa.stage_maps(theme, stage)
        st_issues = validate.autopilot(doc, rel, groups=groups, maps=maps, positions=positions)
        issues += st_issues
        n = len(doc.get("deploy_plan", []) or [])
        bad = {i.where for i in st_issues if i.level == "error" and ".deploy_plan[" in i.where}
        stage_fit[stage] = {"rel": rel, "has_map": bool(maps), "entries": n, "error_entries": len(bad),
                            "map_fit": round(1 - len(bad) / n, 3) if n else 1.0}
    for rel, fn in ((maares.rel_shopping(theme), validate.shopping), (maares.rel_encounter(theme), validate.encounter)):
        p, _ = maa.official_path(rel)
        if p is not None:
            issues += fn(maa.load_official(rel)[0], rel)
    # 永遠載不到的作業：stage_name 不是任何地圖名，或被其他主題同名檔覆蓋
    levels = maa.all_level_names()
    eff = maa.global_stage_files()
    theme_levels = set(maa.theme_stage_names(theme))
    dead_files, shadowed = [], []
    for stage, rel in sorted(files.items()):
        base = stage.removesuffix("_collapse")
        if base not in levels:
            dead_files.append({"stage": stage, "rel": rel, "reason": "stage_name 不在 Arknights-Tile-Pos，MaaCore 不會辨識成此關"})
        elif theme_levels and base not in theme_levels:
            dead_files.append({"stage": stage, "rel": rel, "reason": "本主題沒有此關卡（地圖屬其他主題）"})
        owner = eff.get(stage)
        if owner and owner[1] != rel:
            shadowed.append({"stage": stage, "rel": rel, "effective": owner[1],
                             "reason": "RoguelikeCopilotConfig 以 stage_name 全域覆蓋，實際使用的是另一檔"})
    all_stages = maa.theme_stage_names(theme)
    covered = {s.removesuffix("_collapse") for s in files}
    return {
        "theme": theme,
        "resource_last_updated": maa.resource_last_updated(),
        "stages_total": len(all_stages),
        "stages_with_autopilot": len(covered & set(all_stages)),
        "stages_without_autopilot": sorted(set(all_stages) - covered),
        "stage_fit": stage_fit,
        "dead_stage_files": dead_files,
        "shadowed_stage_files": shadowed,
        "errors": [str(i) for i in issues if i.level == "error"],
        "warnings": [str(i) for i in issues if i.level == "warning"],
    }
