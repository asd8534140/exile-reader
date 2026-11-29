#!/usr/bin/env python3
"""Local reference for evidence-bearing affix search. Returns semantic values, not trade JSON."""
import argparse
from itertools import combinations
import json
from pathlib import Path
import re
import sqlite3
from time import perf_counter
import unicodedata

HERE = Path(__file__).resolve().parent
CONTRACT = json.loads((HERE / "concepts.json").read_text())
LOWER = ("至少", "不低於", "不低于", "大於等於", "大于等于", ">=", "≥", "以上", "at least", "or more", "not less than")
UPPER = ("最多", "不超過", "不超过", "小於等於", "小于等于", "<=", "≤", "以下", "at most", "or less", "not more than", "not greater than")
EXACT = ("等於", "等于", "=", "exactly")
GT = ("高於", "大於", "大于", ">", "more than", "greater than")
LT = ("低於", "小於", "小于", "<", "less than", "fewer than")
OPERATORS = {word: op for op, words in (("min", LOWER), ("max", UPPER), ("exact", EXACT),
                                       ("gt", GT), ("lt", LT)) for word in words}
COMPARE = re.compile("|".join(re.escape(x) for x in sorted(OPERATORS,key=len,reverse=True)),re.I)
MAX_COMPARISON_GAP = max(map(len, OPERATORS)) + 4
POSTFIX = re.compile(r"\s*(?P<op>以上|以下|or more\b|or less\b)", re.I)
NUMERIC = r"(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]+)?"
RANGE_SEPARATOR = r"(?:~|至|到|[–—-])"
LEADING_NUMERIC = r"(?:(?<![0-9.])[+-]\s*|(?<![A-Za-z0-9.+-]))" + NUMERIC
NUMBER = re.compile(r"(?P<n>"+LEADING_NUMERIC+r")(?![A-Za-z0-9.])"
                    r"(?:\s*"+RANGE_SEPARATOR+r"\s*(?P<hi>(?:[+-]\s*)?"+NUMERIC+
                    r")(?![A-Za-z0-9.]))?(?P<pct>\s*%)?")
OFFICIAL_CLAUSE = re.compile(r"[^、;]+")
QUERY_SEPARATOR = re.compile(r"[、;\n]|(?<![0-9]),|,(?![0-9])")
OFFICIAL_COMPARISON = re.compile(r"(?P<op>以上|以下|\bor more|\bor less)$", re.I)
OFFICIAL_NUMBER = re.compile(r"(?<![0-9.])(?P<sign>[+-]?)(?P<value>" + NUMERIC + r")(?![0-9.])")
OFFICIAL_ENDPOINT_TEMPLATE = re.compile(r"#(?:\s*至\s*#| to #)")
OFFICIAL_ENDPOINT_SEPARATOR = re.compile(r"(?:\s*至\s*| to )")
OFFICIAL_STAT_PREFIXES = tuple(source+".stat_" for source in (
    "explicit","implicit","crafted","fractured","enchant","delve","scourge","veiled",
))
TIER = re.compile(r"(?<![A-Za-z0-9])t([1-9][0-9]?)(?![A-Za-z0-9])",re.I)


def clean(text):
    return unicodedata.normalize("NFKC",text).replace("−","-").strip().casefold()


def official_lines(text):
    return "\n".join(" ".join(line.split()) for line in clean(text).splitlines())


def pattern(raw):
    text=clean(raw)
    return ((r"(?<![A-Za-z])" if text[0].isascii() and text[0].isalpha() else "")
            +re.escape(text)
            +(r"(?![A-Za-z])" if text[-1].isascii() and text[-1].isalpha() else ""))


def is_gap(text):
    return not text.strip(" +%").strip() or COMPARE.fullmatch(text.strip()) is not None


def numeric(value):
    value="".join(value.split()).replace(",","")
    return float(value) if "." in value else int(value)


