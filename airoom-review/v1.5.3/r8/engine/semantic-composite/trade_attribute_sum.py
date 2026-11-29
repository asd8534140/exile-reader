"""Recognize a cross-attribute sum without assuming a trade group contract."""
import re

from match import BLOCK_SEPARATORS, affixes
from trade_item_bounds import LIMIT, ENDING

COMPONENTS = (
    ("strength", "pseudo.pseudo_total_strength"),
    ("dexterity", "pseudo.pseudo_total_dexterity"),
    ("intelligence", "pseudo.pseudo_total_intelligence"),
)
ATTRIBUTE_LIST_TEXT = r"sum of strength(?:[,，]\s*|\s+)dexterity(?:[,，]\s*|\s+)and intelligence"
ATTRIBUTE_LIST = re.compile(rf"\b{ATTRIBUTE_LIST_TEXT}\b", re.I)
SUM_CLAUSE = re.compile(
    rf"(?:力敏智(?:合計|總和|加總)|三項屬性(?:合計|總和|加總)|"
    rf"{ATTRIBUTE_LIST_TEXT}|sum of the three attributes)\s*{LIMIT}(?![\d.]){ENDING}"
)


def attribute_sum_condition(found, clause, db, realm):
    operators = {affixes.OPERATORS[token] for token in (found["leading"], found["trailing"]) if token}
    value = affixes.numeric(found["value"])
    condition = {"text": clause, "reason": "cross_attribute_trade_group_unverified"}
    if len(operators) > 1 or type(value) is not int:
        condition["reason"] = "cross_attribute_threshold_unconfirmed"
    else:
        condition.update(operator=next(iter(operators), "min"), value=value, unit="flat")
    candidates = []
    for concept, stat_id in COMPONENTS:
        row = db.execute("SELECT text FROM stats WHERE realm=? AND id=?", (realm, stat_id)).fetchone()
        if row:
            candidates.append({"concept": concept, "official_id": stat_id, "wording": row[0], "weight": 1})
    condition["component_candidates"] = candidates
    return condition


def parse_attribute_sums(phrase, db, realm):
    remaining, unresolved = [], []
    for part in BLOCK_SEPARATORS.split(phrase):
        clause = part.strip()
        found = SUM_CLAUSE.fullmatch(affixes.clean(clause).removesuffix("。"))
        if not found:
            remaining.append(part)
            continue
        unresolved.append(attribute_sum_condition(found, clause, db, realm))
    return ("、".join(remaining) if unresolved else phrase), unresolved
