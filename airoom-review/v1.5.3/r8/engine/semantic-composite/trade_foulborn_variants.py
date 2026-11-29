"""Resolve reviewed numeric Foulborn replacements for an identified unique."""
import re

from match import BLOCK_SEPARATORS, affixes

ALIAS_COMPARISONS = {
    "至少": "min", "最少": "min", "at least": "min", "以上": "min", "or more": "min",
    "至多": "max", "最多": "max", "at most": "max", "以下": "max", "or less": "max",
}
COMPARE = r"(?:至少|最少|至多|最多|at least|at most)"
SUFFIX = r"(?:以上|以下|or more|or less)"

def _has_true_foulborn(options):
    return any(x["field"] == "mutated" and x["option"] == "true" for x in options)


def parse_foulborn_aliases(phrase, db, realm, names, options):
    """Convert only reviewed whole-clause player aliases into official conditions."""
    if len(names) != 1 or not _has_true_foulborn(options):
        return phrase, []
    if not db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='unique_foulborn_alias'").fetchone():
        return phrase, []
    profile = db.execute(
        "SELECT target FROM unique_avoidance_profile WHERE json_extract(data, ?) = ?",
        ("$." + realm, names[0]["name"]),
    ).fetchone()
    if profile is None:
        return phrase, []
    aliases = db.execute(
        "SELECT alias,stat_id FROM unique_foulborn_alias WHERE target=? AND realm=? ORDER BY length(alias) DESC",
        (profile[0], realm),
    ).fetchall()
    remaining, conditions = [], []
    for part in BLOCK_SEPARATORS.split(phrase):
        label = affixes.clean(part).removesuffix("。")
        found = None
        for alias, stat_id in aliases:
            escaped = re.escape(alias)
            number = r"\+?(?P<value>[0-9]+(?:\.[0-9]+)?)\s*%?"
            prefix = rf"(?P<cmp>{COMPARE})?"
            tail = rf"(?P<tail>{SUFFIX})?"
            patterns = (rf"{escaped}\s*{prefix}\s*{number}\s*{tail}",
                        rf"{prefix}\s*{number}\s*{escaped}\s*{tail}")
            for pattern in patterns:
                match = re.fullmatch(pattern, label)
                if match:
                    operators = {ALIAS_COMPARISONS[token] for token in (match["cmp"], match["tail"]) if token}
                    if len(operators) > 1:
                        continue
                    value = affixes.numeric(match["value"])
                    found = {"concept":"official_wording","term":part.strip(),
                             "operator":next(iter(operators), "exact"),
                             "unit":"percent","domain":"official_numeric",
                             "official_ids":[stat_id],"choices":[],"value":value,
                             "player_alias":alias}
                    break
            if found:
                break
        if found:
            conditions.append(found)
        elif part.strip():
            remaining.append(part)
    return "、".join(remaining), conditions


def resolve_foulborn_variants(db, realm, names, options, parsed):
    if len(names) != 1 or not _has_true_foulborn(options):
        return []
    if not db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='unique_foulborn_variant'").fetchone():
        return []
    profile = db.execute(
        "SELECT target FROM unique_avoidance_profile WHERE json_extract(data, ?) = ?",
        ("$." + realm, names[0]["name"]),
    ).fetchone()
    if profile is None:
        return []
    rows = db.execute(
        "SELECT stat_id,minimum,maximum,replaces,retains_original,reference "
        "FROM unique_foulborn_variant WHERE target=?", (profile[0],)
    ).fetchall()
    by_id = {row[0]: row for row in rows}
    resolved = []
    for condition in parsed["conditions"]:
        if condition.get("concept") != "official_wording" or condition.get("domain") != "official_numeric":
            continue
        candidates = [ident for ident in condition["official_ids"] if ident in by_id]
        if len(candidates) != 1:
            continue
        ident = candidates[0]
        row = by_id[ident]
        condition["official_ids"] = [ident]
        condition["trade_stat_id"] = ident
        condition["foulborn_variant"] = True
        resolved.append({
            "term": condition["term"], "stat_id": ident,
            "minimum": row[1], "maximum": row[2], "replaces": row[3],
            "retains_original": bool(row[4]), "reference": row[5],
        })
    if resolved and all(
        condition.get("domain") != "official_numeric" or len(condition["official_ids"]) == 1
        for condition in parsed["conditions"]
    ):
        parsed["reasons"] = [reason for reason in parsed["reasons"]
                             if reason != "正式用語有多種官方來源，請選擇"]
        parsed["needs_confirmation"] = bool(parsed["reasons"] or parsed["leftover"])
    return resolved


def variant_reasons(variants, conditions):
    reasons = []
    if len({x["stat_id"] for x in variants}) > 1:
        reasons.append("同一件穢生傳奇指定了互斥的不同替換版本")
    by_id = {x["stat_id"]: x for x in variants}
    for condition in conditions:
        ident = condition.get("trade_stat_id")
        if ident not in by_id:
            continue
        low, high = by_id[ident]["minimum"], by_id[ident]["maximum"]
        op, value = condition["operator"], condition.get("value")
        if type(value) is not int:
            reasons.append(f"「{condition['term']}」的穢生詞綴只核對了整數百分點")
            continue
        possible = ((op == "exact" and low <= value <= high) or
                    (op == "min" and value <= high) or
                    (op == "max" and value >= low) or
                    (op == "gt" and value < high) or
                    (op == "lt" and value > low))
        if not possible:
            reasons.append(f"「{condition['term']}」超出該穢生替換版本的 {low}–{high} 範圍")
    return reasons
