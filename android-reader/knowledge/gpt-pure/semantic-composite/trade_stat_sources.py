"""Resolve a locally scoped source on reviewed numeric official wordings."""
import json
import re

from match import BLOCK_SEPARATORS, affixes

SOURCE_PREFIX = re.compile(
    r"(?P<source>破裂詞綴|工藝詞綴|顯性詞綴|fractured affix|crafted affix|explicit affix)"
    r"(?:\s*:\s*|\s+)(?P<wording>.+)"
)
SOURCE_CODES = {
    "破裂詞綴": "fractured", "fractured affix": "fractured",
    "工藝詞綴": "crafted", "crafted affix": "crafted",
    "顯性詞綴": "explicit", "explicit affix": "explicit",
}
REVIEWED_FRACTURED_CRAFTED = frozenset(("stat_3299347043", "stat_1509134228", "stat_681332047"))
LOCAL_WEAPON_CRIT = "explicit.stat_2375316951"
LOCAL_ENERGY_SHIELD = "explicit.stat_4015621042"
EXPLICIT_PERCENT_LOOKUP = {
    "物理持續傷害加成": "stat_1314617696", "physical dot multiplier": "stat_1314617696",
    "冰冷持續傷害加成": "stat_1950806024", "cold dot multiplier": "stat_1950806024",
    "火焰持續傷害加成": "stat_3382807662", "fire dot multiplier": "stat_3382807662",
    "通用持續傷害加成": "stat_3988349707", "generic dot multiplier": "stat_3988349707",
    "混沌持續傷害加成": "stat_4055307827", "chaos dot multiplier": "stat_4055307827",
    "召喚物傷害": "stat_1589917703", "minion damage": "stat_1589917703",
    "召喚物最大生命": "stat_770672621", "minion maximum life": "stat_770672621",
    "召喚物攻擊速度": "stat_3375935924", "minion attack speed": "stat_3375935924",
    "召喚物施放速度": "stat_4000101551", "minion cast speed": "stat_4000101551",
    "召喚物攻擊和施放速度": "stat_3091578504", "minion attack and cast speed": "stat_3091578504",
    "召喚物全部元素抗性": "stat_1423639565", "minion all elemental resistances": "stat_1423639565",
    "武器區域暴擊率": "stat_2375316951", "local weapon critical strike chance": "stat_2375316951",
    "全域暴擊率": "stat_587431675", "global critical strike chance": "stat_587431675",
    "法術暴擊率": "stat_737908626", "spell critical strike chance": "stat_737908626",
    "全域暴擊加成": "stat_3556824919", "global critical strike multiplier": "stat_3556824919",
    "增加最大生命": "stat_983749596", "increased maximum life": "stat_983749596",
    "增加最大魔力": "stat_2748665614", "increased maximum mana": "stat_2748665614",
    "全域最大能量護盾": "stat_2482852589", "global maximum energy shield": "stat_2482852589",
    "區域能量護盾": "stat_4015621042", "local energy shield": "stat_4015621042",
    "最大火焰抗性": "stat_4095671657", "火大抗": "stat_4095671657", "maximum fire resistance": "stat_4095671657",
    "最大冰冷抗性": "stat_3676141501", "maximum cold resistance": "stat_3676141501",
    "最大閃電抗性": "stat_1011760251", "maximum lightning resistance": "stat_1011760251",
    "最大混沌抗性": "stat_1301765461", "maximum chaos resistance": "stat_1301765461",
    "全部最大元素抗性": "stat_1978899297", "all maximum elemental resistances": "stat_1978899297",
    "最大全部抗性": "stat_569299859", "all maximum resistances": "stat_569299859",
}
EXPLICIT_PERCENT_SUFFIXES = frozenset(EXPLICIT_PERCENT_LOOKUP.values())
GEM_LEVEL_LOOKUP = {
    "全部技能寶石等級": "stat_4283407333", "all skill gem levels": "stat_4283407333",
    "全部法術技能寶石等級": "stat_124131830", "all spell skill gem levels": "stat_124131830",
    "全部火焰技能寶石等級": "stat_599749213", "all fire skill gem levels": "stat_599749213",
    "全部火焰法術技能寶石等級": "stat_591105508", "all fire spell skill gem levels": "stat_591105508",
    "插槽中寶石等級": "stat_2843100721", "socketed gem levels": "stat_2843100721",
    "插槽中技能寶石等級": "stat_524797741", "socketed skill gem levels": "stat_524797741",
    "插槽中輔助寶石等級": "stat_4154259475", "socketed support gem levels": "stat_4154259475",
}
GEM_LEVEL_SUFFIXES = frozenset(GEM_LEVEL_LOOKUP.values())
RECOVERY_LOOKUP = {
    "每秒固定生命回復": ("stat_3325883026", "flat"),
    "flat life regeneration per second": ("stat_3325883026", "flat"),
    "每秒生命回復比例": ("stat_836936635", "percent"),
    "life regeneration percentage per second": ("stat_836936635", "percent"),
    "生命回復率": ("stat_44972811", "percent"),
    "life regeneration rate": ("stat_44972811", "percent"),
    "生命恢復率": ("stat_3240073117", "percent"),
    "life recovery rate": ("stat_3240073117", "percent"),
    "每秒固定魔力回復": ("stat_4291461939", "flat"),
    "flat mana regeneration per second": ("stat_4291461939", "flat"),
    "魔力恢復率": ("stat_789117908", "percent"),
    "mana regeneration rate": ("stat_789117908", "percent"),
}
RECOVERY_SUFFIXES = {stat_id: unit for stat_id, unit in RECOVERY_LOOKUP.values()}
REVIEWED_BY_SOURCE = {
    "fractured": REVIEWED_FRACTURED_CRAFTED,
    "crafted": REVIEWED_FRACTURED_CRAFTED,
    "explicit": EXPLICIT_PERCENT_SUFFIXES | GEM_LEVEL_SUFFIXES | RECOVERY_SUFFIXES.keys()
                | {"stat_1379411836", "stat_1050105434"},
}
EXPLICIT_PERCENT_ALIAS = re.compile(
    rf"(?P<label>{'|'.join(map(re.escape, EXPLICIT_PERCENT_LOOKUP))})\s*(?P<leading>至少|至多|最多|at least|at most)?"
    r"\s*\+?(?P<value>[1-9][0-9]{0,3})\s*%\s*(?P<trailing>以上|以下|or more|or less)?"
)
GEM_LEVEL_ALIAS = re.compile(
    rf"(?P<label>{'|'.join(map(re.escape, GEM_LEVEL_LOOKUP))})\s*(?P<leading>至少|至多|最多|at least|at most)?"
    r"\s*\+(?P<value>[1-9][0-9]{0,3})\s*(?P<trailing>以上|以下|or more|or less)?"
)
RECOVERY_ALIAS = re.compile(
    rf"(?P<label>{'|'.join(map(re.escape, RECOVERY_LOOKUP))})\s*(?P<leading>至少|至多|最多|at least|at most)?"
    r"\s*(?P<value>[0-9]{1,4}(?:\.[0-9]{1,3})?)\s*(?P<percent>%)?\s*(?P<trailing>以上|以下|or more|or less)?"
)
PARTIAL_LOCK = re.compile(
    r"(?:鎖(?P<count>[12一二兩])條?(?P<side>前綴|後綴)|"
    r"(?P<tw_count>[12一二兩])\s*條\s*(?P<tw_side>前綴|後綴)詞綴無法被變更|"
    r"(?P<en_count>[12])\s+(?P<en_side>Prefix|Suffix) Modifiers? cannot be changed)"
    r"(?:\s*(?P<comparison>以上|以下|or more|or less))?", re.I
)
LOCK_STATS = {
    "前綴": "crafted.stat_181387736", "prefix": "crafted.stat_181387736",
    "後綴": "crafted.stat_2390914662", "suffix": "crafted.stat_2390914662",
}
LOCK_COUNTS = {"1": 1, "一": 1, "2": 2, "二": 2, "兩": 2}
ALL_LOCK_STATS = {
    "crafted.stat_181387736": "crafted.stat_2879723104",
    "crafted.stat_2390914662": "crafted.stat_3464137628",
}
LOCK_OPERATORS = {"以上": "min", "以下": "max", "or more": "min", "or less": "max"}
MANA_CRAFT_STATS = (
    "crafted.stat_2421446548",
    "crafted.stat_677564538",
)
POSITIVE_MANA_POINTS = r"[1-9][0-9]{0,15}"
MANA_REDUCTION = re.compile(
    r"(?:(?P<tw_scope>非?引導(?:施放技能)?)?(?:總魔力消耗|魔耗)"
    rf"(?:減少|降低)(?P<tw_prefix>至少|最多)?\s*(?P<tw_value>{POSITIVE_MANA_POINTS})\s*(?P<tw_suffix>以上|以下)?|"
    r"reduce (?:(?P<en_scope>(?:non-)?channelling) )?mana cost by "
    rf"(?:(?P<en_prefix>at least|at most) )?(?P<en_value>{POSITIVE_MANA_POINTS}))"
)
MANA_MAGNITUDE_COMPARATORS = {
    "至少": "max", "以上": "max", "at least": "max",
    "最多": "min", "以下": "min", "at most": "min",
}


