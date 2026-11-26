#!/usr/bin/env python3
"""Census of official name-only lookup and explicit item/base selections."""
from collections import Counter
import argparse
import json

from resolve import OfficialChoice


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database")
    args = parser.parse_args()
    resolver = OfficialChoice(args.database)
    totals = {}
    pending = []
    for realm in ("tw", "en"):
        for kind in ("unique", "base"):
            counts = Counter()
            rows = resolver.db.execute("""SELECT DISTINCT name, base, discriminator FROM items
                                       WHERE realm=? AND kind=? ORDER BY name,base,discriminator""",
                                       (realm, kind))
            for name, base, discriminator in rows:
                counts["total"] += 1
                plain = resolver.draft(realm, name)
                selected = resolver.draft(realm, name, base, kind)
                if plain["trade_json"] is not None:
                    counts["name_only"] += 1
                    assert plain["item"] == selected["item"]
                if selected["trade_json"] is None:
                    counts["needs_further_confirmation"] += 1
                    pending.append({"realm": realm, "kind": kind, "name": name, "base": base,
                                    "discriminator": discriminator, "choices": selected["choices"]})
                    continue
                counts["with_selection"] += 1
                item = selected["item"]
                assert (item["name"], item["base"], item["kind"], item["discriminator"]) == (
                    name, base, kind, discriminator)
                query = selected["trade_json"]["query"]
                assert query["type"] == base
                assert query.get("name") == (name if kind == "unique" else None)
            totals[f"{realm}/{kind}"] = dict(counts)
    print(json.dumps({"totals": totals, "pending": pending}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
