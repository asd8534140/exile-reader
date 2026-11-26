#!/usr/bin/env python3
"""Base-specific extensions to the frozen r5 semantic reference."""
import argparse
import importlib.util
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("affix_r5", HERE.parent / "affix-audit" / "semantic.py")
r5 = importlib.util.module_from_spec(spec)
spec.loader.exec_module(r5)

MINIMUM_ENDURANCE_IDS = ("crafted.stat_3706959521", "explicit.stat_3706959521")
UNRESOLVED_SOURCE = "請確認特殊來源套用在哪一條詞綴"


class BaseMatcher(r5.Matcher):
    def __init__(self, database, realm):
        super().__init__(database, realm)
        self.has_base_sources = self.db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='base_affix_source'"
        ).fetchone() is not None

    def sources(self, base_en, stat_ids):
        if not base_en or not self.has_base_sources:
            return []
        rows = self.db.execute(
            """SELECT DISTINCT method,data FROM base_affix_source
               WHERE base_en=? AND stat_id IN (SELECT value FROM json_each(?)) ORDER BY method,data""",
            (base_en, json.dumps(stat_ids))
        )
        return [{"method": row["method"], **json.loads(row["data"])} for row in rows]

    def describe(self, stat_id, base_en=None):
        result = super().describe(stat_id, base_en)
        if result is not None:
            result["base_source_evidence"] = self.sources(base_en, [stat_id])
        return result

    def match(self, input_text):
        result = super().match(input_text)
        if not self.has_base_sources:
            return result
        base_en = result["base"]
        if base_en and self.realm == "tw":
            names = self.db.execute(
                "SELECT en FROM paired_entities WHERE kind='base' AND tw=?", (base_en,)
            ).fetchall()
            base_en = names[0][0] if len(names) == 1 else None
        for condition in result["conditions"]:
            if condition["concept"] == "minimum_endurance":
                self.add_endurance_source(result, condition, base_en)
            elif "tier" in condition and result["intent"] == "search":
                # A trade stat ID can describe the same value from more than one tier or pool.
                result["reasons"].append("指定實際詞綴階級，交易詞綴 ID 本身無法確認")
        result["needs_confirmation"] = bool(result["reasons"])
        result["reasons"] = list(dict.fromkeys(result["reasons"]))
        return result

    def add_endurance_source(self, result, condition, base_en):
        evidence = self.sources(base_en, MINIMUM_ENDURANCE_IDS)
        if not evidence:
            return
        condition["base_source_evidence"] = evidence
        conditions = result["conditions"]
        sources = result["source_conditions"]
        # With multiple possible targets, preserve the original unresolved qualifier.
        if (len(conditions) == len(sources) == 1 and sources[0]["source"] == "crafted"
                and result["intent"] == "search"
                and set(result["reasons"]) == {UNRESOLVED_SOURCE}):
            sources[0]["applies_to"] = condition["concept"]
            condition.update(domain="bench_crafted", official_ids=[MINIMUM_ENDURANCE_IDS[0]])
            result["reasons"].remove(UNRESOLVED_SOURCE)
            return
        condition.update(domain="base_source_needs_selection", official_ids=[])
        result["reasons"].append("請確認最小耐力球的來源，工藝台與隱匿詞綴使用不同條件")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("text")
    parser.add_argument("--realm", choices=("tw", "en"), default="tw")
    parser.add_argument("--mode", choices=("match", "describe"), default="match")
    parser.add_argument("--base-en")
    args = parser.parse_args()
    matcher = BaseMatcher(args.database, args.realm)
    try:
        result = (matcher.match(args.text) if args.mode == "match"
                  else matcher.describe(args.text, args.base_en))
        print(json.dumps(result, ensure_ascii=False, indent=2))
    finally:
        matcher.db.close()


if __name__ == "__main__":
    main()
