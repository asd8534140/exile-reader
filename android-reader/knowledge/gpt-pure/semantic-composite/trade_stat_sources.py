"""Resolve a locally scoped source on reviewed numeric official wordings."""
import re

from match import BLOCK_SEPARATORS, affixes

SOURCE_PREFIX = re.compile(
    r"(?P<source>破裂詞綴|工藝詞綴|fractured affix|crafted affix)(?:\s*:\s*|\s+)(?P<wording>.+)"
)
SOURCE_CODES = {
    "破裂詞綴": "fractured", "fractured affix": "fractured",
    "工藝詞綴": "crafted", "crafted affix": "crafted",
}
REVIEWED_SUFFIXES = frozenset(("stat_3299347043", "stat_1509134228", "stat_681332047"))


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
        if len(ids) != 1 or ids[0].partition(".")[2] not in REVIEWED_SUFFIXES:
            reasons.append(f"「{part.strip()}」缺少經核對的單一來源 ID")
            continue
        sourced.append(condition | {
            "term": part.strip(), "source": source, "official_ids": ids,
        })
    if not sourced and not reasons:
        return phrase, sourced, reasons
    return "、".join(remaining), sourced, reasons
