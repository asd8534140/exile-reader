"""Opt-in layered search plan over the existing offline transaction preview."""
import argparse
from collections import defaultdict
import json
from pathlib import Path
import re
import unicodedata

from match import CompositeMatcher, affixes
from concept_lookup import reviewed_aliases
from equipment_scope import EquipmentScope
from semantic_knowledge import KnowledgeIndex
from trade_attribute_sum import SUM_CLAUSE, attribute_sum_condition
from trade_identity import ITEM_ENUMS
from trade_item_bounds import ALL_WHITE_SOCKETS, ITEM_FILTERS, SOCKET_COUNT, parse_item_bounds
from trade_price import FIELD as PRICE_FIELD, SECTION as PRICE_SECTION, REVIEWED_PRICE, price_condition
from trade_stat_sources import SOURCE_CODES, SOURCE_PREFIX, parse_sourced_stats
from trade_preview import base_trade_type, preview, scalar_bounds, REVIEWED, REQUIRED_EACH


OPERATORS = re.compile(r"或者?|且|並且|以及|不要|不包含|排除|\b(?:and|or|without|excluding|either)\b")
PRICE = re.compile(r"(?:價格|預算)\s*[^、，;,\n]+|(?:[0-9]+(?:\.[0-9]+)?\s*(?:divines?|chaos|[ced])\s*(?:內|以下|or less))")
SEPARATORS = frozenset("、，,；;。")
STAT_VALUE = r"(?P<percent_prefix>百分之)?\s*(?P<value>[+-]?" + affixes.NUMERIC + r")(?![0-9.])\s*(?P<unit>%|點|点)?"
STAT_RANGE = (
    rf"(?:\s*(?:{affixes.RANGE_SEPARATOR}|\bto\b)\s*"
    rf"(?P<upper>[+-]?{affixes.NUMERIC})(?![0-9.])\s*(?P<upper_unit>%|點|点)?)?"
)
COMPARATOR = r"(?:" + affixes.COMPARE.pattern + r")"
ENDING = r"(?P<tail>以上|以下|or more\b|or less\b|up(?![a-z0-9]))?"
HAN_WORDING = re.compile(r"[\u3400-\u9fff]")
TIER_WORD_PREFIX = re.compile(r"\btier\s+$", re.I)
SAFE_CONCEPTS = set(REVIEWED) | set(REQUIRED_EACH) | {"all_resistance_ambiguous", "physical_damage_ambiguous"}
PANEL_PATTERNS = ((ALL_WHITE_SOCKETS, "socket_filters", SOCKET_COUNT), *(
    (pattern, section, field) for pattern, section, field, _ in ITEM_FILTERS
))
IDENTITY_ALIASES = Path(__file__).with_name("reviewed-identity-aliases.json")
SUM_CONTINUATION = re.compile(rf"\s*(?:%|{affixes.RANGE_SEPARATOR}\s*[+-]?\d)")


def normalize(text):
    chars, offsets = [], []
    for index, char in enumerate(text):
        normalized = unicodedata.normalize("NFKC", char).casefold().replace("−", "-")
        chars.extend(normalized)
        offsets.extend([index] * len(normalized))
    return "".join(chars), offsets


def alternatives(labels):
    return "|".join(re.escape(label) for label in sorted(labels, key=lambda label: (-len(label), label)))


def ascii_letter(char):
    return char.isascii() and char.isalpha()


def boundary(text, start, end):
    return not (start and ascii_letter(text[start - 1]) and ascii_letter(text[start])
                or end < len(text) and ascii_letter(text[end - 1]) and ascii_letter(text[end]))


def numeric_start(text, start):
    if start == 0:
        return True
    previous = text[start - 1]
    if previous.isdigit() or previous in ".+-":
        return False
    if previous == "t" and affixes.TIER.match(text, start - 1):
        return False
    return TIER_WORD_PREFIX.search(text, 0, start) is None