def partial_lock_condition(wording, original, matcher):
    lock = PARTIAL_LOCK.fullmatch(wording)
    if not lock:
        return None
    side = lock["side"] or lock["tw_side"] or lock["en_side"].lower()
    count = lock["count"] or lock["tw_count"] or lock["en_count"]
    stat_id = LOCK_STATS[side]
    official = matcher.db.execute(
        "SELECT text FROM stats WHERE realm=? AND id=?", (matcher.realm, stat_id)
    ).fetchone()
    if not official or official[0].count("#") != 1:
        return None
    comparison = lock["comparison"]
    choices = []
    if comparison:
        choices.append({"id": stat_id, "text": official[0]})
        full_id = ALL_LOCK_STATS[stat_id]
        full = matcher.db.execute(
            "SELECT text FROM stats WHERE realm=? AND id=?", (matcher.realm, full_id)
        ).fetchone()
        if full:
            choices.append({"id": full_id, "text": full[0]})
        if LOCK_OPERATORS[comparison.lower()] == "max":
            choices.append({"source": "none", "meaning": "未上部分鎖綴工藝"})
    return {
        "concept": "partial_metamod_lock", "term": original.strip(), "source": "crafted",
        "domain": "official_numeric", "operator": LOCK_OPERATORS[comparison.lower()] if comparison else "exact",
        "value": LOCK_COUNTS[count], "unit": None, "official_ids": [stat_id],
        "official_template": official[0], "choices": choices,
    }


