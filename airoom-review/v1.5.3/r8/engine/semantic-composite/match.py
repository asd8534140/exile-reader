#!/usr/bin/env python3
"""Combine equipment conditions with version-locked official grant wording."""
import argparse
from collections import defaultdict
import importlib.util
import json
from pathlib import Path
import re

from equipment_scope import EquipmentScope

KB = Path(__file__).resolve().parent.parent


def load(name, relative):
    spec = importlib.util.spec_from_file_location(name, KB / relative)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


affixes = load("affix_reference", "affix-audit/semantic.py")
aspects = load("aspect_reference", "aspect-affix/aspects.py")

SPLIT = re.compile(r"[、，；;\n]|(?<!\d),|,(?!\d)")
BLOCK_SEPARATORS = re.compile(r"[、；;]")
TRADE_COMMA = re.compile(r"(?<!\d)[,，]|[,，](?!\d)")
GROUPED = re.compile(
    r"加權(?:總和|總分)|任一(?:項|條)|或者?|\b(?:weighted\s+sum|either)\b|"
    r"\bor\b(?!\s+(?:more|less)\b)", re.I
)
NEGATIVE_SCOPE = re.compile(r"不要|不需要|不含|不包含|不計入|排除|沒有|没有|不是|\b(?:exclude|excluding|without|not)\b", re.I)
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
        self.equipment = EquipmentScope(self.affixes.db, realm)
        self.equipment_labels = set(self.equipment.categories) | {label for label, _ in self.affixes.bases}
        names = self.affixes.db.execute(
            "SELECT DISTINCT name FROM items WHERE realm=? AND kind='unique' AND name IS NOT NULL", (realm,),
        ).fetchall()
        self.equipment_labels.update(affixes.clean(row[0]) for row in names)
        self.comma_names = [
            re.compile(r"(?<!\w)" + re.escape(row[0]) + r"(?!\w)", re.I) for row in names
            if "," in row[0] or "，" in row[0]
        ]

    def trade_clause_text(self, phrase, protected_patterns=()):
        """Admit comma-delimited trade fields while preserving catalogue wording."""
        if not TRADE_COMMA.search(phrase):
            return phrase
        pieces = []
        for part in BLOCK_SEPARATORS.split(phrase):
            if ("\n" in part or not TRADE_COMMA.search(part)
                    or self.affixes.numeric_official_condition(affixes.clean(part))):
                pieces.append(part)
                continue
            protected = [found.span() for name in self.comma_names for found in name.finditer(part)]
            protected.extend(found.span() for pattern in protected_patterns for found in pattern.finditer(part))
            cursor = 0
            for comma in TRADE_COMMA.finditer(part):
                if any(start <= comma.start() < end for start, end in protected):
                    continue
                pieces.append(part[cursor:comma.start()])
                cursor = comma.end()
            pieces.append(part[cursor:])
        return "、".join(pieces)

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
        plain = phrase.rstrip()
        effects, supports, residual, unhandled = [], [], [], []
        categories = {}
        if self.affixes.multiline_official_condition(plain):
            blocks = [(plain, True)]
        elif "\n" in plain:
            blocks = [(part, bool(self.affixes.multiline_official_condition(part)))
                      for part in BLOCK_SEPARATORS.split(plain)]
            if not blocks[-1][1]:
                trailing, _ = blocks[-1]
                blocks[-1] = (trailing.removesuffix("。"), False)
                plain = plain.removesuffix("。")
        else:
            plain = plain.removesuffix("。")
            blocks = [(plain, False)]
        if GROUPED.search("、".join(part for part, official in blocks if not official)):
            result = empty()
            unhandled.append({"text":phrase,"reason":"weighted_or_alternative_scope"})
        else:
            parts = ((part, official)
                     for block, official in blocks for part in ([block] if official else SPLIT.split(block)))
            for part, official in parts:
                text = part.strip()
                if not text:
                    continue
                if official:
                    residual.append(text)
                    continue
                if NEGATIVE_SCOPE.search(NEGATIVE_COMPARISONS.sub("", text)):
                    unhandled.append({"text":text,"reason":"exclusion_scope"})
                    continue
                category, text = self.equipment.split_category(text)
                if category:
                    categories[category["id"]] = category
                if not text:
                    continue
                if (effect := self.lookup_grant(text)) is not None:
                    effects.append(effect)
                elif (support := self.equipment.support(text)) is not None:
                    supports.append(support)
                else:
                    residual.append(text)
            consumed = bool(effects or supports or categories or unhandled)
            if residual:
                cleaned = "、".join(residual) if consumed else plain
                result = self.affixes.match(cleaned)
            else:
                result = empty() if consumed else self.affixes.match(plain)
        if unhandled:
            result["reasons"].append("加權、排除或選項條件需要確認作用範圍")
        if any(len(effect["official_ids"]) > 1 for effect in effects):
            result["reasons"].append("同一授予技能描述指向多個官方效果")
        if any(len(support["source_candidates"]) > 1 for support in supports):
            result["reasons"].append("請確認需要裝備內建輔助、灌注輔助或任一來源")
        levels = defaultdict(set)
        for support in supports:
            if support["requested_level"] is not None:
                for source in support["source_candidates"]:
                    for stat_id in source["official_ids"]:
                        levels[stat_id].add(support["requested_level"])
        if any(len(requested)>1 for requested in levels.values()):
            result["reasons"].append("同一輔助又指定不同等級，請確認")
        if len(categories)>1 or (categories and result["base_candidates"]):
            result["reasons"].append("裝備類別與指定基底的關係需核對")
        result["needs_confirmation"] = bool(result["reasons"])
        result["item_categories"] = list(categories.values())
        result["granted_skills"] = effects
        for support in supports:
            evidence = self.equipment.support_pool_evidence(self.affixes.db, result["base"], support)
            if evidence:
                support["hybrid_pool_evidence"] = evidence
        result["socketed_supports"] = supports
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