def condition_graph(nodes):
    connectives = [i for i, node in enumerate(nodes) if node["type"] == "OPERATOR"]
    operators = [nodes[i]["operator"] for i in connectives]
    scope = {i for i, node in enumerate(nodes) if node["type"] in ("BASE", "SLOT", "UNIQUE")}
    has_group_marks = any(node["type"] == "UNKNOWN"
                          and any(char in node["raw"] for char in "()（）[]【】")
                          for node in nodes)
    if "NEGATE" in operators or "OR" in operators and ("AND" in operators or has_group_marks):
        operator = "UNRESOLVED"
    elif "OR" in operators:
        operator = "OR"
    else:
        operator = "AND"
    shared_scope = scope if operator == "AND" else set()
    branches = [[]]
    for i, node in enumerate(nodes):
        if node["type"] == "OPERATOR":
            if node["operator"] == "OR":
                branches.append([])
        elif i not in shared_scope:
            domain = node.get("scope", "")
            relation = ("EACH" if domain.startswith("compare_all_three") or domain == "enumerated_each" else
                        "SUM" if domain.startswith("sum_") else "ATOM")
            branches[-1].append({"operator": relation, "nodeIndex": i})
    scope_resolution = "none"
    if scope:
        if operator == "AND":
            scope_resolution = "shared"
        elif (operator == "OR" and not any(node["type"] == "UNKNOWN" for node in nodes)
              and all(sum(child["nodeIndex"] in scope for child in branch) == 1 for branch in branches)):
            scope_resolution = "branch_local"
        else:
            scope_resolution = "ambiguous"
    return {"operator": operator, "connectives": operators, "connectiveNodeIndices": connectives,
            "scopeNodeIndices": sorted(shared_scope), "scopeResolution": scope_resolution,
            "children": [{"operator": "AND", "children": branch} for branch in branches]
            if operator == "OR" else [node for branch in branches for node in branch]}


def stat_plan_preserved(nodes, query):
    filters = {row["id"]: row["value"] for group in query["stats"] for row in group["filters"]}
    for node in nodes:
        if node["type"] != "STAT":
            continue
        expected = scalar_bounds({"operator": node["comparison"], "value": node["number"],
                                  "upper": node.get("upper")})
        if expected is None:
            return False
        for stat_id in node["ids"]:
            bounds = filters.get(stat_id, {})
            if (bounds.get("min", float("-inf")) < expected.get("min", float("-inf"))
                    or bounds.get("max", float("inf")) > expected.get("max", float("inf"))):
                return False
    return True


def item_filters_preserved(nodes, query):
    for node in nodes:
        if node["type"] not in ("PANEL", "OPTION", "PRICE") or "field" not in node:
            continue
        section, field = node["field"].split(".", 1)
        compiled = query["filters"].get(section, {}).get("filters", {}).get(field)
        if compiled is None:
            return False
        if node["type"] == "OPTION":
            if compiled.get("option") != node["value"]:
                return False
            continue
        if node["type"] == "PRICE" and compiled.get("option") != node["option"]:
            return False
        expected = node["bounds"]
        if (compiled.get("min", float("-inf")) < expected.get("min", float("-inf"))
                or compiled.get("max", float("inf")) > expected.get("max", float("inf"))):
            return False
        if node.get("allWhite"):
            count = compiled.get("min")
            if count is None or count != compiled.get("max") or count != compiled.get("w"):
                return False
    return True


def panel_evidence(matcher, node):
    text = node["normalized"]
    _, rows, reasons = parse_item_bounds(text, matcher.affixes.db, matcher.affixes.realm)
    if reasons or len(rows) != 1:
        return {"semanticOnly": True, "reasons": reasons or ["找不到已核對的面板欄位"]}
    row = rows[0]
    return {"field": f"{row['section']}.{row['field']}", "bounds": row["bounds"],
            **({"allWhite": True} if row.get("all_white") else {}),
            **({"basis": row["basis"]} if "basis" in row else {})}


