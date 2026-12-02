"""Exercise confidence values absent from the bundled search snapshot."""
import json
from pathlib import Path
import sys
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import catalog

life = "pseudo.pseudo_total_life"
chaos = "pseudo.pseudo_total_chaos_resistance"
load = catalog.lines
knowledge = [
    f"八成別名\t{life}\t生命\t80",
    f"次低權重\t{life}\t生命\t79",
    f"雙義別名\t{life}\t生命\t90",
    f"雙義別名\t{chaos}\t混抗\t100",
    f"重複同義\t{life}\t生命\t85",
    f"重複同義\t{life}\t生命\t95",
]
with patch.object(catalog, "lines", side_effect=lambda name: knowledge if name.startswith("search-") else load(name)):
    source = catalog.runtime_catalog()

decoder = json.JSONDecoder()
rows, _ = decoder.raw_decode(source.split("const rows = ", 1)[1])
conflicts, _ = decoder.raw_decode(source.split("const ambiguous = new Set(", 1)[1])
index = {stat_id: aliases for stat_id, _, _, aliases in rows}
assert "八成別名" in index[life] and "重複同義" in index[life]
assert "次低權重" not in index[life]
assert "雙義別名" in conflicts
assert all("雙義別名" not in aliases for aliases in index.values())
print("Catalogue confidence threshold, duplicate IDs and ambiguous IDs passed.")
