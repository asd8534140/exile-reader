"""Parse independently delimited equipment filters for trade previews."""
import json
import math
import re

from match import BLOCK_SEPARATORS, affixes
from trade_identity import ITEM_ENUMS
from trade_stat_sources import SOURCE_PREFIX, parse_sourced_stats

COMPARATOR = affixes.COMPARE.pattern
VALUE = r"[+-]?" + affixes.NUMERIC
LEADING_COMPARISON = rf"(?:(?P<leading>{COMPARATOR})\s*)?"
LIMIT = rf"{LEADING_COMPARISON}(?P<value>{VALUE})"
ENDING = r"(?:\s*(?P<trailing>以上|以下|or more|or less))?"
PERCENT_ENDING = rf"\s*%?{ENDING}"
BASE_DEFENCE_PERCENTILE = "base_defence_percentile"
ITEM_QUALITY = "quality"
UNIDENTIFIED_TIER = "unidentified_tier"
SOCKET_COUNT = "sockets"
ALL_WHITE_SOCKETS = re.compile(r"全部插槽(?:都|皆)?(?:是|為)白色|全白洞|all sockets (?:are )?white")
SOCKET_NUMERALS = {"一": 1, "二": 2, "兩": 2, "三": 3, "四": 4, "五": 5, "六": 6}
SOCKET_LIMIT = rf"{LEADING_COMPARISON}(?P<value>{VALUE}|[一二兩三四五六])"
WEAPON_FIELDS = {
    "pdps": "pdps|physical dps|物理dps|物理每秒傷害|每秒物理傷害",
    "edps": "edps|elemental dps|元素dps|元素每秒傷害|每秒元素傷害",
    "aps": "aps|attacks per second|每秒攻擊次數|每秒攻擊速度",
    "dps": "總dps|總每秒傷害|武器總每秒傷害|total dps|total weapon dps|total damage per second",
}
WEAPON_CRIT = "武器(?:面板)?暴擊機率|weapon critical (?:strike )?chance|weapon crit chance"
MAX_QUALITY = r"(?:最大品質(?:計算)?(?:的)?|滿品質(?:計算)?(?:的)?|(?:maximum|max)[ -]quality\s+)"
DEFENCE_FIELDS = {
    "ar": "護甲(?:值)?|armour",
    "ev": "閃避(?:值)?|evasion(?: rating)?",
    "es": "能量護盾(?:值)?|能盾|energy shield",
    "ward": "保護(?:值)?|ward",
}
SHIELD_BLOCK = "盾牌(?:面板)?格擋(?:率|機率)?|shield block(?: chance)?|shield chance to block"
REQUIREMENT_FIELDS = {
    "lvl": "需求等級|等級需求|穿戴等級|(?:required|equip) level|level requirement",
    "str": "力量需求|需求力量|required strength|strength requirement",
    "dex": "敏捷需求|需求敏捷|required dexterity|dexterity requirement",
    "int": "智慧需求|需求智慧|required intelligence|intelligence requirement",
}
UNQUALIFIED_DEFENCE = re.compile(
    rf"(?:目前|當前|current\s+)?\s*(?:{'|'.join(DEFENCE_FIELDS.values())})\s*{LIMIT}{ENDING}",
    re.I,
)
ITEM_FILTERS = (
    (re.compile(rf"(?:物品等級|物等|item level|ilvl)\s*{LIMIT}{ENDING}", re.I),
     "misc_filters", "ilvl", None),
    (re.compile(rf"{SOCKET_LIMIT}\s*(?:連|连|l|[- ]?link(?:s|ed)?){ENDING}", re.I),
     "socket_filters", "links", 6),
    (re.compile(rf"{SOCKET_LIMIT}\s*(?:孔|洞|插槽|sockets?|s){ENDING}", re.I),
     "socket_filters", SOCKET_COUNT, 6),
    (re.compile(rf"(?:總插槽(?:數量|數)?|插槽數量|total sockets|socket count)\s*{SOCKET_LIMIT}{ENDING}", re.I),
     "socket_filters", SOCKET_COUNT, 6),
    (re.compile(rf"(?:基礎防禦(?:平均)?百分位|基礎百分比|(?:average )?base (?:defen[cs]e )?percentile)\s*{LIMIT}{PERCENT_ENDING}", re.I),
     "armour_filters", BASE_DEFENCE_PERCENTILE, 100),
    (re.compile(rf"(?:實際品質|目前品質|裝備品質|品質|(?:actual |current |item )?quality)\s*{LIMIT}{PERCENT_ENDING}", re.I),
     "misc_filters", ITEM_QUALITY, 2**53 - 1),
    (re.compile(rf"(?:未鑑定階級|裝備掉落階級|unidentified (?:item )?tier)\s*"
                rf"{LEADING_COMPARISON}(?:t\s*)?(?P<value>{VALUE}){ENDING}", re.I),
     "misc_filters", UNIDENTIFIED_TIER, 5),
    (re.compile(rf"(?:{WEAPON_CRIT})\s*{LIMIT}{PERCENT_ENDING}", re.I),
     "weapon_filters", "crit", 100),
    (re.compile(rf"(?:{SHIELD_BLOCK})\s*{LIMIT}{PERCENT_ENDING}", re.I),
     "armour_filters", "block", 100),
) + tuple(
    (re.compile(rf"(?:{labels})\s*{LIMIT}{ENDING}", re.I), "weapon_filters", field, None)
    for field, labels in WEAPON_FIELDS.items()
) + tuple(
    (re.compile(rf"{MAX_QUALITY}\s*(?:{labels})\s*{LIMIT}{ENDING}", re.I),
     "armour_filters", field, None)
    for field, labels in DEFENCE_FIELDS.items()
) + tuple(
    (re.compile(rf"(?:{labels})\s*{LIMIT}{ENDING}", re.I),
     "req_filters", field, 2**53 - 1)
    for field, labels in REQUIREMENT_FIELDS.items()
)