def mana_craft_condition(wording, original, matcher):
    db, realm = matcher.db, matcher.realm
    if not db.execute(
        "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_bench_recipe'"
    ).fetchone():
        return None
    magnitude = MANA_REDUCTION.fullmatch(wording)
    if magnitude:
        scope = magnitude["tw_scope"] or magnitude["en_scope"] or ""
        chosen = [MANA_CRAFT_STATS[int(scope.startswith(("非", "non-")))]] if scope else MANA_CRAFT_STATS
        operators = {MANA_MAGNITUDE_COMPARATORS[label] for label in
                     (magnitude["tw_prefix"], magnitude["tw_suffix"], magnitude["en_prefix"]) if label}
        if len(operators) > 1:
            return None
        operator = next(iter(operators), "exact")
        value = -int(magnitude["tw_value"] or magnitude["en_value"])
    else:
        chosen = MANA_CRAFT_STATS
    candidates = []
    for stat_id in chosen:
        row = db.execute("SELECT text FROM stats WHERE realm=? AND id=?", (realm, stat_id)).fetchone()
        if not row or row[0].count("+#") != 1:
            continue
        if not magnitude:
            template = re.escape(affixes.clean(row[0])).replace(
                r"\+\#", rf"(?P<value>-{POSITIVE_MANA_POINTS})"
            )
            match = re.fullmatch(template + r"(?:\s*(?P<comparison>以上|以下|or more|or less))?", wording)
            if not match:
                continue
            value = int(match["value"])
            operator = LOCK_OPERATORS.get(match["comparison"], "exact")
        if abs(value) > 2**53 - 1:
            return None
        recipes = db.execute("""
            SELECT craft_tier, value_min, value_max, data FROM affix_bench_recipe
            WHERE stat_id=? ORDER BY craft_tier
        """, (stat_id,)).fetchall()
        if recipes:
            candidates.append({
                "concept": "mana_cost_bench", "term": original.strip(), "source": "crafted",
                "domain": "official_numeric", "operator": operator, "value": value, "unit": "flat",
                "official_ids": [stat_id], "official_template": row[0], "choices": [],
                "bench_recipes": [
                    {"tier": tier, "min": low, "max": high, "source": json.loads(data)}
                    for tier, low, high, data in recipes
                ],
            })
    if magnitude and not scope and candidates:
        return {
            "concept": "mana_cost_bench", "term": original.strip(), "source": "crafted",
            "domain": "official_numeric", "operator": operator, "value": value, "unit": "flat",
            "official_ids": [item["official_ids"][0] for item in candidates],
            "choices": [
                {"id": item["official_ids"][0], "text": item["official_template"]} for item in candidates
            ],
        }
    return candidates[0] if len(candidates) == 1 else None


