"""把 MAA-Pro-Roguelike-Research-v3.zip（已解壓）轉成 tools/data/research-v3.json。只執行一次；之後 gen_packs 只讀這份資料。

  python3 -I tools/import_research_v3.py --zip-dir <解壓目錄> --maa <MAA目錄>

只取結構化欄位（問題清單、上游 dev-v2 招募差異、開局候選、收藏品配對假說），不複製研究包的程式或整份 JSON。
解壓內容視為不可信資料：只用 json 解析，不執行其中任何檔案。
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from maapro import jsonio, maares  # noqa: E402

KEEP = ("id", "theme", "stage", "pointer", "code", "status", "priority", "observed")


def recruit_delta(official: dict, upstream: dict) -> list[dict]:
    """官方 v6.23.3 → 上游 dev-v2 的招募差異，轉成 maapro recruitment ops（以名稱定位）。"""
    ops = []
    og = {g["name"]: g for g in official["priority"]}
    for ug in upstream["priority"]:
        g = og.get(ug["name"])
        if g is None:
            continue  # 新增組不在此處理（目前沒有）
        names = [o["name"] for o in g["opers"]]
        prev = None
        seen: dict[str, int] = {}
        for uo in ug["opers"]:
            k = seen.get(uo["name"], 0)
            seen[uo["name"]] = k + 1
            occ = [i for i, n in enumerate(names) if n == uo["name"]]
            if len(occ) > 1 or k > 0:
                # 同組重複出現的幹員（MaaCore 以後者覆蓋前者）：按出現次序比對；有差異也不改（set_oper 只能定位第一個）
                prev = uo["name"]
                continue
            if uo["name"] not in names:
                op = {"op": "add_oper", "group": ug["name"], "oper": uo}
                if prev:
                    op["after"] = prev
                elif names:
                    op["before"] = names[0]
                ops.append(op)
            else:
                oo = g["opers"][names.index(uo["name"])]
                diff = {k: uo.get(k) for k in set(oo) | set(uo) if oo.get(k) != uo.get(k)}
                if diff:
                    ops.append({"op": "set_oper", "group": ug["name"], "oper": uo["name"], "fields": diff})
            prev = uo["name"]
    return ops


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--zip-dir", required=True, type=Path)
    ap.add_argument("--maa", required=True, type=Path)
    ap.add_argument("--out", type=Path, default=ROOT / "tools" / "data" / "research-v3.json")
    a = ap.parse_args()
    z = a.zip_dir
    maa = maares.MaaTree(a.maa)
    issues = [{k: i.get(k) for k in KEEP} for i in json.loads((z / "audit/issues.json").read_text(encoding="utf-8"))]
    cat = json.loads((z / "themes/catalog.json").read_text(encoding="utf-8"))
    openings: dict[str, list[dict]] = {}
    pairs: dict[str, list[dict]] = {}
    for t in cat["themes"]:
        if t["id"] not in maares.THEMES:
            continue
        for o in t.get("opening_candidates", []):
            openings.setdefault(t["id"], []).append(
                {"id": o["id"], "objective": o.get("objective"), "params": o["params"],
                 "required_user_input": o.get("required_user_input", []), "source": "themes/catalog.json"})
        pairs[t["id"]] = t.get("synergies", [])
    mz = z / "mizuki/task-profiles.json"
    if mz.is_file():
        seen = {json.dumps(o["params"], sort_keys=True) for o in openings.get("Mizuki", [])}
        for o in json.loads(mz.read_text(encoding="utf-8")):
            k = json.dumps(o["params"], sort_keys=True)
            if k not in seen:
                seen.add(k)
                openings.setdefault("Mizuki", []).append(
                    {"id": f"Mizuki-{o['id']}", "objective": o.get("objective"), "params": o["params"],
                     "required_user_input": [], "requirements": o.get("requirements", []),
                     "source": "mizuki/task-profiles.json"})
    deltas = {}
    for t in maares.THEMES:
        up = z / f"upstream/resource/roguelike/{t}/recruitment.json"
        if up.is_file():
            deltas[t] = recruit_delta(maa.load_official(maares.rel_recruitment(t))[0],
                                      json.loads(up.read_text(encoding="utf-8")))
    jsonio.dump({"source": "MAA-Pro-Roguelike-Research-v3.zip", "native_branch": cat.get("native_branch"),
                 "date": cat.get("date"), "game_runs": 0, "issues": issues, "openings": openings,
                 "relic_pairs": pairs, "upstream_recruitment_delta": deltas}, a.out)
    print(a.out, len(issues), {t: len(v) for t, v in deltas.items()}, {t: len(v) for t, v in openings.items()})
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