def blocked_preview(matcher, nodes, graph):
    """Keep span-bound evidence when there is no safe complete query to compile."""
    result = preview(matcher, "")
    conditional = graph["operator"] != "AND"
    result["parsed"].update(
        conditions=[
            {"concept": node["concept"], "term": node["raw"], "operator": node["comparison"],
             "value": node["number"], "unit": node["unit"], "domain": node.get("scope"),
             **({"upper": node["upper"]} if "upper" in node else {}),
             "official_ids": node["ids"], "choices": node.get("choice_concepts", []),
             "start": node["start"], "end": node["end"]}
            for node in nodes if node["type"] == "STAT" and not node.get("scopeUnresolved")
        ] if not conditional else [],
        leftover="、".join(node["raw"] for node in nodes if node["type"] in ("UNKNOWN", "PRICE")),
        unresolved_groups=[node["group"] | {"text": node["raw"], "start": node["start"], "end": node["end"]}
                           for node in nodes if node["type"] == "GROUP"] if not conditional else [],
        needs_confirmation=True,
        reasons=["缺少唯一且完整的已核對條件切分"],
    )
    result["reasons"] = list(result["parsed"]["reasons"])
    if conditional:
        result["reasons"].append("條件的分支或否定範圍尚未驗證，請查看條件圖")
        if graph["scopeResolution"] == "ambiguous":
            result["reasons"].append("裝備身分適用於哪一側條件仍待確認")
    else:
        if result["parsed"]["unresolved_groups"]:
            result["reasons"].append("三項屬性合計的官方加權欄位及計算尚未核對")
        for node in nodes:
            if node["type"] == "PANEL" and "bounds" in node:
                section, field = node["field"].split(".", 1)
                row = {"term": node["raw"], "section": section, "field": field,
                       "bounds": node["bounds"], "start": node["start"], "end": node["end"]}
                if node.get("allWhite"):
                    row["all_white"] = True
                if "basis" in node:
                    row["basis"] = node["basis"]
                result["item_bounds"].append(row)
            elif node["type"] == "PRICE":
                if "bounds" in node:
                    result["prices"].append({"term": node["raw"], "option": node["option"],
                                             "bounds": node["bounds"]})
                elif "reason" in node:
                    result["reasons"].append(node["reason"])
    return result


