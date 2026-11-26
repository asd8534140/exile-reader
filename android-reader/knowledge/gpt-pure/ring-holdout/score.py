#!/usr/bin/env python3
"""Score paraphrased player requests on the frozen r6 semantic reference."""
import argparse
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("--reference", type=Path, default=HERE.parent / "affix-audit")
    options = parser.parse_args()
    sys.path.insert(0, str(options.reference))
    from semantic import Matcher

    matcher = Matcher(options.database, "en")
    results = []
    for case in json.loads((HERE / "cases.json").read_text()):
        actual = matcher.match(case["query"])
        observed = [[row["concept"], row["operator"], row.get("value")] for row in actual["conditions"]]
        checks = {
            "base": actual["base"] == case.get("base"),
            "conditions": all(row in observed for row in case["conditions"]) and len(observed) == len(case["conditions"]),
            "confirmation": not actual["needs_confirmation"],
            "leftover": not actual["leftover"],
            "other": all(actual.get(key) == value for key, value in case.get("other", {}).items()),
        }
        results.append({"key": case["key"], "passed": all(checks.values()), "checks": checks, "actual": actual})
    print(json.dumps({"passed": sum(case["passed"] for case in results), "total": len(results),
                      "results": results}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
