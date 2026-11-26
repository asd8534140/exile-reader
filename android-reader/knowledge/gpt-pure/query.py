#!/usr/bin/env python3
"""Offline POE1 reference resolver. Returns evidence and a draft only; never posts a trade request."""
import argparse
import json
from pathlib import Path
import re
import sqlite3
import unicodedata
from build_catalog import norm

HERE = Path(__file__).resolve().parent
DIGITS = {c:i for i,c in enumerate("零一二三四五六七八九")} | {"兩":2,"两":2,"〇":0}
NUM = "[0-9零〇一二兩两三四五六七八九十百千]+"

def number(s):
    if s.isdecimal():
        return int(s)
    if all(x in DIGITS for x in s):
        return int("".join(str(DIGITS[x]) for x in s))
    total, pending, previous = 0, None, 10000
    for char in s:
        if char in DIGITS:
            pending = DIGITS[char]
        else:
            unit = {"千":1000,"百":100,"十":10}.get(char,0)
            if unit<=0 or unit>=previous:
                raise ValueError("number format")
            total += (1 if pending is None else pending)*unit
            pending, previous = None, unit
    return total+(pending or 0)

def literal(words):
    variants = []
    for word in sorted(set(words), key=len, reverse=True):
        escaped = re.escape(word)
        if word.isascii() and word[0].isalpha():
            escaped = r"(?<![A-Za-z0-9])"+escaped
        if word.isascii() and word[-1].isalpha():
            escaped += r"(?![A-Za-z])"
        variants.append(escaped)
    return "(?:"+"|".join(variants)+")"

def find(words, text):
    return re.search(literal(words),text,re.I)

def clean(s):
    s = unicodedata.normalize("NFKC",s)
    return re.sub(r"\s+", " ", s).strip()

def match_bound(aliases, text):
    prefix=literal(aliases)+r"\s*"
    m=re.search(prefix+r"("+NUM+r")\s*(?:到|至|[-~])\s*("+NUM+r")\s*%?",text,re.I)
    if m:
        return m,{"min":number(m[1]),"max":number(m[2])}
    m=re.search(prefix+r"(最多|不高於|<=|≤|至少|大於等於|增加|加|\+|>=|≥)?\s*("+NUM+r")\s*%?\s*(以下|以內|以上)?",text,re.I)
    if m:
        upper=m[1] in {"最多","不高於","<=","≤"} or m[3] in {"以下","以內"}
        return m,{"max" if upper else "min":number(m[2])}
    return None,None


