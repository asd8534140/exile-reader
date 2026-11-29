"""Read built-in support and equipment category candidates from frozen trade data."""
from collections import defaultdict
import json
import re
import unicodedata

CATEGORY_IDS = {
    "weapon.bow", "armour.chest", "armour.boots", "armour.gloves",
    "armour.helmet", "armour.shield", "armour.quiver", "accessory.amulet", "accessory.ring",
    "accessory.belt", "weapon.wand", "jewel",
}
PREFIX = r"(?:(?:幫我找|帮我找|想找|找)\s*)?"
SUPPORT_WORDING = {
    ("tw", "socketed"): r"插槽中的寶石被等級\s*#\s*的\s*(.+?)\s+輔助",
    ("en", "socketed"): r"socketed gems are supported by level # (.+)",
    ("tw", "imbued"): r"被等級\s*1\s*的\s*(.+)",
    ("en", "imbued"): r"supported by level 1 (.+)",
}
REQUESTS = [
    ("tw", None, PREFIX + r"(?:自帶|內建)\s*(?:等級\s*(?P<level>[1-9]\d*)\s*的?\s*)?(?P<skill>.+)"),
    ("tw", "socketed", r"插槽中的寶石被等級\s*(?P<level>[1-9]\d*)\s*的\s*(?P<skill>.+)"),
    ("en", None, r"(?:(?:please\s+)?find\s+)?(?:built-in|built in)\s+(?:level\s+(?P<level>[1-9]\d*)\s+)?(?P<skill>.+)"),
    ("en", "socketed", r"socketed gems are supported by level\s+(?P<level>[1-9]\d*)\s+(?P<skill>.+)"),
    ("en", "imbued", r"imbued with\s+(?P<skill>.+)"),
]


def normalize(text):
    return " ".join(unicodedata.normalize("NFKC", text).casefold().split())


def support_key(text, realm):
    text = normalize(text)
    if realm == "tw":
        return re.sub(r"(?:輔助)+$", "", "".join(text.split()))
    return text.removesuffix(" support")


class EquipmentScope:
    def __init__(self, db, realm):
        self.realm = realm
        self.supports = defaultdict(lambda: defaultdict(set))
        self.wordings = {}
        for row in db.execute("""
            SELECT s.id,s.text FROM stats s
            WHERE s.realm=? AND (
                s.id GLOB 'explicit.indexable_support_*' OR s.id GLOB 'explicit.effect_*'
                OR s.id GLOB 'imbued.pseudo_built_in_support|*')
            AND EXISTS(SELECT 1 FROM stats other WHERE other.id=s.id AND other.realm=?)
        """, (realm, "en" if realm=="tw" else "tw")):
            scope = "imbued" if row["id"].startswith("imbued.") else "socketed"
            wording = SUPPORT_WORDING[realm, scope]
            if found := re.fullmatch(wording, normalize(row["text"])):
                key = support_key(found[1], realm)
                self.supports[key][scope].add(row["id"])
                self.wordings[row["id"]] = (key, scope, row["text"])
        self.categories = self.read_categories(db, realm)

    @staticmethod
    def read_categories(db, realm):
        data = db.execute("""
            SELECT data FROM trade_filters
            WHERE realm=? AND section='type_filters' AND id='category'
        """, (realm,)).fetchone()
        options = json.loads(data[0])["option"]["options"] if data else []
        categories = {normalize(item["text"]):item for item in options if item["id"] in CATEGORY_IDS}
        aliases = {"tw": (("任何珠寶", "珠寶"), ("盾", "盾牌")), "en": (("any jewel", "jewel"),)}
        for formal, common in aliases.get(realm, ()):
            if formal in categories:
                categories.setdefault(common, categories[formal])
        return categories

    def explain_support(self, stat_id):
        if stat_id not in self.wordings:
            return None
        key, scope, wording = self.wordings[stat_id]
        return {"stat_id":stat_id,"wording":wording,"scope":scope,
                "related_scopes":sorted(self.supports[key])}

    def support(self, clause):
        text = normalize(clause)
        for realm, scope, pattern in REQUESTS:
            if realm != self.realm or (found := re.fullmatch(pattern, text)) is None:
                continue
            level_text = found.groupdict().get("level")
            level = int(level_text) if level_text else None
            key = support_key(found["skill"], realm)
            candidate_groups = self.supports.get(key, {})
            sources = [
                {"scope":kind,"official_ids":sorted(ids),
                 "catalog_level":1 if kind=="imbued" else None}
                for kind, ids in sorted(candidate_groups.items())
                if (scope is None or kind==scope) and (kind!="imbued" or level in (None,1))
            ]
            if sources:
                return {"kind":"item_support","term":found["skill"],"requested_level":level,
                        "level_operator":"exact" if level is not None else "present",
                        "source_candidates":sources, "clause":clause.strip()}
        return None

    def support_pool_evidence(self, db, base, support):
        """Describe a reviewed hybrid pool without resolving competing trade IDs."""
        if not db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_support_hybrid'"
        ).fetchone():
            return []
        ids = [key for group in support["source_candidates"] if group["scope"] == "socketed"
               for key in group["official_ids"] if key.startswith("explicit.effect_")]
        tag_row = None
        if base and db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_verified_base_tags'"
        ).fetchone():
            tag_row = db.execute(
                "SELECT tags FROM affix_verified_base_tags WHERE (CASE ? WHEN 'tw' THEN base_tw ELSE base_en END)=?",
                (self.realm, base),
            ).fetchone()
        base_tags = set(json.loads(tag_row[0])) if tag_row else set()
        evidence = []
        for stat_id in ids:
            rows = db.execute("""
                SELECT h.mod_id,h.support_level,h.local_damage_id,h.damage_min,h.damage_max,
                       p.side,p.item_level,p.spawn_tags,p.spawn_weights
                FROM affix_support_hybrid h JOIN affix_pool p ON p.source=h.source AND p.id=h.mod_id
                WHERE h.support_id=? AND (? IS NULL OR h.support_level=?)
                ORDER BY h.support_level,h.mod_id
            """, (stat_id, support["requested_level"], support["requested_level"]))
            for mod, level, damage_id, low, high, side, item_level, tags, weights in rows:
                positive = [tag for tag, weight in zip(json.loads(tags), json.loads(weights))
                            if int(weight) > 0]
                # In this pool an influence-specific key encodes both the base and influence.
                matching = [tag for tag in positive
                            if tag.endswith(("_shaper", "_elder")) and tag.rsplit("_", 1)[0] in base_tags]
                evidence.append({
                    "stat_candidate": stat_id, "mod_id": mod, "side": side, "support_level": level,
                    "item_level_min": item_level, "local_physical_damage_id": damage_id,
                    "local_physical_damage_range": [low, high], "positive_spawn_tags": positive,
                    "verified_base_tags": sorted(base_tags), "matching_positive_spawn_tags": matching,
                })
        return evidence

    def split_category(self, clause):
        # A category is accepted only as a whole clause or a clearly introduced suffix.
        text = clause.strip()
        label = normalize(text)
        if label in self.categories:
            return self.categories[label], ""
        markers = ("的",) if self.realm=="tw" else (" on a ", " on an ", " on ")
        for marker in markers:
            head, separator, tail = text.rpartition(marker)
            if separator and (category := self.categories.get(normalize(tail))):
                return category, head.rstrip()
        return None, text