class SemanticPlanner:
    def __init__(self, matcher, aliases=True, expand=True, types=True, market_recall=False):
        self.matcher = matcher
        self.types = types
        self.index = KnowledgeIndex(matcher, aliases=aliases, expand=expand, market_recall=market_recall)
        self.base_names = defaultdict(set)
        for label, name in matcher.affixes.bases:
            self.base_names[label].add(name)
        labels = dict.fromkeys(self.base_names, "BASE")
        labels.update((label, "SLOT") for label in matcher.equipment.categories)
        for item in self.index.entities.values():
            if item["type"] == "UNIQUE":
                labels.update((affixes.clean(row["text"]), "UNIQUE") for row in item["names"])
        self.identity_aliases = self.reviewed_identity_aliases(labels) if aliases else {}
        labels.update((label, "UNIQUE") for label in self.identity_aliases)
        self.category_labels = dict(matcher.equipment.categories)
        self.category_conflicts = {}
        if aliases:
            realm = matcher.affixes.realm
            alternate = EquipmentScope.read_categories(matcher.affixes.db, "en" if realm == "tw" else "tw")
            destination = {row["id"]: row for row in self.category_labels.values()}
            for label, source in alternate.items():
                target = destination.get(source["id"])
                if not target or label in self.category_labels:
                    continue
                if label in labels:
                    self.category_conflicts[label] = target
                else:
                    self.category_labels[label] = target
                    labels[label] = "SLOT"
        self.identity_labels = labels
        self.identity = re.compile(alternatives(labels))
        self.options = {label: (section, field, value) for section, field, table in ITEM_ENUMS
                        for label, value in table.items()}
        self.option_pattern = re.compile(alternatives(self.options))
        self.influence_labels = {
            affixes.clean(label): stat_id for stat_id, label in matcher.affixes.db.execute("""
                SELECT id,text FROM stats WHERE realm=? AND id GLOB 'pseudo.pseudo_has_*_influence'
            """, (matcher.affixes.realm,))
        }
        self.influence_pattern = re.compile(alternatives(self.influence_labels) or r"(?!)")
        self.source_head = re.compile(rf"(?:{alternatives(SOURCE_CODES)})(?:\s*:\s*|\s+)")
        self.stat_labels = {label: data for label, data in matcher.affixes.aliases.items()
                            if (data.get("ids") or data.get("choices"))
                            and (aliases or label == data["terms"][0])}
        self.reviewed_stat_aliases = reviewed_aliases(matcher.affixes) if aliases else {}
        self.stat_labels.update((label, matcher.affixes.by_key[row["concept"]])
                                for label, row in self.reviewed_stat_aliases.items())
        self.slot_presence = self.reviewed_slot_presence()
        self.slot_presence_pattern = re.compile(alternatives(self.slot_presence) or r"(?!)")
        word = rf"(?P<label>{alternatives(self.stat_labels)})"
        compare = rf"(?P<comparison>{COMPARATOR})?"
        self.each_patterns = []
        for family in (("strength", "dexterity", "intelligence"),
                       ("fire_resistance", "cold_resistance", "lightning_resistance", "chaos_resistance")):
            names = {label: data for label, data in self.stat_labels.items() if data["key"] in family}
            member = rf"(?:{alternatives(names)})"
            join = r"(?:\s*(?:和|與|與及|及|、(?:與)?|,)\s*|\s+and\s+|\s*)"
            prefix = rf"(?P<members>{member}(?:{join}{member}){{1,{len(family)-1}}})"
            pattern = re.compile(rf"{prefix}\s*(?:各|each\b)\s*{compare}\s*{STAT_VALUE}\s*{ENDING}")
            self.each_patterns.append((pattern, re.compile(member), names))
        self.stat_patterns = (
            re.compile(rf"{word}\s*{compare}\s*{STAT_VALUE}{STAT_RANGE}\s*{ENDING}"),
            re.compile(rf"{compare}\s*{STAT_VALUE}{STAT_RANGE}\s*(?P<lower_suffix>\+)?\s*{word}\s*{ENDING}"),
        )

    def reviewed_identity_aliases(self, labels):
        """Admit only proven realm-local identity associations with a unique official target."""
        result = {}
        db, realm = self.matcher.affixes.db, self.matcher.affixes.realm
        for row in json.loads(IDENTITY_ALIASES.read_text(encoding="utf-8")):
            if row["realm"] != realm or row["kind"] != "unique":
                continue
            alias = affixes.clean(row["alias"])
            if alias in labels or labels.get(affixes.clean(row["name"])) != "UNIQUE":
                continue
            matches = db.execute(
                "SELECT DISTINCT base,discriminator FROM items WHERE realm=? AND kind='unique' AND name=?",
                (realm, row["name"]),
            ).fetchall()
            if len(matches) == 1 and tuple(matches[0]) == (row["base"], ""):
                result[alias] = row
        return result

    def reviewed_slot_presence(self):
        result = {}
        for label, concept in self.stat_labels.items():
            if concept["domain"] != "craft_available_slots":
                continue
            parsed = self.matcher.affixes.match(label)
            if parsed["needs_confirmation"] or parsed["leftover"] or len(parsed["conditions"]) != 1:
                continue
            clause = parsed["conditions"][0]
            if clause["concept"] != concept["key"] or clause["operator"] not in ("present", "min"):
                continue
            result[label] = {
                "type": "STAT", "concept": concept["key"], "ids": clause["official_ids"],
                "number": clause.get("value", 1), "unit": "slot", "comparison": "min", "polarity": 1,
                "scope": clause["domain"], "origin": "isolated_legacy_clause",
            }
        return result

    def edges(self, text, offset):
        for pattern, members, names in self.each_patterns:
            match = pattern.match(text, offset)
            if not match:
                continue
            end = len(text[:match.end()].rstrip())
            if not boundary(text, offset, end):
                continue
            concepts = [names[part[0]] for part in members.finditer(match["members"])]
            ids = [data["ids"][0] for data in concepts]
            if len(set(ids)) != len(ids):
                continue
            compare = [token for token in (match["comparison"], match["tail"]) if token]
            if any(affixes.OPERATORS.get(token) != "min" for token in compare):
                continue
            number = affixes.numeric(match["value"])
            percent = concepts[0]["measure"] == "percent"
            if (number <= 0 or (not percent and (match["unit"] == "%" or match["percent_prefix"]))
                    or (percent and match["unit"] in ("點", "点"))
                    or (match["unit"] and match["percent_prefix"]) or (not percent and type(number) is not int)):
                continue
            clauses = "、".join(f"{data['terms'][0]} >= {number}{'%' if percent else ''}" for data in concepts)
            yield end, {"type": "STAT", "concept": "enumerated_each", "ids": ids, "number": number,
                        "unit": concepts[0]["measure"], "comparison": "min", "polarity": 1,
                        "scope": "enumerated_each", "normalized": clauses, "origin": "reviewed_each_members"}
        for pattern, kind in ((self.option_pattern, "OPTION"), (self.identity, "IDENTITY")):
            if (match := pattern.match(text, offset)) and boundary(text, offset, match.end()):
                label = match[0]
                node = {"type": self.identity_labels[label] if kind == "IDENTITY" else kind}
                if kind == "IDENTITY" and label in self.identity_aliases:
                    row = self.identity_aliases[label]
                    node.update(normalized=row["name"], origin="reviewed_player_identity",
                                evidence=row["sources"])
                elif kind == "IDENTITY" and label in self.category_conflicts:
                    row = self.category_conflicts[label]
                    node.update(semanticOnly=True, categoryCandidate=row["id"],
                                origin="equipment_category_collision")
                elif kind == "IDENTITY" and label in self.category_labels:
                    row = self.category_labels[label]
                    node.update(category=row["id"])
                    if label not in self.matcher.equipment.categories:
                        node.update(normalized=row["text"], origin="paired_official_category")
                elif node["type"] == "BASE":
                    names = self.base_names[label]
                    if len(names) == 1:
                        node["normalized"] = next(iter(names))
                    else:
                        node["semanticOnly"] = True
                elif kind == "OPTION":
                    section, field, value = self.options[label]
                    node.update(field=f"{section}.{field}", value=value, negated=value == "false")
                yield match.end(), node
        if (match := REVIEWED_PRICE.match(text, offset)) and boundary(text, offset, match.end()):
            price, reason = price_condition(match, self.matcher.affixes.db, self.matcher.affixes.realm)
            node = {"type": "PRICE", "origin": "official_price_filter"}
            if reason:
                node.update(semanticOnly=True, reason=reason)
            else:
                node.update(price, field=f"{PRICE_SECTION}.{PRICE_FIELD}")
            yield match.end(), node
        elif (match := PRICE.match(text, offset)) and boundary(text, offset, match.end()):
            yield match.end(), {"type": "PRICE", "semanticOnly": True,
                                "reason": "價格需要明示標價幣別及比較，不推定通貨等值"}
        if (match := OPERATORS.match(text, offset)):
            label = match[0]
            operation = ("OR" if label in {"或", "或者", "or", "either"} else
                         "AND" if label in {"且", "並且", "以及", "and"} else "NEGATE")
            yield match.end(), {"type": "OPERATOR", "operator": operation}
        for pattern, section, field in PANEL_PATTERNS:
            if (match := pattern.match(text, offset)) and boundary(text, offset, match.end()):
                yield match.end(), {"type": "PANEL", "role": "PROP", "field": f"{section}.{field}",
                                    "normalized": match[0],
                                    "origin": "official_filter_grammar"}
        if (match := SUM_CLAUSE.match(text, offset)) and boundary(text, offset, match.end()):
            if not SUM_CONTINUATION.match(text, match.end()):
                group = attribute_sum_condition(match, match[0], self.matcher.affixes.db, self.matcher.affixes.realm)
                yield match.end(), {"type": "GROUP", "scope": "sum_attributes", "group": group,
                                    "semanticOnly": True, "origin": "reviewed_attribute_sum"}
        if (match := self.slot_presence_pattern.match(text, offset)) and boundary(text, offset, match.end()):
            yield match.end(), self.slot_presence[match[0]]
        if (match := self.influence_pattern.match(text, offset)) and boundary(text, offset, match.end()):
            yield match.end(), {"type": "OPTION", "scope": "item_influence", "ids": [self.influence_labels[match[0]]],
                                "comparison": "present", "semanticOnly": True, "origin": "official_snapshot"}
        if source := self.source_head.match(text, offset):
            for end in range(source.end() + 1, len(text) + 1):
                if text[end - 1].isspace() or not boundary(text, offset, end):
                    continue
                clause = text[offset:end]
                if not SOURCE_PREFIX.fullmatch(clause) or not re.search(r"\d", clause):
                    continue
                remainder, stats, reasons = parse_sourced_stats(clause, self.matcher.affixes)
                if reasons or remainder or len(stats) != 1 or stats[0]["choices"]:
                    continue
                row = stats[0]
                yield end, {"type": "STAT", "concept": row["concept"], "ids": row["official_ids"],
                            "number": row["value"], "unit": row["unit"], "source": row["source"],
                            "polarity": -1 if row["value"] < 0 else 1, "comparison": row["operator"]}
        for number_first, pattern in enumerate(self.stat_patterns):
            match = pattern.match(text, offset)
            if match is None:
                continue
            end = len(text[:match.end()].rstrip())
            if not boundary(text, offset, end):
                continue
            if number_first and not numeric_start(text, match.start("value")):
                continue
            label = match["label"]
            data = self.stat_labels[label]
            reviewed = self.reviewed_stat_aliases.get(label)
            if reviewed and affixes.has_unhandled_qualifier(data["key"], text[:offset]):
                continue
            unit = match["unit"]
            upper_text, upper_unit = match["upper"], match["upper_unit"]
            if unit == "点":
                unit = "點"
            if upper_unit == "点":
                upper_unit = "點"
            if unit and upper_unit and unit != upper_unit:
                continue
            unit = unit or upper_unit
            if match["percent_prefix"]:
                if unit:
                    continue
                unit = "%"
            if self.types and unit and (unit == "%") != (data["measure"] == "percent"):
                continue
            if reviewed and reviewed.get("explicit_unit") and reviewed["explicit_unit"] != unit:
                continue
            shorthand_min = match["tail"] == "up"
            if shorthand_min and not HAN_WORDING.search(label):
                continue
            ops = {"min" if token == "up" else affixes.OPERATORS[token]
                   for token in (match["comparison"], match["tail"]) if token}
            lower_suffix = number_first and match["lower_suffix"]
            if lower_suffix:
                if match["unit"] != "%" or data["measure"] != "percent" or match["value"].startswith(("+", "-")):
                    continue
                ops.add("min")
            if len(ops) > 1:
                continue
            value = affixes.numeric(match["value"])
            upper = affixes.numeric(upper_text) if upper_text is not None else None
            if upper is not None and (ops or upper < value):
                continue
            if unit in {"點", "点"} and data["measure"] == "percent":
                continue
            node = {"type": "STAT", "concept": data["key"], "ids": data.get("ids", []),
                    "number": value, "unit": data["measure"], "polarity": -1 if value < 0 else 1,
                    "comparison": next(iter(ops), "exact" if value < 0 else "min"),
                    "anchor": match["label"], "scope": data["domain"], "choice_concepts": data.get("choices", []),
                    "origin": "legacy_semantic_catalogue",
                    "semanticOnly": data["key"] not in SAFE_CONCEPTS}
            if number_first and (lower_suffix or not match["tail"]):
                following = self.stat_patterns[0].match(text, match.start("label"))
                if following:
                    if following["comparison"] or following["tail"]:
                        continue
                    if lower_suffix:
                        next_stat = self.stat_patterns[1].match(text, following.start("value"))
                        if not next_stat or not next_stat["tail"]:
                            continue
            canonical = data["terms"][0] if reviewed else label
            if upper is not None:
                node.update(comparison="range", upper=upper,
                            normalized=f"{canonical} {match['value']}~{upper_text}{'%' if unit == '%' else ''}")
            elif shorthand_min:
                node["normalized"] = f"{canonical} >= {match['value']}{unit or ''}"
            elif lower_suffix:
                node["normalized"] = f"{canonical} >= {match['value']}%"
            elif reviewed:
                node["normalized"] = (
                    f"{canonical} {match['comparison'] or ''}{match['value']}{unit or ''} {match['tail'] or ''}"
                ).strip()
            elif match["percent_prefix"]:
                node["normalized"] = (
                    match["label"] + " " + (match["comparison"] or "") + match["value"] + "%" + (match["tail"] or "")
                )
            if reviewed:
                node.update(origin="reviewed_bilingual_stat", aliasScope=reviewed["scope"], candidateAnchor=canonical,
                            evidence=reviewed["sources"])
            yield end, node

    def segment(self, raw):
        text, offsets = normalize(raw)
        if len(text) > 256:
            return [{"type": "UNKNOWN", "raw": raw, "start": 0, "end": len(raw)}], False
        # Retain two best distinct paths to expose competing complete segmentations.
        dp = {len(text): ((0, 0), [()])}
        for start in range(len(text) - 1, -1, -1):
            char = text[start]
            if char.isspace() or (char in SEPARATORS and not (
                    char == "," and 0 < start < len(text) - 1
                    and text[start - 1].isdigit() and text[start + 1].isdigit()
            )):
                dp[start] = dp[start + 1]
                continue
            choices = list(self.edges(text, start))
            choices.append((start + 1, {"type": "UNKNOWN"}))
            best, paths = None, []
            for end, label in choices:
                score, suffixes = dp[end]
                cost = (score[0] + (end - start if label["type"] == "UNKNOWN" else 0), score[1] + 1)
                if best is None or cost < best:
                    best, paths = cost, []
                if cost == best:
                    for suffix in suffixes:
                        chain = ((start, end, label), *suffix)
                        if chain not in paths and len(paths) < 2:
                            paths.append(chain)
            dp[start] = best, paths
        score, paths = dp[0]
        nodes = []
        for start, end, label in paths[0]:
            begin, finish = offsets[start], offsets[end - 1] + 1
            if nodes and nodes[-1]["type"] == label["type"] == "UNKNOWN":
                nodes[-1].update(raw=raw[nodes[-1]["start"]:finish], end=finish)
            else:
                nodes.append(label | {"raw": raw[begin:finish], "start": begin, "end": finish})
        return nodes, len(paths) == 1 and score[0] == 0

    def plan(self, raw):
        nodes, unique = self.segment(raw)
        for node in nodes:
            if node["type"] == "PANEL":
                node.update(panel_evidence(self.matcher, node))
        graph = condition_graph(nodes)
        identities = [nodes[i] for i in graph["scopeNodeIndices"]]
        proven_scope = None
        if len(identities) == 1 and identities[0]["type"] == "SLOT":
            proven_scope = identities[0].get("category")
        for node in nodes:
            if node.get("aliasScope") and node["aliasScope"] != proven_scope:
                node.update(semanticOnly=True, scopeUnresolved=True)
        sufficient = unique and bool(nodes)
        if any(node.get("scopeUnresolved") for node in nodes):
            sufficient = False
        if any("categoryCandidate" in node for node in nodes):
            sufficient = False
        if graph["operator"] != "AND" or any(
            node["type"] == "GROUP" or (node["type"] == "PRICE" and node.get("semanticOnly")) for node in nodes
        ):
            sufficient = False
        if any(node["type"] == "OPERATOR" and (
            i in (0, len(nodes) - 1) or nodes[i - 1]["type"] == "OPERATOR" or nodes[i + 1]["type"] == "OPERATOR"
        ) for i, node in enumerate(nodes)):
            sufficient = False
        if any(node.get("choice_concepts") for node in nodes):
            sufficient = False
        query_text = "、".join(node.get("normalized", node["raw"]) for node in nodes if node["type"] != "OPERATOR")
        result = preview(self.matcher, query_text) if sufficient else blocked_preview(self.matcher, nodes, graph)
        if any(node.get("scopeUnresolved") for node in nodes):
            result["reasons"].append("縮寫需要明確裝備範圍")
        if any("categoryCandidate" in node for node in nodes):
            result["reasons"].append("裝備名稱同時對應基底與另一語言的類別，請確認")
        if result["trade_json"] and any(node.get("semanticOnly") for node in nodes):
            result["trade_json"] = None
            result["reasons"].append("已辨識到部分條件，尚待核對其交易編譯規則")
        if result["trade_json"] and not stat_plan_preserved(nodes, result["trade_json"]["query"]):
            result["trade_json"] = None
            result["reasons"].append("既有預覽未保留所有詞綴欄位與比較值")
        if result["trade_json"] and not item_filters_preserved(nodes, result["trade_json"]["query"]):
            result["trade_json"] = None
            result["reasons"].append("既有預覽未保留所有面板數值或選項")
        if result["trade_json"]:
            query = result["trade_json"]["query"]
            query_categories = query["filters"].get("type_filters", {}).get("filters", {})
            if any(node.get("category") != query_categories.get("category", {}).get("option")
                   for node in nodes if node["type"] == "SLOT"):
                result["trade_json"] = None
                result["reasons"].append("既有預覽未保留裝備類別")
            bases = [node["normalized"] for node in nodes if node["type"] == "BASE"]
            db, realm = self.matcher.affixes.db, self.matcher.affixes.realm
            if any(not (expected := base_trade_type(db, realm, name)) or expected != query.get("type")
                   for name in bases):
                result["trade_json"] = None
                result["reasons"].append("既有預覽未保留已辨識的裝備基底")
        result["phrase"] = raw
        covered = sum(sum(not char.isspace() and char not in SEPARATORS for char in node["raw"])
                      for node in nodes if node["type"] != "UNKNOWN")
        chars = sum(not char.isspace() and char not in SEPARATORS for char in raw)
        clarifications = []
        for node in nodes:
            if node["type"] != "UNKNOWN" and not node.get("choice_concepts") and not node.get("semanticOnly"):
                continue
            expected = "STAT" if node["type"] == "STAT" or re.search(r"\d", node["raw"]) else None
            candidates = [] if node["type"] in ("PANEL", "GROUP", "PRICE") else self.index.recall(
                node.get("candidateAnchor", node.get("anchor", node["raw"])), expected if self.types else None,
            )
            comparable = len(candidates) > 1 and all(
                candidate["evidence"].get("method") != "market_subsequence" for candidate in candidates[:2]
            )
            gap = round(candidates[0]["score"] - candidates[1]["score"], 4) if comparable else None
            cause = {"PANEL": "panel_validation", "GROUP": "group_validation",
                     "PRICE": "price_validation", "UNKNOWN": "uncovered_text"}.get(
                node["type"], "scope_ambiguity",
            )
            clarifications.append({"raw": node["raw"], "start": node["start"], "end": node["end"],
                                   "reason": cause,
                                   "candidates": candidates, "top_gap": gap})
        return {
            "schemaVersion": "semantic-plan/0.1", "raw": raw, "realm": self.matcher.affixes.realm,
            "nodes": nodes, "conditionGraph": graph,
            "status": "offline_preview" if result["trade_json"] else "needs_confirmation",
            "candidateTrace": [{"start": node["start"], "end": node["end"],
                                "origin": node.get("origin", "five_layer_grammar"),
                                "stage": "coverage" if node["type"] == "UNKNOWN" else
                                "trade_compilation" if node.get("semanticOnly") else
                                "disambiguation" if node.get("choice_concepts") else "typed"}
                               for node in nodes],
            "coverage": min(1, covered / chars) if chars else 0, "delegated": False,
            "clarifications": clarifications,
            "preview": result,
        }


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    cli.add_argument("realm", choices=("tw", "en"))
    cli.add_argument("phrase")
    cli.add_argument("--market-recall", action="store_true", help="Enable experimental candidate-only recall")
    args = cli.parse_args()
    matcher = CompositeMatcher(args.database, args.realm)
    try:
        planner = SemanticPlanner(matcher, market_recall=args.market_recall)
        print(json.dumps(planner.plan(args.phrase), ensure_ascii=False, indent=2))
    finally:
        matcher.affixes.db.close()
