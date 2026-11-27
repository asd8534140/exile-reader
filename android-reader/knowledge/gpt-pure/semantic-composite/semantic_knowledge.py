"""Evidence-bearing 2–3 gram recall over the existing local catalogue."""
from collections import defaultdict
import json
import re

from match import affixes
from market_recall import MarketStatRecall


def lexical(text):
    return "".join(char for char in affixes.clean(text) if char.isalpha())


def grams(text):
    return {text[i:i + width] for width in (2, 3) for i in range(len(text) - width + 1)}


class KnowledgeIndex:
    def __init__(self, matcher, aliases=True, expand=True, market_recall=False):
        self.entities = {}
        self.postings = defaultdict(set)
        self.terms = {}
        db, realm = matcher.affixes.db, matcher.affixes.realm
        for stat_id, wording in db.execute("SELECT id,text FROM stats WHERE realm=? AND text IS NOT NULL", (realm,)):
            self.add(stat_id, "STAT", wording, "official_snapshot", 1)
        for kind, name, base in db.execute("""
            SELECT DISTINCT kind,name,base FROM items WHERE realm=? AND kind IN ('unique','base') AND name IS NOT NULL
        """, (realm,)):
            self.add(f"{kind}:{name}:{base}", kind.upper(), name, "official_snapshot", 1, base=base)
        for label, item in matcher.equipment.categories.items():
            self.add(item["id"], "SLOT", label, "official_snapshot", 1)
        for code, label in db.execute("""
            SELECT id,text FROM static WHERE realm=? AND type='Currency' AND text IS NOT NULL
        """, (realm,)):
            self.add(f"currency:{code}", "CURRENCY", label, "official_snapshot", 1)
        if aliases:
            for label, concept in matcher.affixes.aliases.items():
                ids = [key for key in concept.get("ids", ()) if key in self.entities]
                if len(ids) == 1:
                    self.add(ids[0], "STAT", label, "affix_concept", 0.9)
                    self.entities[ids[0]]["valueKind"] = concept["measure"]
                elif expand:
                    alternatives = list(ids)
                    for key in concept.get("choices", ()):
                        alternatives.extend(matcher.affixes.by_key.get(key, {}).get("ids", ()))
                    self.add(f"concept:{concept['key']}", "STAT", label, "affix_concept", 0.8,
                             expands_to=sorted({item for item in alternatives if item in self.entities}))
            for alias, target, source in db.execute("""
                SELECT alias,target,source FROM terms WHERE alias IS NOT NULL AND target IS NOT NULL
            """):
                if target in self.entities:
                    self.add(target, self.entities[target]["type"], alias, source, 0.6)
        for stat_id, group in db.execute("""
            SELECT j.value,min(p.affix_group)
            FROM affix_pool p JOIN json_each(p.verified_trade_ids) j
            WHERE p.affix_group IS NOT NULL AND p.affix_group<>''
            GROUP BY j.value HAVING count(DISTINCT p.affix_group)=1
        """):
            if stat_id in self.entities:
                self.entities[stat_id]["statGroup"] = group
        self.terms = {key: [(name, normalized, grams(normalized)) for name in row["names"]
                            if (normalized := lexical(name["text"]))]
                      for key, row in self.entities.items()}
        self.market = MarketStatRecall(self.entities) if market_recall else None

    def add(self, key, kind, text, source, weight, base=None, expands_to=None):
        if not lexical(text):
            return
        entity = self.entities.setdefault(key, {
            "id": key, "type": kind, "names": [],
            "slot": ["RANGE"] if kind == "STAT" else ["PRICE"] if kind == "CURRENCY" else ["ITEM_SCOPE"],
            "base": base, "statGroup": None, "polarity": None,
            "valueKind": "percent" if "#%" in text else None,
            "exclusiveWith": [], "expandsTo": expands_to or [],
        })
        evidence = {"text": text, "source": source or "catalogue", "weight": weight}
        if evidence not in entity["names"]:
            entity["names"].append(evidence)
        for gram in grams(lexical(text)):
            self.postings[gram].add(key)

    def recall(self, text, expected_type=None, limit=20):
        query = lexical(text)
        tokens = grams(query)
        if not tokens:
            return []
        candidates = set().union(*(self.postings.get(token, ()) for token in tokens))
        ranked = []
        for key in candidates:
            item = self.entities[key]
            best = (0, 0, 0, "")
            for name, normalized, tokens_for_name in self.terms[key]:
                shared = len(tokens & tokens_for_name)
                if not shared:
                    continue
                recall = shared / len(tokens | tokens_for_name)
                exact = normalized == query
                rank = recall * name["weight"] + (0.3 if exact else 0)
                best = max(best, (rank, recall, name["weight"], name["text"]))
            if not best[0]:
                continue
            type_bonus = 0.15 if item["type"] == expected_type else 0
            ranked.append({
                "entity": item, "score": round(best[0] + type_bonus, 4),
                "evidence": {"gram_similarity": round(best[1], 4), "source_weight": best[2],
                             "matched_name": best[3], "type_bonus": type_bonus},
                "recall_only": True,
            })
        baseline = sorted(ranked, key=lambda row: (-row["score"], row["entity"]["id"]))[:limit]
        if self.market is None or expected_type != "STAT":
            return baseline
        exact = next((candidate for candidate in baseline
                      if candidate["entity"]["type"] == "STAT"
                      and lexical(candidate["evidence"]["matched_name"]) == query), None)
        if exact:
            return baseline
        extra = [{"entity": self.entities[stat_id], "score": score,
                  "evidence": {"method": "market_subsequence", "all_tokens": all_tokens,
                               "matched_name": name}, "recall_only": True}
                 for stat_id, all_tokens, score, name in self.market.search(text, min(5, limit))]
        seen = {candidate["entity"]["id"] for candidate in extra}
        return (extra + [candidate for candidate in baseline if candidate["entity"]["id"] not in seen])[:limit]
