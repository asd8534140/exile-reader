"""Project named-item roll candidates from the unchanged, locked handoff.15 SQLite file."""
from collections import defaultdict
import hashlib
import json
from pathlib import Path
import re
import sqlite3
import sys

catalog = Path(sys.argv[1]).resolve()
if hashlib.sha256(catalog.read_bytes()).hexdigest() != "1c10ff6439fa655edc476aa68f75b7e4be00123cc0dc0ad23520658220417eda":
    raise SystemExit("Expected the approved handoff.15 SQLite catalog")
root = Path(__file__).resolve().parents[1] / "dist"
export = json.loads((root / "handoff-knowledge.js").read_text().split("=", 1)[1].strip().removesuffix(";"))
with sqlite3.connect(f"{catalog.as_uri()}?mode=ro", uri=True) as db:
    wordings = defaultdict(set)
    for stat_id, text in db.execute("SELECT id,text FROM stat_wordings WHERE realm='en' AND id LIKE 'explicit.%'"):
        wordings[text].add(stat_id)
    tw_stats = dict(db.execute("SELECT id,text FROM stats WHERE realm='tw' AND category='explicit'"))
    rows = defaultdict(set)
    for (entry,) in db.execute("SELECT values_json FROM related_source WHERE domain='unique-ranges'"):
        en, text, low, high = json.loads(entry)
        rows[en].add((text, low, high))

def label(text):
    return re.sub(r"\s+", " ", re.sub(r"[+-]?#%?", "", text)).strip()

profiles = []
for en, tw in export["pairs"]:
    if export["identities"]["en"].get(en, ("",))[0] != "unique":
        continue
    known = rows[en]
    if not known:
        continue
    stats = []
    for text, low, high in sorted(known):
        ids = wordings[text]
        if text.count("#") != 1 or "\n" in text or len(ids) != 1:
            continue
        stat_id = next(iter(ids))
        tw_text = tw_stats.get(stat_id)
        if not tw_text or tw_text.count("#") != 1 or "\n" in tw_text:
            continue
        if not all(re.fullmatch(r"-?\d+", v) for v in (low, high)) or int(low) > int(high):
            continue
        unit = "%" if "#%" in text else ""
        if bool(unit) != ("#%" in tw_text):
            continue
        sources = ["handoff.15:related_source/unique-ranges", "handoff.15:stats/stat_wordings"]
        aliases = [label(text).casefold()]
        if en == "Widowhail" and stat_id == "explicit.stat_1200678966":
            assert (int(low), int(high), unit) == (150, 250, "%")
            sources.extend(["handoff.15:affix_trade_link/QuiverModifierEffectUnique__1", "https://poedb.tw/tw/Widowhail"])
            aliases.extend(["你箭袋詞綴的效果", "箭袋詞綴的效果", "箭袋詞綴效果", "箭袋效果", "quiver effect", "quiver mod effect"])
        stats.append(dict(id=stat_id, label="箭袋詞綴效果" if en == "Widowhail" else label(tw_text), aliases=aliases, unit=unit,
                          min=int(low), max=int(high), sources=sources))
    if stats:
        profiles.append(dict(key=en.casefold(), names=dict(tw=tw, international=en),
                             percentCount=sum("#%" in text for text, _, _ in known),
                             stats=stats, currentRollBounds=en == "Widowhail"))
assert any(p["key"] == "widowhail" and p["stats"][0]["id"] == "explicit.stat_1200678966" for p in profiles)
(root / "research-data.js").write_text(
    "globalThis.RoomResearchProfiles=" + json.dumps(profiles, separators=(",", ":"), ensure_ascii=False) + ";\n")
print(len(profiles), "item profiles;", sum(len(p["stats"]) for p in profiles), "item–stat candidates")
