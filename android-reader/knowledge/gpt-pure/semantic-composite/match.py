#!/usr/bin/env python3
"""Combine equipment conditions with version-locked official grant wording."""
import argparse
from collections import defaultdict
import importlib.util
import json
from pathlib import Path
import re

KB = Path(__file__).resolve().parent.parent


def load(name, relative):
    spec = importlib.util.spec_from_file_location(name, KB / relative)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


affixes = load("affix_reference", "affix-audit/semantic.py")
aspects = load("aspect_reference", "aspect-affix/aspects.py")

SPLIT = re.compile(r"[、，；;\n]|(?<!\d),|,(?!\d)")
GROUPED = re.compile(
    r"加權(?:總和|總分)|任一(?:項|條)|或者?|\b(?:weighted\s+sum|either)\b|"
    r"\bor\b(?!\s+(?:more|less)\b)", re.I
)
NEGATIVE_SCOPE = re.compile(r"不要|不含|不包含|不計入|排除|\b(?:exclude|excluding|without|not)\b", re.I)
NEGATIVE_COMPARISONS = re.compile(r"\bnot\s+(?:less|greater|more)\s+than\b", re.I)
GRANT_EN = re.compile(r"grants level # (.+)")
GRANT_TW = re.compile(r"賦予等級 # 的 (.+)")


def empty():
    return {"base":None, "base_candidates":[], "conditions":[], "intent":"search",
            "source_conditions":[], "leftover":"", "needs_confirmation":False, "reasons":[]}


def possible_grants(db):
    terms = defaultdict(set)
    for stat_id, realm, text in db.execute("""
        SELECT DISTINCT s.id,s.realm,s.text FROM stats s
        JOIN affix_grant_wording_link l ON l.effect_id=s.id
    """):
        grammar = GRANT_EN if realm == "en" else GRANT_TW
        if found := grammar.fullmatch(aspects.normalized(text)):
            terms[realm, found[1]].add(stat_id)
    return terms


class CompositeMatcher:
    def __init__(self, database, realm):
        self.affixes = affixes.Matcher(database, realm)
        self.keys = possible_grants(self.affixes.db)

    def lookup_grant(self, phrase):
        text = aspects.normalized(phrase)
        strength = r"(?P<level>[1-9][0-9]*)"
        patterns = (
            ("tw", rf"(?:賦予|授予|附帶)\s*(?:等級\s*{strength}\s*的?\s*)?(?P<name>.+)"),
            ("en", rf"(?:grants?|granted)\s+(?:level\s+{strength}\s+)?(?P<name>.+)")
        )
        for realm, pattern in patterns:
            if (found := re.fullmatch(pattern, text)) is None:
                continue
            ids = self.keys.get((realm, found["name"]), set())
            if not ids:
                continue
            level = int(found["level"]) if found["level"] else None
            return {"kind":"item_granted_skill","term":found["name"],"official_ids":sorted(ids),
                    "operator":"present" if level is None else "exact","skill_level":level}
        if aspect := aspects.lookup(self.affixes.db, text):
            return {"kind":"item_granted_skill","term":text,"official_ids":[aspect["stat_id"]],
                    **aspect["condition"],"source_profiles":aspect["source_profiles"]}
        return None

    def match(self, phrase):
        parts = SPLIT.split(phrase)
        effects, residual, unhandled = [], [], []
        if GROUPED.search(phrase):
            result = empty()
            unhandled.append({"text":phrase,"reason":"weighted_or_alternative_scope"})
        else:
            for part in parts:
                text = part.strip()
                if not text:
                    continue
                if NEGATIVE_SCOPE.search(NEGATIVE_COMPARISONS.sub("", text)):
                    unhandled.append({"text":text,"reason":"exclusion_scope"})
                    continue
                if (effect := self.lookup_grant(text)) is None:
                    residual.append(text)
                else:
                    effects.append(effect)
            if residual:
                cleaned = "、".join(residual) if effects or unhandled else phrase
                result = self.affixes.match(cleaned)
            else:
                result = empty() if effects or unhandled else self.affixes.match(phrase)
        if unhandled:
            result["reasons"].append("加權、排除或選項條件需要確認作用範圍")
        if any(len(effect["official_ids"]) > 1 for effect in effects):
            result["reasons"].append("同一授予技能描述指向多個官方效果")
        result["needs_confirmation"] = bool(result["reasons"])
        result["granted_skills"] = effects
        result["unresolved_groups"] = unhandled
        return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database",type=Path)
    parser.add_argument("phrase")
    parser.add_argument("--realm",choices=("tw","en"), default="tw")
    args = parser.parse_args()
    matcher = CompositeMatcher(args.database,args.realm)
    try:
        print(json.dumps(matcher.match(args.phrase),ensure_ascii=False,indent=2))
    finally:
        matcher.affixes.db.close()


if __name__ == "__main__":
    main()