class Resolver:
    def __init__(self, database):
        self.db = sqlite3.connect(Path(database).resolve().as_uri()+"?mode=ro",uri=True)
        self.db.row_factory = sqlite3.Row
        self.grammar = json.loads((HERE/"grammar.json").read_text())
        self.by_realm = {}
        for realm in self.grammar["profiles"]:
            ids = {r[0] for r in self.db.execute("SELECT id FROM stats WHERE realm=?",(realm,))}
            allowed = {r["id"] for r in self.grammar["stats"].values()}
            if not allowed<=ids:
                raise ValueError("Grammar has unknown official stat IDs: "+str(allowed-ids))
            filters = {(r[0],r[1]):json.loads(r[2]) for r in self.db.execute("SELECT section,id,data FROM trade_filters WHERE realm=?", (realm,))}
            for value in self.grammar["bounds"].values():
                if (value["section"],value["id"]) not in filters:
                    raise ValueError("unknown official filter")
            category = filters["type_filters","category"]["option"]["options"]
            if not {x["id"] for x in self.grammar["categories"]} <= {x["id"] for x in category}:
                raise ValueError("unknown official category")
            self.by_realm[realm] = ids
        self.terms = list(self.db.execute("SELECT kind,alias,target,canonical,status,origin FROM terms WHERE status IN ('active','hold-ambiguous')"))
        if self.db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='unique_usage_alias'"
        ).fetchone():
            reviewed = list(self.db.execute("""
                SELECT 'unique' AS kind,alias,target,canonical,status,'unique_usage' AS origin
                FROM unique_usage_alias ORDER BY alias
            """))
            aliases = {row["alias"] for row in reviewed}
            self.terms = [row for row in self.terms if row["alias"] not in aliases] + reviewed
        self.long_stats = [(x["alias"],x["target"]) for x in self.terms if x["kind"]=="stat" and len(x["alias"])>=3]

    def formal(self, text, realm, kind=None):
        sql="SELECT DISTINCT kind,name,base,discriminator FROM items WHERE realm=? AND name_key=?"
        args=[realm,norm(text)]
        if kind:
            sql+=" AND kind=?";args.append(kind)
        return [dict(x) for x in self.db.execute(sql,args)]

    def paired(self, target, realm, kind):
        sql="SELECT tw FROM paired_entities WHERE en=? AND kind=?"
        row=self.db.execute(sql,(target,kind)).fetchone()
        if row is None:
            return []
        wanted=target if realm=="en" else row[0]
        return self.formal(wanted,realm,kind) if kind in {"base","unique"} else self.formal(wanted,realm)

    def tier(self, base_en,id,rank):
        return [dict(r) for r in self.db.execute("SELECT * FROM natural_tier WHERE base_en=? AND id=? AND tier=?",(base_en,id,rank))]

    def parse(self, sentence, realm="tw"):
        original = clean(sentence)
        text = original
        pending, facts, filters, conditions = [], [], {}, {}
        entity = None
        identity_source = None
        recognized = []
        def use(m, label, replacement=" "):
            nonlocal text
            recognized.append(label)
            text=text[:m.start()]+replacement+text[m.end():]
        def need(message):
            if message not in pending:
                pending.append(message)
        def field(section,key,value):
            filters.setdefault(section,{"filters":{}})["filters"][key] = value
        def stat(id,value):
            if id not in self.by_realm[realm]:
                raise ValueError("unverified stat")
            if id in conditions and conditions[id]!=value:
                need("同一項條件有不同數值，請確認。")
            conditions[id]=value

        # The exact formal name wins even when a substring is also a stat alias.
        named = self.formal(original,realm)
        if not named:
            other="en" if realm=="tw" else "tw"
            for row in self.formal(original,other):
                if row["kind"] in {"unique","base"}:
                    if other=="en":
                        named.extend(self.paired(row["name"],realm,row["kind"]))
                    else:
                        for match in self.db.execute("SELECT en FROM paired_entities WHERE tw=? AND kind=?",(row["name"],row["kind"])):
                            named.extend(self.paired(match[0],realm,row["kind"]))
        if len(named)==1:
            entity, identity_source = named[0],"official_exact"
            text=""
        elif len(named)>1:
            need("正式名稱對應多個物品版本，請選擇。")
        else:
            variant = find(self.grammar["stats"]["mageblood_roll"]["aliases"],text)
            if variant:
                stat(self.grammar["stats"]["mageblood_roll"]["id"],{"min":4,"max":4})
                use(variant,"四個魔法功能藥劑"," 魔血 " if realm=="tw" else " Mageblood ")
            if find(self.grammar["concepts"]["foulborn"],text):
                need("請確認穢生版本；現有一般傳奇名稱不足以限制該版本。")

            names=[]
            for row in self.db.execute("SELECT DISTINCT name,kind FROM items WHERE realm=? AND kind IN ('unique','base')",(realm,)):
                if len(row["name"])>=2:
                    m=find([row["name"]],text)
                    if m:
                        names.append((m.end()-m.start(),0,m,row["name"],row["kind"],None))
            for entry in self.terms:
                if entry["kind"] not in {"unique","base","item"}:
                    continue
                m=find([entry["alias"]],text)
                if not m:
                    continue
                if entry["status"]=="hold-ambiguous":
                    need("俗稱「"+entry["alias"]+"」多義，請指定正式名稱。")
                    continue
                names.append((m.end()-m.start(),1,m,entry["alias"],entry["kind"],entry["target"]))
            if names:
                max_length=max(x[0] for x in names)
                tight=[x for x in names if x[0]==max_length]
                best=min(tight,key=lambda x:(x[1],x[2].start()))
                _, kind_source, match, name, kind, target = best
                options=self.formal(name,realm,kind) if kind_source==0 else self.paired(target,realm,kind)
                if not options and kind_source==0 and kind in {"base","unique"}:
                    options=self.paired(name,realm,kind)
                if len(options)==1:
                    other={(x[4],x[5] or x[3]) for x in names
                           if x[2].end()<=match.start() or x[2].start()>=match.end()}
                    if any(k=="unique" and n!=(target or name) for k,n in other) or re.search("不要|排除|without|not",text[:match.start()],re.I):
                        need("出現多件物品或否定，請確認要查哪一件。")
                    elif kind=="base" and name in {x for cat in self.grammar["categories"] for x in cat["aliases"]} and not find(self.grammar["concepts"]["base"],text):
                        pass
                    else:
                        entity, identity_source=options[0],"official_span" if kind_source==0 else "attested_or_legacy_alias"
                        use(match,entity["name"])
                else:
                    need("物品正式名稱對應多個或沒有適用版本。")

        category=None
        for item in self.grammar["categories"]:
            m=find(item["aliases"],text)
            if m and m.group().lower()=="盾" and m.start()>0 and text[m.start()-1]=="能":
                m=None
            if m:
                if category and category!=item["id"]:
                    need("出現多種裝備部位，請指定。")
                category=item["id"]
                use(m,"裝備類別")
        if category:
            field("type_filters","category",{"option":category})

        links=re.search(r"(?<!\d)([1-6一二三四五六])\s*(?:連|连|[- ]?link(?:ed)?\b|L(?![a-z]))",text,re.I)
        if links:
            field("socket_filters","links",{"min":number(links[1])});use(links,"至少指定連線數")

        for key in ("armour","energy_shield","item_level"):
            config=self.grammar["bounds"][key]
            m,bound=match_bound(config["aliases"],text)
            if m:
                if bound.get("min",0)>bound.get("max",float("inf")):
                    need("最低值大於最高值，請確認。")
                field(config["section"],config["id"],bound);use(m,key)
                continue
            high=re.search(r"(?:高|頂|顶|high\s+|good\s+)"+literal(config["aliases"]),text,re.I)
            if high:
                use(high,key)
                need("請指定防禦最低值；若要基礎防禦百分位，請明說。")

        craft=find(self.grammar["concepts"]["craft"],text)
        tier=re.search(r"(?<![a-z])T\s*([1-9])(?![0-9A-Za-z])",text,re.I)
        if tier:
            rank=int(tier[1])
            # The intent 'can roll' cannot be replaced with a requirement that the listed item already has the modifier.
            life=find(["最大生命","血量","生命","life"],text)
            if life:
                fact={"kind":"natural_affix_tier","official_stat":"explicit.stat_3299347043","rank":rank,
                      "intent":"can_roll" if craft else "has_roll"}
                if entity and entity["kind"]=="base":
                    base=entity["name"]
                    if realm=="tw":
                        p=self.db.execute("SELECT en FROM paired_entities WHERE tw=? AND kind='base'",(base,)).fetchone()
                        base=p[0] if p else ""
                    verified=self.tier(base,fact["official_stat"],rank)
                    if verified:
                        fact["tier_rows"]=verified
                facts.append(fact)
                use(life,"生命自然詞綴")
                tier=re.search(r"(?<![a-z])T\s*([1-9])(?![0-9A-Za-z])",text,re.I)
            if tier:
                use(tier,"指定 T 階")
            need("請確認底材、來源與物等；T 階不可當成市場的任意固定數字。")

        for key, item in self.grammar["stats"].items():
            if key=="mageblood_roll": continue
            each=key.startswith("empty_")
            if each:
                side="(?:後綴|后缀|後|后)" if key=="empty_suffix" else "(?:前綴|前缀|前)"
                dynamic=re.search(r"(?:空|留|剩)\s*("+NUM+r")\s*(?:個|个|條|条)?\s*"+side,text,re.I)
                if dynamic:
                    stat(item["id"],{"min":number(dynamic[1])});use(dynamic,key);continue
            m,bound=match_bound(item["aliases"],text)
            if m:
                if bound.get("min",0)>bound.get("max",float("inf")):
                    need("最低值大於最高值，請確認。")
                stat(item["id"],bound);use(m,key)
            elif each:
                m=find(item["aliases"],text)
                if m:
                    stat(item["id"],{"min":1});use(m,key)

        for alias, id in sorted(self.long_stats,key=lambda x:len(x[0]),reverse=True):
            m,bound=match_bound([alias],text)
            if m:
                if bound.get("min",0)>bound.get("max",float("inf")):
                    need("最低值大於最高值，請確認。")
                stat(id,bound);use(m,alias)
        craft=find(self.grammar["concepts"]["craft"],text)
        if craft:
            facts.append({"kind":"craft","method":"requires_room_or_method_confirmation"})
            use(craft,"製裝需求")
            if not any(x.startswith("pseudo.pseudo_number_of_empty_") for x in conditions):
                need("請確認要找可製作底材，還是已經有工藝詞綴的成品。")

        build=find(self.grammar["concepts"]["rf"],text)
        if build:
            early=find(self.grammar["concepts"]["starter"],text) is not None
            cheap=find(self.grammar["concepts"]["cheap"],text) is not None
            use(build,"正義之火")
            for tag in ("starter","cheap"):
                m=find(self.grammar["concepts"][tag],text)
                if m: use(m,tag)
            facts.append({"kind":"build","build":"righteous_fire","category":category,
                          "stage":"starter" if early else None,"budget":"low_unspecified" if cheap else None})
            need("請確認可用預算、版本及要優先的火抗上限／回復，再推薦適用裝備。")

        base_ask=find(self.grammar["concepts"]["base"],text)
        if base_ask: use(base_ask,"底材意圖")
        if find(self.grammar["concepts"]["ambiguous"],text):
            need("詞意有歧義，請補目標與數值。")

        text=re.sub(r"(?i)\b(?:buy|WTB|looking\s+for|want(?:\s+to\s+buy)?|find|with|a|an|the|please|for|need)\b"," ",text)
        text=re.sub(r"(?:幫我|帮我|我想|我需要|有沒有|有没有|有無|想找|想買|想买|請問|请问|用的|能不能|可以|應該|应该|裝備|装备|的|要找|要買|要买|找|買|买|求)"," ",text)
        residual=re.sub(r"^[\s,，。！？!?：:、.]+|[\s,，。！？!?：:、.]+$","",text)
        if residual:
            need("有未辨識文字。")
        if not (entity or category or filters or conditions or facts):
            need("還沒有可用的物品或條件。")

        req=None
        if not pending:
            request={"status":{"option":"online"},"stats":[{"type":"and","filters":[
                {"id":id,"value":value,"disabled":False} for id,value in sorted(conditions.items())]}],"filters":filters}
            if entity:
                if entity["kind"]=="unique":
                    request["name"]=entity["name"]
                    request["type"]=entity["base"]
                else:
                    request["type"]=entity["base"]
            req={"query":request,"sort":{"price":"asc"}}
        return {"realm":realm,"item":entity,"identity_source":identity_source,"filters":filters,"stats":conditions,
                "facts":facts,"recognized":recognized,"leftover":residual,"needs_confirmation":bool(pending),
                "reasons":pending,"trade_json":req,"paid_ai_calls":0}

if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database")
    parser.add_argument("sentence")
    parser.add_argument("--realm",choices=("tw","en"),default="tw")
    a=parser.parse_args()
    print(json.dumps(Resolver(a.database).parse(a.sentence,a.realm),ensure_ascii=False,indent=2))
