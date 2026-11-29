#!/usr/bin/env python3
"""Verify attested aliases, ambiguous scope and older official names."""
import json
from pathlib import Path
import sys

from verify_update import verify_pair
from query import Resolver


def check(db):
    assert db.execute("SELECT COUNT(*) FROM unique_usage_profile").fetchone()==(3,)
    assert db.execute("SELECT COUNT(*) FROM unique_usage_alias").fetchone()==(3,)
    assert db.execute("SELECT status FROM terms WHERE alias='神主拳'").fetchone()==("active",)
    assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone()==(957,)
    resolver=Resolver(Path(db.execute("PRAGMA database_list").fetchone()[2]))
    evidence={}
    try:
        for realm,name,based in (("tw","冰點低語","毒牙長杖"),("en","The Whispering Ice","Vile Staff")):
            actual=resolver.parse("冰語杖",realm)
            assert actual["item"]["name"]==name and actual["item"]["base"]==based
            assert not actual["needs_confirmation"] and not actual["stats"],actual
            evidence[realm]=actual["item"]
        for term in ("冰雨","神主拳"):
            actual=resolver.parse(term)
            assert actual["needs_confirmation"] and actual["trade_json"] is None
            evidence[term]=actual["reasons"]
        formal=resolver.parse("多里亞尼之拳")
        assert formal["item"]["name"]=="多里亞尼之拳" and not formal["needs_confirmation"]
        assert resolver.parse("囚神杵")["needs_confirmation"]
    finally:
        resolver.db.close()
    return {"official_and_alias_lookup":evidence,"profiles":3,"legacy_gpt_records":957}


if __name__=="__main__":
    print(json.dumps(verify_pair(*(Path(p) for p in sys.argv[1:]),check),ensure_ascii=False,indent=2))