def explicit_scoped_alias(wording, matcher):
    found = EXPLICIT_PERCENT_ALIAS.fullmatch(wording)
    if found:
        suffix, placeholder, unit = EXPLICIT_PERCENT_LOOKUP[found["label"]], "#%", "percent"
    elif found := GEM_LEVEL_ALIAS.fullmatch(wording):
        suffix, placeholder, unit = GEM_LEVEL_LOOKUP[found["label"]], "+#", "level"
    elif found := RECOVERY_ALIAS.fullmatch(wording):
        suffix, unit = RECOVERY_LOOKUP[found["label"]]
        if bool(found["percent"]) != (unit == "percent"):
            return None
        placeholder = "#%" if unit == "percent" else "#"
    else:
        return None
    ops = {"max" if mark == "至多" else affixes.OPERATORS[mark]
           for mark in (found["leading"], found["trailing"]) if mark}
    if len(ops) > 1:
        return None
    stat_id = "explicit." + suffix
    official = matcher.db.execute(
        "SELECT text FROM stats WHERE realm=? AND id=?", (matcher.realm, stat_id)
    ).fetchone()
    if not official or official[0].count(placeholder) != 1:
        return None
    return {
        "concept": "official_wording", "domain": "official_numeric", "unit": unit,
        "operator": next(iter(ops), "exact"), "value": affixes.numeric(found["value"]),
        "official_ids": [stat_id], "official_template": official[0], "choices": [],
    }


def parse_sourced_stats(phrase, matcher):
    remaining, sourced, reasons = [], [], []
    for part in BLOCK_SEPARATORS.split(phrase):
        text = affixes.clean(part).removesuffix("。")
        match = SOURCE_PREFIX.fullmatch(text)
        if not match or SOURCE_CODES[match["source"]] == "crafted":
            lock = partial_lock_condition(match["wording"] if match else text, part, matcher)
            if lock:
                sourced.append(lock)
                continue
            if match and (mana := mana_craft_condition(match["wording"], part, matcher)):
                sourced.append(mana)
                continue
        if match is None:
            if part.strip():
                remaining.append(part)
            continue
        source = SOURCE_CODES[match["source"]]
        condition = matcher.numeric_official_condition(match["wording"])
        if not condition and source == "explicit":
            condition = explicit_scoped_alias(match["wording"], matcher)
        if not condition or condition["domain"] != "official_numeric":
            reasons.append(f"「{part.strip()}」的完整詞綴模板待核對")
            continue
        ids = [key for key in condition["official_ids"] if key.startswith(source+".")]
        if len(ids) != 1 or ids[0].partition(".")[2] not in REVIEWED_BY_SOURCE[source]:
            reasons.append(f"「{part.strip()}」缺少經核對的單一來源 ID")
            continue
        if source == "explicit":
            suffix = ids[0].partition(".")[2]
            is_recovery = suffix in RECOVERY_SUFFIXES
            if condition["value"] <= 0 or (not is_recovery and type(condition["value"]) is not int):
                rule = "正數" if is_recovery else "正整數"
                reasons.append(f"「{part.strip()}」的顯性詞綴數值須為{rule}")
                continue
            if ((is_recovery or suffix in EXPLICIT_PERCENT_SUFFIXES | GEM_LEVEL_SUFFIXES)
                    and condition["operator"] == "max"):
                reasons.append(f"「{part.strip()}」僅設上限時是否排除缺少該詞綴的物品待核對")
                continue
            if suffix in GEM_LEVEL_SUFFIXES:
                condition["unit"] = "level"
            elif is_recovery:
                condition["unit"] = RECOVERY_SUFFIXES[suffix]
        sourced.append(condition | {
            "term": part.strip(), "source": source, "official_ids": ids,
        })
    if not sourced and not reasons:
        return phrase, sourced, reasons
    return "、".join(remaining), sourced, reasons
