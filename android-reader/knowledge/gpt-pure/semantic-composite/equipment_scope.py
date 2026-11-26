"""Read built-in support and equipment category candidates from frozen trade data."""
from collections import defaultdict
import json
import re
import unicodedata

CATEGORY_IDS = {
    "weapon.bow", "armour.chest", "armour.boots", "armour.gloves",
    "armour.helmet", "armour.shield", "armour.quiver", "accessory.amulet", "accessory.ring",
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
        data = db.execute("""
            SELECT data FROM trade_filters
            WHERE realm=? AND section='type_filters' AND id='category'
        """, (realm,)).fetchone()
        options = json.loads(data[0])["option"]["options"]
        self.categories = {normalize(item["text"]):item for item in options if item["id"] in CATEGORY_IDS}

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
                        "source_candidates":sources}
        return None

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