MINION_PREFIX = re.compile(
    r"(?:召喚物(?:增加|減少)?|\bminions?(?:\s+have)?)"
    r"(?:\s*[+-]?[0-9.]+\s*%)?(?:\s+(?:increased|reduced))?\s*$", re.I
)
TYPED_DOT_PREFIX = re.compile(
    r"(?:火焰|冰冷|寒冰|閃電|雷電|物理|混沌|元素|燃燒|中毒|點燃|流血|"
    r"\b(?:fire|cold|lightning|physical|chaos|elemental|burning|poison|bleeding|ignite))\s*$", re.I
)
AILMENT_PREFIX = re.compile(r"(?:非異常狀態(?:的)?|異常狀態(?:的)?|\b(?:non-)?ailment)\s*$", re.I)
PLAYER_STATS = {"maximum_life","explicit_flat_life","attack_speed","cast_speed","movement_speed"}


def has_unhandled_qualifier(key,left):
    # Leave the source text available if the broad alias only matches a scoped suffix.
    if key in PLAYER_STATS:
        return MINION_PREFIX.search(left) is not None
    if key=="dot_multiplier":
        return TYPED_DOT_PREFIX.search(left) is not None
    if key=="chaos_dot_multiplier":
        return AILMENT_PREFIX.search(left) is not None
    return False


def overlaps(a,b):
    return a[0]<b[1] and b[0]<a[1]


def is_unqualified_percent_clause(text,match):
    """Allow bare effects only when surrounded by a single percentage comparison."""
    before=QUERY_SEPARATOR.split(text[:match.start()])[-1]
    after=QUERY_SEPARATOR.split(text[match.end():],maxsplit=1)[0]
    for value_side,other_side in ((before,after),(after,before)):
        values=list(NUMBER.finditer(value_side))
        if len(values)!=1 or not values[0]["pct"]:
            continue
        value=values[0]
        surrounding=(other_side,value_side[:value.start()],value_side[value.end():])
        if all(not part.strip() or COMPARE.fullmatch(part.strip()) for part in surrounding):
            return True
    return False


