"""Measure desktop matcher initialization and offline preview plus JSON encoding."""
import argparse
from hashlib import file_digest
import json
from pathlib import Path
import platform
from statistics import median, quantiles
from time import perf_counter

from match import CompositeMatcher
from trade_preview import preview

CASES = (
    ("tw", "冥河腰帶、未鑑定階級5、物等85以上、稀有裝備", True),
    ("tw", "紫晶戒指、已鑑定、右旋催化劑品質至少18%、稀有裝備、空前綴至少1", True),
    ("tw", "鋼鑄戒指、力敏智總和至少110、生命85以上", False),
    ("en", "Amethyst Ring; synthesised item; dexterity at least 38; uncorrupted", True),
    ("en", "Spine Bow; magic item; unidentified item tier 5; fractured item; item level at least 83", True),
    ("en", "Onyx Amulet; uncrafted; unidentified; life at least 65", False),
)


def measure(database, revision, samples):
    report = {
        "parser_revision": revision, "platform": platform.system(),
        "architecture": platform.machine(), "python": platform.python_version(),
        "clock": "perf_counter", "markets_called": False, "android": False,
        "per_realm": {},
    }
    with database.open("rb") as data:
        report["catalog_sha256"] = file_digest(data, "sha256").hexdigest()
    for realm in ("tw", "en"):
        cases = tuple((phrase, ready) for locale, phrase, ready in CASES if locale == realm)
        start = perf_counter()
        matcher = CompositeMatcher(database, realm)
        open_ms = (perf_counter() - start) * 1000
        try:
            timings = []
            for index in range(samples + 1):
                phrase, ready = cases[index % len(cases)]
                start = perf_counter()
                result = preview(matcher, phrase)
                json.dumps(result, ensure_ascii=False)
                timings.append((perf_counter() - start) * 1000)
                assert (result["trade_json"] is not None) == ready and not result["live_query"], result
            first, *warm = timings
            report["per_realm"][realm] = {
                "cases": [phrase for phrase, _ in cases], "samples": samples,
                "matcher_init_ms": round(open_ms, 3), "first_preview_ms": round(first, 3),
                "warm_median_ms": round(median(warm), 3),
                "warm_p95_ms": round(quantiles(warm, n=20)[18], 3),
                "warm_max_ms": round(max(warm), 3),
            }
        finally:
            matcher.affixes.db.close()
    return report


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    cli.add_argument("--revision", required=True)
    cli.add_argument("--samples", type=int, default=60)
    args = cli.parse_args()
    if args.samples < 20:
        cli.error("use at least 20 warm samples to estimate a p95")
    print(json.dumps(measure(args.database, args.revision, args.samples), ensure_ascii=False, indent=2))
