#!/usr/bin/env python3
"""Exercise signs and comparators independently of the frozen player holdout."""
import json
from pathlib import Path
import sys

KB = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(KB / "affix-audit"))
from semantic import Matcher

with_cases = [
    ("tw", "−1 最小耐力球", "exact", -1, None, False),
    ("tw", "紫晶戒指 混抗低於−10%", "lt", -10, None, False),
    ("tw", "紫晶戒指 混抗-12至-5%", "range", -12, -5, False),
    ("tw", "紫晶戒指 混抗− 2.5%", "exact", -2.5, None, False),
    ("tw", "紫晶戒指 混抗最多-5%", "max", -5, None, False),
    ("tw", "紫晶戒指 −2.5% 混抗", "exact", -2.5, None, False),
    ("tw", "紫晶戒指 生命至少70 以下", "min", 70, None, True),
    ("tw", "紫晶戒指 混抗-5至−12%", "range", -5, -12, True),
    ("tw", "紅球下限-2至-0.5", "range", -2, -0.5, True),
    ("en", "Amethyst Ring chaos resistance less than -5%", "lt", -5, None, False),
    ("en", "Amethyst Ring life 70 or more", "min", 70, None, False),
    ("en", "Amethyst Ring chaos resistance exactly -4%", "exact", -4, None, False),
]


def main(database):
    matchers = {realm: Matcher(database, realm) for realm in ("tw", "en")}
    evidence = []
    try:
        for realm, phrase, operator, value, upper, confirmation in with_cases:
            result = matchers[realm].match(phrase)
            condition, = result["conditions"]
            actual = (condition["operator"], condition["value"], condition.get("upper"),
                      result["needs_confirmation"])
            assert actual == (operator, value, upper, confirmation), (phrase, result)
            evidence.append({"realm": realm, "phrase": phrase, "actual": result})
    finally:
        for matcher in matchers.values():
            matcher.db.close()
    print(json.dumps({"cases": evidence}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main(Path(sys.argv[1]))