class Matcher:
    def __init__(self, database, realm):
        self.realm=realm
        self.db=sqlite3.connect(Path(database).resolve().as_uri()+"?mode=ro",uri=True)
        self.db.row_factory=sqlite3.Row
        self.by_key={x["key"]:x for x in CONTRACT["concepts"]}
        for table in ("affix_vocabulary","affix_scoped_vocabulary","affix_avoidance_vocabulary"):
            if not self.db.execute(
                "SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", (table,)
            ).fetchone():
                continue
            for key,data in self.db.execute(f"SELECT concept,data FROM {table} ORDER BY concept"):
                assert key not in self.by_key,key
                self.by_key[key]=json.loads(data)
        self.labels={}
        known={row[0] for row in self.db.execute("SELECT id FROM stats WHERE realm=?",(realm,))}
        for concept in self.by_key.values():
            assert set(concept.get("ids",()))<=known,concept["key"]
        for row in self.db.execute("SELECT id,text FROM stat_wordings WHERE realm=?",(realm,)):
            self.labels.setdefault(clean(row["text"]),set()).add(row["id"])
        self.numeric_wordings={}
        self.endpoint_wordings={}
        self.multiline_wordings={}
        for wording,ids in self.labels.items():
            if "\n" in wording:
                signature=official_lines(wording)
                placeholders=signature.count("#")
                if placeholders<=2 and all(signature.splitlines()):
                    equipment_ids={stat_id for stat_id in ids if stat_id.startswith(OFFICIAL_STAT_PREFIXES)}
                    if equipment_ids:
                        self.multiline_wordings.setdefault(signature,set()).update(equipment_ids)
                continue
            signature=" ".join(wording.split())
            placeholders=signature.count("#")
            if placeholders==1 and any(c.isalpha() for c in signature):
                index=self.numeric_wordings
            elif (placeholders==2 and OFFICIAL_ENDPOINT_TEMPLATE.search(signature)
                  and ("傷害" in signature or "damage" in signature)):
                index=self.endpoint_wordings
            else:
                continue
            equipment_ids={stat_id for stat_id in ids if stat_id.startswith(OFFICIAL_STAT_PREFIXES)}
            if equipment_ids:
                index.setdefault(signature,set()).update(equipment_ids)
        pairs={(clean(row["name"]),row["name"]) for row in self.db.execute(
            "SELECT DISTINCT name FROM items WHERE realm=? AND kind='base'",(realm,))}
        for row in self.db.execute("SELECT DISTINCT tw,en FROM paired_entities WHERE kind='base'"):
            destination=row[realm]
            pairs.add((clean(row["tw"]),destination))
            pairs.add((clean(row["en"]),destination))
        self.bases=list(pairs)
        self.bases.sort(key=lambda row:(-len(row[0]),row[0]))
        self.aliases={clean(alias):data for data in self.by_key.values() for alias in data["terms"]}
        self.alias_pattern=re.compile("|".join(pattern(a) for a in sorted(self.aliases,key=lambda a:(-len(a),a))))

    def describe(self,id,base_en=None):
        words=[dict(row) for row in self.db.execute(
            "SELECT realm,text FROM stat_wordings WHERE id=? ORDER BY realm,text",(id,))]
        if not words:
            return None
        concepts=[row["key"] for row in self.by_key.values() if id in row.get("ids",())]
        modifiers=[]
        query="""SELECT source,id,affix_group,side,item_level,ranges,spawn_tags,spawn_weights
                 FROM affix_pool WHERE verified_trade_ids LIKE ?
                 AND EXISTS (SELECT 1 FROM json_each(affix_pool.verified_trade_ids) WHERE value=?)
                 ORDER BY source,id"""
        for row in self.db.execute(query,('%'+id+'%',id)):
            data=dict(row)
            for field in ("ranges","spawn_tags","spawn_weights"):
                data[field]=json.loads(data[field])
            # Pool evidence is separate from the official stat category and eligibility.
            modifiers.append(data)
        tiers=[]
        if base_en:
            tiers=[dict(row) for row in self.db.execute(
                "SELECT * FROM natural_tier WHERE base_en=? AND id=? ORDER BY tier",(base_en,id,))]
        local_terms=[dict(row) for row in self.db.execute(
            "SELECT DISTINCT alias,locale,status,source FROM terms WHERE kind='stat' AND target=? ORDER BY alias",(id,))]
        return {"stat_id":id,"official_wordings":words,"concepts":[self.by_key[key] for key in concepts],
                "catalog_terms":local_terms,
                "raw_pool_evidence":modifiers,"exact_base_tiers":tiers,
                "wording_pool_links":self.wording_links(id),
                "fixed_wording_candidates":self.fixed_wording_candidates(id),
                "tier_source_candidates":self.tier_sources(id,base_en),
                "damage_endpoint_pool":self.damage_endpoint_pool(id,base_en),
                "bench_recipes":self.bench_recipes(id),
                "base_tier_status":"matched" if tiers else "unverified"}

    def damage_endpoint_pool(self,stat_id,base_en):
        if not base_en or not self.db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_damage_endpoint_pool'"
        ).fetchone():
            return []
        rows=self.db.execute("""
            SELECT source,mod_id,tier,item_level,side,lower_min,lower_max,upper_min,upper_max,
                   matched_tag,raw_weight
            FROM affix_damage_endpoint_pool
            WHERE base_en=? AND stat_id=? ORDER BY tier,raw_weight DESC,source,mod_id
        """, (base_en,stat_id))
        return [dict(row) for row in rows]

    def bench_recipes(self, stat_id):
        if not self.db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_bench_recipe'"
        ).fetchone():
            return []
        rows = self.db.execute("""
            SELECT craft_tier,value_min,value_max,data FROM affix_bench_recipe
            WHERE stat_id=? ORDER BY craft_tier
        """, (stat_id,))
        return [{"recipe_tier":row["craft_tier"],"range":[row["value_min"],row["value_max"]],
                 **json.loads(row["data"])} for row in rows]

    def tier_sources(self, stat_id, base_en):
        if not base_en or not self.db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_tier_source_evidence'"
        ).fetchone():
            return []
        rows = self.db.execute("""
            SELECT e.tier,e.item_level,e.roll_min,e.roll_max,e.side,e.source,e.mod_id,
                   p.affix_group,p.spawn_tags,p.spawn_weights
            FROM affix_tier_source_evidence e JOIN affix_pool p ON p.source=e.source AND p.id=e.mod_id
            WHERE e.base_en=? AND e.stat_id=? ORDER BY e.tier,e.source,e.mod_id
        """, (base_en,stat_id))
        spawn_checks = self.base_spawn_weights(base_en)
        candidates = []
        for row in rows:
            source = dict(row)
            weights_for_base = spawn_checks.get((source["source"],source["mod_id"]))
            if weights_for_base is not None:
                source["unmodified_base_spawn"] = weights_for_base
            tags = json.loads(source.pop("spawn_tags"))
            weights = map(int,json.loads(source.pop("spawn_weights")))
            source["raw_tag_weights"] = list(zip(tags,weights,strict=True))
            candidates.append(source)
        return candidates

    def base_spawn_weights(self, base_en):
        if not self.db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_tier_spawn_check'"
        ).fetchone():
            return {}
        rows = self.db.execute("""
            SELECT source,mod_id,matched_tag,raw_weight FROM affix_tier_spawn_check WHERE base_en=?
        """, (base_en,))
        return {(row["source"],row["mod_id"]):{"matched_tag":row["matched_tag"],"raw_weight":row["raw_weight"]}
                for row in rows}

    def fixed_wording_candidates(self, stat_id):
        if not self.db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_fixed_wording'"
        ).fetchone():
            return []
        rows = self.db.execute("""
            SELECT l.source,l.mod_id,l.evidence,l.reference,p.affix_group,p.side,p.item_level,p.ranges
            FROM affix_fixed_wording l JOIN affix_pool p ON p.source=l.source AND p.id=l.mod_id
            WHERE l.stat_id=? ORDER BY l.evidence,l.source,l.mod_id
        """, (stat_id,))
        return [{key:row[key] for key in row.keys() if key!="ranges"} |
                {"raw_effects":json.loads(row["ranges"])} for row in rows]

    def wording_links(self, stat_id):
        if not self.db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_stat_wording_link'"
        ).fetchone():
            return []
        rows = self.db.execute("""
            SELECT l.source,l.mod_id,l.wording_match,p.affix_group,p.side,p.item_level,p.ranges
            FROM affix_stat_wording_link l JOIN affix_pool p ON p.source=l.source AND p.id=l.mod_id
            WHERE l.stat_id=? ORDER BY l.source,l.mod_id
        """, (stat_id,))
        return [dict(row) | {"ranges": json.loads(row["ranges"])} for row in rows]

    def exact(self,text):
        ids=self.labels.get(clean(text),set())
        return {"official_ids":sorted(ids),"needs_confirmation":len(ids)>1}

    def multiline_official_condition(self,clause):
        """Retain a whole official block and the values printed at each placeholder."""
        if "\n" not in clause:
            return None
        wording=official_lines(clause)
        if "\n" not in wording:
            return None
        numbers=list(OFFICIAL_NUMBER.finditer(wording))
        candidates=[]
        for size in range(1+min(2,len(numbers))):
            if size and len(numbers)>12:
                break
            for selected in combinations(numbers,size):
                signature=wording
                for number in reversed(selected):
                    start,end=number.span("value")
                    signature=signature[:start]+"#"+signature[end:]
                ids=self.multiline_wordings.get(signature)
                if not ids or signature.count("#")!=size:
                    continue
                fields=[{"line":wording.count("\n",0,number.start())+1,
                         "value":numeric(number["sign"]+number["value"]),
                         "unit":"percent" if wording[number.end():].split("\n",1)[0].lstrip().startswith("%") else None}
                        for number in selected]
                candidates.append({"official_template":signature,"official_ids":sorted(ids),"fields":fields})
        if not candidates:
            return None
        condition={"concept":"official_wording","term":clause.strip(),"operator":"observed_multiline",
                   "unit":None,"domain":"official_multiline","choices":[],
                   "official_ids":sorted({stat_id for candidate in candidates for stat_id in candidate["official_ids"]})}
        if len(candidates)==1:
            condition.update(candidates[0])
        else:
            condition.update(operator="unresolved_template",template_candidates=candidates)
        return condition

    def numeric_official_condition(self,clause):
        """Resolve a whole clause to an official scalar or damage-endpoint template."""
        text=" ".join(clause.split())
        comparison=OFFICIAL_COMPARISON.search(text)
        operator=OPERATORS[comparison["op"]] if comparison else "exact"
        wording=text[:comparison.start()].rstrip() if comparison else text
        candidates=[]
        numbers=list(OFFICIAL_NUMBER.finditer(wording))
        for number in numbers:
            start,end=number.span("value")
            signature=wording[:start]+"#"+wording[end:]
            ids=self.numeric_wordings.get(signature)
            if ids:
                value=numeric(number["sign"]+number["value"])
                measure="percent" if wording[end:].lstrip().startswith("%") else None
                candidates.append({"concept":"official_wording","term":text,
                                   "operator":operator,"unit":measure,
                                   "domain":"official_numeric","official_ids":sorted(ids),"choices":[],
                                   "value":value,"official_template":signature})
        for lower,upper in zip(numbers,numbers[1:]):
            if not OFFICIAL_ENDPOINT_SEPARATOR.fullmatch(wording[lower.end():upper.start()]):
                continue
            signature=(wording[:lower.start("value")]+"#"+wording[lower.end():upper.start("value")]
                       +"#"+wording[upper.end():])
            ids=self.endpoint_wordings.get(signature)
            if not ids:
                continue
            endpoints=[numeric(number["sign"]+number["value"]) for number in (lower,upper)]
            candidates.append({"concept":"official_wording","term":text,"operator":"exact_pair",
                               "unit":None,"domain":"official_damage_endpoints","official_ids":sorted(ids),
                               "choices":[],"values":endpoints,"official_template":signature})
        if len(candidates)==1:
            condition=candidates[0]
            if condition["operator"]=="exact_pair":
                low,high=condition["values"]
                if comparison or low>high:
                    condition["operator"]="unresolved_pair"
                    condition["pair_issue"]="comparison_scope" if comparison else "reversed_endpoints"
            return condition
        if candidates:
            return {"concept":"official_wording","term":text,"operator":"unresolved_template",
                    "unit":None,"domain":"official_template_ambiguity","choices":[],
                    "official_ids":sorted({stat_id for candidate in candidates for stat_id in candidate["official_ids"]}),
                    "template_candidates":candidates}
        return None

    def _base_matches(self,text):
        candidates=[]
        for token,name in self.bases:
            if token in text:
                found=re.search(pattern(token),text)
                if found:
                    candidates.append((found.span(),name))
        chosen=[]
        for span,name in candidates:
            if not any(overlaps(span,other[0]) for other in chosen):
                chosen.append((span,name))
            elif any(span==other[0] and name!=other[1] for other in chosen):
                chosen.append((span,name))
        return chosen

    def match(self,input_text):
        text=clean(input_text)
        exact=self.exact(text)["official_ids"]
        if exact:
            choice={"concept":"official_wording","term":text,"operator":"present","unit":None,
                    "domain":"official_exact","official_ids":exact,"choices":[]}
            return {"base":None,"base_candidates":[],"conditions":[choice],"intent":"search",
                    "source_conditions":[],"leftover":"","needs_confirmation":len(exact)>1,
                    "reasons":["正式用語有多種官方來源，請選擇"] if len(exact)>1 else []}
        used=[]
        reasons=[]
        official_conditions=[]
        whole=self.multiline_official_condition(input_text) or self.numeric_official_condition(text)
        official_matches=[((0,len(text)),whole)] if whole is not None else (
            (clause.span(),self.multiline_official_condition(clause.group())
             or self.numeric_official_condition(clause.group()))
            for clause in OFFICIAL_CLAUSE.finditer(text) if clause.span()!=(0,len(text))
        )
        for span,condition in official_matches:
            if condition is None:
                continue
            used.append(span)
            official_conditions.append((span[0],condition))
            if len(condition["official_ids"])>1:
                reasons.append("正式用語有多種官方來源，請選擇")
            if condition["operator"]=="unresolved_pair":
                reasons.append("傷害兩端數值的順序或比較作用範圍需要確認")
            if condition["operator"]=="unresolved_template":
                reasons.append("相同文字有多種正式數值模板，請確認")
            if condition["domain"]=="official_multiline" and (
                condition.get("fields") or condition["operator"]=="unresolved_template"
            ):
                reasons.append("多行詞綴的數值關係或交易條件待確認")
        base_text=list(text)
        for start,end in used:
            base_text[start:end]=" "*(end-start)
        bases=self._base_matches("".join(base_text))
        used.extend(span for span,_ in bases)
        selected=list(dict.fromkeys(name for _,name in bases))
        if len(selected)>1:
            reasons.append("多個基底或多種基底版本")
        matches=[m for m in self.alias_pattern.finditer(text)
                 if not any(overlaps(m.span(),span) for span in used)
                 and (not self.aliases[m.group()].get("whole_percent_clause")
                      or is_unqualified_percent_clause(text,m))
                 and not has_unhandled_qualifier(self.aliases[m.group()]["key"],text[:m.start()])]
        conditions=[]
        for m in matches:
            row=self.aliases[m.group()]
            conditions.append({"concept":row["key"],"term":m.group(),"operator":"present","unit":row["measure"],
                               "domain":row["domain"],"official_ids":row.get("ids",[]),"choices":row.get("choices",[])})
            if row.get("choices"):
                reasons.append(row.get("confirmation","請指定全抗是顯性詞、固定詞、每種至少或三抗合計"))
                if row["key"]=="physical_damage_ambiguous":
                    conditions[-1]["scope_candidates"]=[
                        {"concept":key,"official_ids":self.by_key[key]["ids"]}
                        for key in row["choices"] if key in self.by_key
                    ]
        used.extend(m.span() for m in matches)

        for n in NUMBER.finditer(text):
            if any(overlaps(n.span(),span) for span in used):
                continue
            nearby=[]
            for i,m in enumerate(matches):
                before=n.end()<=m.start()
                if not before and n.start()<m.end():
                    continue
                a,b=(n.end(),m.start()) if before else (m.end(),n.start())
                gap=text[a:b]
                if len(gap)<=MAX_COMPARISON_GAP and is_gap(gap) and not any(overlaps((a,b),span) for span in used):
                    # A suffix comparison also belongs to the preceding condition when it exists.
                    # Keep number-first wording available when there is no eligible preceding stat.
                    rank=1
                    if COMPARE.search(gap):
                        rank=2 if before and POSTFIX.fullmatch(gap.strip()) else 0
                    distance=len(gap.strip(" +%"))
                    nearby.append((rank,distance,b-a,not before,i,a,b))
            if not nearby:
                continue
            _,_,_,after,i,a,b=min(nearby)
            cond=conditions[i]
            if cond["operator"]!="present":
                reasons.append("同一詞綴有多個數值")
                continue
            mark=COMPARE.search(text[a:b])
            tail_offset=n.end() if after else matches[i].end()
            tail=POSTFIX.match(text,tail_offset)
            head=None
            if not after:
                # Phrases such as "最多 70生命" put the operator before the number.
                for token in COMPARE.finditer(text[max(0,n.start()-MAX_COMPARISON_GAP):n.start()]):
                    offset=max(0,n.start()-MAX_COMPARISON_GAP)
                    if not text[offset+token.end():n.start()].strip() and not any(overlaps((offset+token.start(),offset+token.end()),span) for span in used):
                        head=(token.group(),(offset+token.start(),offset+token.end()))
            operators = [OPERATORS[token] for token in (
                mark.group() if mark else None,
                tail["op"] if tail else None,
                head[0] if head else None,
            ) if token]
            if len(set(operators)) > 1:
                reasons.append("同一數值收到互相衝突的比較條件")
            cond["value"]=numeric(n["n"])
            default="exact" if n["n"].startswith("-") else "min"
            cond["operator"]=operators[0] if operators else default
            if n["hi"]:
                cond.update(operator="range",upper=numeric(n["hi"]))
                if cond["upper"]<cond["value"] or any(op != "min" for op in operators):
                    reasons.append("數值範圍或比較條件需確認")
            if head: used.append(head[1])
            if n["pct"] and cond["unit"]!="percent":
                reasons.append("數字單位需要確認")
            if cond["unit"] in ("charge","slot") and (
                    cond["value"]%1 or cond.get("upper",0)%1):
                reasons.append("球數與空詞綴格數應是整數")
            used.append((a,b))
            used.append(n.span())
            if tail: used.append(tail.span())

        for t in TIER.finditer(text):
            next_mod=[(m.start()-t.end(),i) for i,m in enumerate(matches)
                      if 0<=m.start()-t.end()<=4 and is_gap(text[t.end():m.start()])]
            if next_mod:
                conditions[min(next_mod)[1]]["tier"]=int(t[1])
                used.append(t.span())
        for cond in conditions:
            if cond["concept"] in ("open_suffix","open_prefix") and "一" in cond["term"] and cond["operator"]=="present":
                cond.update(operator="min",value=1)

        crafted=False
        for phrase in sorted(CONTRACT["intent"]["craft"],key=len,reverse=True):
            m=re.search(pattern(phrase),text)
            if m and not any(overlaps(m.span(),span) for span in used):
                crafted=True
                used.append(m.span())
        if crafted:
            en_candidates=[]
            if len(selected)==1:
                if self.realm=="en":
                    en_candidates=selected
                else:
                    en_candidates=[row[0] for row in self.db.execute(
                        "SELECT en FROM paired_entities WHERE kind='base' AND tw=?",(selected[0],))]
            for cond in conditions:
                if "tier" not in cond:
                    continue
                if cond["concept"]=="maximum_life":
                    row=self.by_key["explicit_flat_life"]
                    cond.update(concept=row["key"],domain=row["domain"],official_ids=row["ids"])
                cond["availability"]="unverified"
                if len(en_candidates)==1 and len(cond["official_ids"])==1:
                    rows=self.db.execute(
                        """SELECT item_level,min,max,side FROM natural_tier
                           WHERE base_en=? AND id=? AND tier=?""",
                        (en_candidates[0],cond["official_ids"][0],cond["tier"])).fetchall()
                    if rows:
                        cond["availability"]="natural_pool_evidence"
                        cond["tier_evidence"]=[dict(row) for row in rows]
                        candidates = [c for c in self.tier_sources(cond["official_ids"][0],en_candidates[0])
                                      if c["tier"]==cond["tier"]]
                        assessed = [c["unmodified_base_spawn"] for c in candidates if "unmodified_base_spawn" in c]
                        if assessed:
                            cond["tier_spawn_evidence"] = assessed
                            if len(assessed)==len(candidates) and all(w["raw_weight"]==0 for w in assessed):
                                cond["availability"]="all_reviewed_candidates_zero_weight"
                                reasons.append("已核對候選的基底原始權重都為零，其他來源待查")
                if cond["availability"]=="unverified":
                    reasons.append("指定基底的詞綴階級或來源待查")
        sources=[]
        for source,aliases in CONTRACT["intent"]["special"].items():
            for term in aliases:
                m=re.search(pattern(term),text)
                if not m or any(overlaps(m.span(),span) for span in used):
                    continue
                sources.append({"source":source,"text":m.group(),"applies_to":"unresolved"})
                used.append(m.span())
                reasons.append("請確認特殊來源套用在哪一條詞綴")
                break

        if official_conditions:
            positioned=[(match.start(),condition) for match,condition in zip(matches,conditions,strict=True)]
            positioned.extend(official_conditions)
            conditions=[condition for _,condition in sorted(positioned,key=lambda item:item[0])]

        rest=list(text)
        for a,b in used:
            rest[a:b]=" "*(b-a)
        leftover=re.sub(r"(幫我找|帮我找|需要|找一下|請找|请找|想找|的|please find|find|with|and|、|[，,;；])"," ","".join(rest))
        leftover=re.sub(r"\s+"," ",leftover).strip(" +")
        if leftover:
            reasons.append("有未辨識條件")
        if not conditions and not selected:
            reasons.append("未找到可靠的物品或詞綴")
        return {"base":selected[0] if len(selected)==1 else None,"base_candidates":selected,
                "conditions":conditions,"intent":"craft" if crafted else "search","source_conditions":sources,
                "leftover":leftover,"needs_confirmation":bool(reasons),"reasons":list(dict.fromkeys(reasons))}


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("database",type=Path)
    p.add_argument("text")
    p.add_argument("--realm",choices=("tw","en"),default="tw")
    p.add_argument("--mode",choices=("match","exact","describe"),default="match")
    p.add_argument("--base-en")
    a=p.parse_args()
    start=perf_counter()
    matcher=Matcher(a.database,a.realm)
    loaded=perf_counter()
    if a.mode=="describe":
        result=matcher.describe(a.text,a.base_en)
    else:
        result=getattr(matcher,a.mode)(a.text)
    print(json.dumps({"result":result,"ms":{"load":round((loaded-start)*1000,2),
                       "lookup":round((perf_counter()-loaded)*1000,2)}},ensure_ascii=False,indent=2))


if __name__=="__main__":
    main()
