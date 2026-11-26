#!/usr/bin/env python3
"""Build bilingual DoT and minion stat concepts from pinned official IDs."""
import argparse
import json
from pathlib import Path
import unicodedata

from package import extend

PARENT="58ec07816f8590fc01a6a592909dd58dcbe6e52b7884342dc992c40b8ae719ee"
VERSION="gpt-pure-3.30-2026.11.27-handoff.11"
REFERENCES=[
    "https://poedb.tw/tw/Damage_over_time","https://poedb.tw/tw/The_Hunter",
    "https://poedb.tw/us/Cane_of_Unravelling","https://poedb.tw/tw/Minion",
]
EFFECTS=(
    ("fire_dot_multiplier","3382807662","+#% to Fire Damage over Time Multiplier","+#% 火焰持續傷害加成",
     ("火焰持續傷害加成","fire damage over time multiplier","fire dot multi")),
    ("cold_dot_multiplier","1950806024","+#% to Cold Damage over Time Multiplier","+#% 冰冷持續傷害加成",
     ("冰冷持續傷害加成","cold damage over time multiplier","cold dot multi")),
    ("physical_dot_multiplier","1314617696","+#% to Physical Damage over Time Multiplier","+#% 物理持續傷害加成",
     ("物理持續傷害加成","physical damage over time multiplier","physical dot multi")),
    ("chaos_dot_multiplier","4055307827","+#% to Chaos Damage over Time Multiplier","+#% 混沌持續傷害加成",
     ("混沌持續傷害加成","chaos damage over time multiplier","chaos dot multi")),
    ("non_ailment_chaos_dot_multiplier","1653010703","+#% to Non-Ailment Chaos Damage over Time Multiplier",
     "+#% 非異常狀態的混沌持續傷害加成",
     ("非異常狀態的混沌持續傷害加成","非異常狀態混沌持續傷害加成",
      "non-ailment chaos damage over time multiplier","non-ailment chaos dot multi")),
    ("minion_damage","1589917703","Minions deal #% increased Damage","增加 #% 召喚物所造成的傷害",
     ("召喚物傷害","召喚物所造成的傷害","minion damage")),
    ("minion_life","770672621","Minions have #% increased maximum Life","召喚物增加 #% 最大生命",
     ("召喚物最大生命","召喚物生命","minion maximum life","minion life")),
    ("minion_attack_cast_speed","3091578504","Minions have #% increased Attack and Cast Speed","召喚物增加 #% 攻擊和施放速度",
     ("召喚物攻擊和施放速度","召喚物攻擊與施放速度","minion attack and cast speed")),
    ("minion_movement_speed","174664100","Minions have #% increased Movement Speed","召喚物增加 #% 移動速度",
     ("召喚物移動速度","minion movement speed")),
)


def normalized(text):
    return unicodedata.normalize("NFKC",text).strip().casefold()


def populate(db):
    db.execute("CREATE TABLE affix_scoped_vocabulary(concept TEXT PRIMARY KEY,data TEXT NOT NULL) WITHOUT ROWID")
    present={row[0] for row in db.execute("SELECT alias FROM affix_alias")}
    for data, in db.execute("SELECT data FROM affix_vocabulary"):
        present.update(normalized(alias) for alias in json.loads(data)["terms"])
    total=0
    for key,ident,en,tw,aliases in EFFECTS:
        stat_id="explicit.stat_"+ident
        actual=dict(db.execute("SELECT realm,text FROM stats WHERE id=?", (stat_id,)))
        assert actual=={"en":en,"tw":tw},(key,actual)
        cleaned={normalized(alias) for alias in aliases}
        assert not (present & cleaned),key
        present.update(cleaned)
        total+=len(cleaned)
        entry={"key":key,"ids":[stat_id],"measure":"percent","domain":key,"terms":aliases}
        db.execute("INSERT INTO affix_scoped_vocabulary VALUES(?,?)",(key,json.dumps(entry,ensure_ascii=False)))
    return {"counts":{"concepts":len(EFFECTS),"aliases":total,"verified_realm_wordings":2*len(EFFECTS)}}


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"scoped_stat_vocabulary",populate,REFERENCES),
                     ensure_ascii=False,indent=2))