ITEM_OPTION_WORDING = frozenset(label for _, _, labels in ITEM_ENUMS for label in labels)


def is_equipment_clause(label, matcher):
    if (label in ITEM_OPTION_WORDING or ALL_WHITE_SOCKETS.fullmatch(label)
            or any(rule.fullmatch(label) for rule, *_ in ITEM_FILTERS)):
        return True
    if SOURCE_PREFIX.fullmatch(label):
        remainder, stats, reasons = parse_sourced_stats(label, matcher.affixes)
        return not remainder and len(stats) == 1 and not stats[0]["choices"] and not reasons
    return False


def segment_equipment_bounds(phrase, matcher):
    """Split a list only when the equipment identity and known conditions are unique."""
    pieces = []
    for part in BLOCK_SEPARATORS.split(phrase):
        words = list(re.finditer(r"\S+", part))
        if not 2 <= len(words) <= 24 or "\n" in part:
            pieces.append(part)
            continue

        def chunk(left, right):
            return part[words[left].start():words[right - 1].end()]

        starts = [end for end in range(1, len(words))
                  if affixes.clean(chunk(0, end)) in matcher.equipment_labels]
        if not starts:
            pieces.append(part)
            continue
        paths = {len(words): [(len(words),)]}
        for left in range(len(words) - 1, min(starts) - 1, -1):
            candidates = []
            for right in range(left + 1, len(words) + 1):
                if not paths.get(right):
                    continue
                label = affixes.clean(chunk(left, right)).removesuffix("。")
                if is_equipment_clause(label, matcher):
                    candidates.extend((left, *path) for path in paths[right])
                    if len(candidates) > 1:
                        break
            paths[left] = candidates[:2]
        partitions = [(0, *path) for start in starts for path in paths.get(start, ())]
        if len(partitions) == 1:
            pieces.extend(chunk(left, right) for left, right in zip(partitions[0], partitions[0][1:]))
        else:
            pieces.append(part)
    return "、".join(pieces)


