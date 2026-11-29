"""Recognize an explicit maximum, minimum or exact listed price in one currency."""
import json
import math
import re

from match import BLOCK_SEPARATORS, affixes
from trade_item_bounds import LIMIT

CURRENCIES = {
    "c": "chaos", "chaos": "chaos", "chaos orb": "chaos", "chaos orbs": "chaos", "混沌石": "chaos",
    "d": "divine", "divine": "divine", "divines": "divine", "divine orb": "divine",
    "divine orbs": "divine", "神聖石": "divine",
    "e": "exalted", "exalted": "exalted", "exalted orb": "exalted", "exalted orbs": "exalted",
    "崇高石": "exalted",
}
UNIT = "|".join(re.escape(unit) for unit in sorted(CURRENCIES, key=lambda unit: (-len(unit), unit)))
REVIEWED_PRICE = re.compile(
    rf"(?:直購價|標價|buyout price|listed price)\s*:?\s*{LIMIT}(?![\d.])"
    rf"\s*(?P<currency>{UNIT})(?![a-z])(?:\s*(?P<trailing>以上|以下|內|or more\b|or less\b))?"
)
SECTION = "trade_filters"
FIELD = "price"


def price_condition(found, db, realm):
    operators = {"max" if token == "內" else affixes.OPERATORS[token]
                 for token in (found["leading"], found["trailing"]) if token}
    if len(operators) != 1 or operators & {"lt", "gt"}:
        return None, "價格需要明示且一致的含端點比較"
    amount = affixes.numeric(found["value"])
    if amount <= 0 or (isinstance(amount, float) and not math.isfinite(amount)):
        return None, "價格需要有效的正數"
    currency = CURRENCIES[found["currency"]]
    row = db.execute(
        "SELECT data FROM trade_filters WHERE realm=? AND section=? AND id=?",
        (realm, SECTION, FIELD),
    ).fetchone()
    data = json.loads(row[0]) if row else {}
    options = data.get("option", {}).get("options", ())
    if not data.get("minMax") or not any(item["id"] == currency for item in options):
        return None, "目標服快照未核對該價格通貨及數值欄位"
    operator = operators.pop()
    bounds = {"min": amount, "max": amount} if operator == "exact" else {operator: amount}
    return {"option": currency, "bounds": bounds}, None


def parse_trade_prices(phrase, db, realm):
    remaining, prices, reasons = [], [], []
    for clause in BLOCK_SEPARATORS.split(phrase):
        match = REVIEWED_PRICE.fullmatch(affixes.clean(clause).removesuffix("。"))
        if not match:
            remaining.append(clause)
            continue
        price, reason = price_condition(match, db, realm)
        if reason:
            reasons.append(reason)
        else:
            prices.append(price | {"term": clause.strip()})
    return "、".join(remaining) if prices or reasons else phrase, prices, reasons
