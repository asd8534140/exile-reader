"""Resolve a locally scoped source on reviewed numeric official wordings."""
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
REVIEWED_BY_SOURCE = {
    "fractured": REVIEWED_FRACTURED_CRAFTED,
    "crafted": REVIEWED_FRACTURED_CRAFTED,
    "explicit": frozenset(("stat_1379411836",)),
}


def parse_sourced_stats(phrase, matcher):
    remaining, sourced, reasons = [], [], []
    for part in BLOCK_SEPARATORS.split(phrase):
        match = SOURCE_PREFIX.fullmatch(affixes.clean(part).removesuffix("。"))
        if match is None:
            if part.strip():
                remaining.append(part)
            continue
        source = SOURCE_CODES[match["source"]]
        condition = matcher.numeric_official_condition(match["wording"])
        if not condition or condition["domain"] != "official_numeric":
            reasons.append(f"「{part.strip()}」的完整詞綴模板待核對")
            continue
        ids = [key for key in condition["official_ids"] if key.startswith(source+".")]
        if len(ids) != 1 or ids[0].partition(".")[2] not in REVIEWED_BY_SOURCE[source]:
            reasons.append(f"「{part.strip()}」缺少經核對的單一來源 ID")
            continue
        if source == "explicit" and (type(condition["value"]) is not int or condition["value"] <= 0):
            reasons.append(f"「{part.strip()}」的顯性全能力數值須為正整數")
            continue
        sourced.append(condition | {
            "term": part.strip(), "source": source, "official_ids": ids,
        })
    if not sourced and not reasons:
        return phrase, sourced, reasons
    return "、".join(remaining), sourced, reasons