def parse_item_bounds(phrase, db, realm):
    remaining, recognized, reasons = [], [], []
    for part in BLOCK_SEPARATORS.split(phrase):
        text = affixes.clean(part).removesuffix("。")
        if ALL_WHITE_SOCKETS.fullmatch(text):
            row = db.execute("""
                SELECT data FROM trade_filters
                WHERE realm=? AND section='socket_filters' AND id='sockets'
            """, (realm,)).fetchone()
            if row and json.loads(row[0]).get("sockets") is True:
                recognized.append({"term": part.strip(), "section": "socket_filters",
                                   "field": SOCKET_COUNT, "bounds": {}, "all_white": True})
            else:
                reasons.append(f"「{part.strip()}」缺少目標服的彩色插槽欄位")
            continue
        for pattern, section, field, maximum in ITEM_FILTERS:
            match = pattern.fullmatch(text)
            if match is None:
                continue
            field_row = db.execute(
                "SELECT data FROM trade_filters WHERE realm=? AND section=? AND id=?",
                (realm, section, field),
            ).fetchone()
            definition = json.loads(field_row[0]) if field_row else {}
            if definition.get("minMax") is not True:
                reasons.append(f"「{part.strip()}」缺少目標服官方上下限欄位")
                break
            if field == BASE_DEFENCE_PERCENTILE and not any(
                name in definition.get("tip", "") for name in ("平均", "averaged")
            ):
                reasons.append(f"「{part.strip()}」缺少已核對的平均基礎防禦口徑")
                break
            if field == "block" and not any(
                name in definition.get("tip", "") for name in ("區域詞綴", "local modifiers")
            ):
                reasons.append(f"「{part.strip()}」缺少已核對的盾牌基礎值及區域詞綴口徑")
                break
            if section == "armour_filters" and field not in (BASE_DEFENCE_PERCENTILE, "block") and not any(
                name in definition.get("tip", "") for name in ("最大品質", "maximum quality")
            ):
                reasons.append(f"「{part.strip()}」缺少已核對的最大品質計算口徑")
                break
            comparison = [affixes.OPERATORS[x] for x in (match["leading"],match["trailing"]) if x]
            try:
                value = SOCKET_NUMERALS.get(match["value"])
                if value is None:
                    value = affixes.numeric(match["value"])
            except ValueError:
                reasons.append(f"「{part.strip()}」的數值超出解析範圍")
                break
            operator = comparison[0] if comparison else "exact" if field in (UNIDENTIFIED_TIER, SOCKET_COUNT) else "min"
            minimum = {ITEM_QUALITY: 0, UNIDENTIFIED_TIER: 2}.get(field, 1)
            if len(set(comparison))>1:
                reasons.append(f"「{part.strip()}」的比較方向衝突")
            elif field == BASE_DEFENCE_PERCENTILE:
                if (not 0 <= value <= maximum or operator in ("gt", "lt")):
                    reasons.append(f"「{part.strip()}」超出 0–100 百分位或需要確認嚴格比較")
                else:
                    bounds = {"min": {"min": value}, "max": {"max": value},
                              "exact": {"min": value, "max": value}}[operator]
                    recognized.append({"term": part.strip(), "section": section, "field": field,
                                       "bounds": bounds, "basis": "average_base_defence_percentile"})
            elif section == "weapon_filters":
                if (isinstance(value, float) and not math.isfinite(value)
                        or not 0 < value <= (maximum or 2**53 - 1) or operator in ("gt", "lt")):
                    reasons.append(f"「{part.strip()}」的武器面板數值或嚴格比較待確認")
                else:
                    bounds = {"min": {"min": value}, "max": {"max": value},
                              "exact": {"min": value, "max": value}}[operator]
                    recognized.append({"term": part.strip(), "section": section,
                                       "field": field, "bounds": bounds})
            elif section == "armour_filters" and (operator in ("gt", "lt") or
                                                   type(value) is not int or value > 2**53 - 1):
                reasons.append(f"「{part.strip()}」的防具面板數值或嚴格比較待確認")
            elif field == ITEM_QUALITY and (value == 0 or (operator == "lt" and value == 1)):
                reasons.append(f"「{part.strip()}」涉及零品質或未顯示品質，市集行為待確認")
            elif type(value) is not int or value<minimum or (maximum is not None and value>maximum):
                reasons.append(f"「{part.strip()}」超出已驗證的整數條件範圍")
            elif (operator=="gt" and value==maximum) or (operator=="lt" and value==minimum):
                reasons.append(f"「{part.strip()}」在此整數範圍內沒有解")
            else:
                bounds = {
                    "min":{"min":value}, "max":{"max":value}, "exact":{"min":value,"max":value},
                    "gt":{"min":value+1},"lt":{"max":value-1},
                }[operator]
                recognized.append({"term":part.strip(),"section":section,"field":field,"bounds":bounds})
            break
        else:
            if part.strip():
                if UNQUALIFIED_DEFENCE.fullmatch(text):
                    reasons.append(f"「{part.strip()}」需確認防具面板是否依最大品質計算")
                remaining.append(part)
    if not recognized and not reasons:
        return phrase, recognized, reasons
    return "、".join(remaining), recognized, reasons
