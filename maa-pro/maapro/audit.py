"""審計官方（或已覆蓋的）肉鴿資源：找出會靜默失效、或永遠不會成功的設定。零 token、唯讀。"""
from __future__ import annotations

from typing import Any

from maapro import maares, validate


def audit(maa: maares.MaaTree, theme: str) -> dict[str, Any]:
    chars = maa.chars_by_name()
    rec, _, _ = maa.load_official(maares.rel_recruitment(theme))
    issues = validate.recruitment(rec, maares.rel_recruitment(theme), chars)
    groups = {g["name"] for g in rec.get("priority", [])}
    positions = validate.group_positions(rec, chars)
    files = maa.autopilot_files(theme)
    for stage, rel in sorted(files.items()):
        doc, _, _ = maa.load_official(rel)
        issues += validate.autopilot(doc, rel, groups=groups, maps=maa.stage_maps(theme, stage), positions=positions)
    for rel, fn in ((maares.rel_shopping(theme), validate.shopping), (maares.rel_encounter(theme), validate.encounter)):
        p, _ = maa.official_path(rel)
        if p is not None:
            issues += fn(maa.load_official(rel)[0], rel)
    all_stages = maa.theme_stage_names(theme)
    covered = {s.removesuffix("_collapse") for s in files}
    return {
        "theme": theme,
        "resource_last_updated": maa.resource_last_updated(),
        "stages_total": len(all_stages),
        "stages_with_autopilot": len(covered & set(all_stages)),
        "stages_without_autopilot": sorted(set(all_stages) - covered),
        "errors": [str(i) for i in issues if i.level == "error"],
        "warnings": [str(i) for i in issues if i.level == "warning"],
    }
