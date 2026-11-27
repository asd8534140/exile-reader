"""Parse independently delimited integer equipment filters for trade previews."""
import json
import re

from match import BLOCK_SEPARATORS, affixes

COMPARATOR = affixes.COMPARE.pattern
VALUE = r"[+-]?[0-9]+(?:\.[0-9]+)?"
LIMIT = rf"(?:(?P<leading>{COMPARATOR})\s*)?(?P<value>{VALUE})"
ENDING = r"(?:\s*(?P<trailing>以上|以下|or more|or less))?"
ITEM_FILTERS = (
    (re.compile(rf"(?:物品等級|物等|item level|ilvl)\s*{LIMIT}{ENDING}", re.I),
     "misc_filters", "ilvl", None),
    (re.compile(rf"{LIMIT}\s*(?:連|连|l|[- ]?link(?:s|ed)?){ENDING}", re.I),
     "socket_filters", "links", 6),
)


def parse_item_bounds(phrase, db, realm):
    remaining, recognized, reasons = [], [], []
    for part in BLOCK_SEPARATORS.split(phrase):
        text = affixes.clean(part).removesuffix("。")
        for pattern, section, field, maximum in ITEM_FILTERS:
            match = pattern.fullmatch(text)
            if match is None:
                continue
            field_row = db.execute(
                "SELECT data FROM trade_filters WHERE realm=? AND section=? AND id=?",
                (realm, section, field),
            ).fetchone()
            if not field_row or json.loads(field_row[0]).get("minMax") is not True:
                reasons.append(f"「{part.strip()}」缺少目標服官方上下限欄位")
                break
            comparison = [affixes.OPERATORS[x] for x in (match["leading"],match["trailing"]) if x]
            value = affixes.numeric(match["value"])
            operator = comparison[0] if comparison else "min"
            if len(set(comparison))>1:
                reasons.append(f"「{part.strip()}」的比較方向衝突")
            elif type(value) is not int or value<1 or (maximum is not None and value>maximum):
                reasons.append(f"「{part.strip()}」超出已驗證的整數條件範圍")
            elif (operator=="gt" and value==maximum) or (operator=="lt" and value==1):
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
                remaining.append(part)
    if not recognized and not reasons:
        return phrase, recognized, reasons
    return "、".join(remaining), recognized, reasons
