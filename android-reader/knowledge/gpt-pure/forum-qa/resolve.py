#!/usr/bin/env python3
"""Offline reference for a shared parser's normalized facts. Does not submit trade requests."""
import argparse
import json
from pathlib import Path

DATA = Path(__file__).with_name("rules.json")


def resolve(context, rules):
    matches = []
    missing = {}
    for rule in rules:
        conditions = rule["when"]
        if context.get("intent") not in conditions["intent"]:
            continue
        if any(key in context and context[key] not in values for key, values in conditions.items()):
            continue
        required = [key for key in conditions if key not in context]
        if required:
            missing[rule["id"]] = required
            continue
        matches.append({key: rule[key] for key in ("id", "outcome", "answer", "sources")})
    return {
        "facts": matches,
        "needs_confirmation": not matches or bool(missing),
        "missing_by_rule": missing,
        "trade_json": None,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("context", type=json.loads, help="Normalized context as JSON")
    args = parser.parse_args()
    if not isinstance(args.context, dict):
        parser.error("context must be an object")
    print(json.dumps(resolve(args.context, json.loads(DATA.read_text())["rules"]),
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
