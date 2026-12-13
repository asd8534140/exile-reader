"""maapro tactics 子命令：plan / adapt / eval / pack / learn / bundle / review（全部離線、零 Token）。"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from maapro import jsonio, maares, records
from maapro.tactics import evaluate, learn, tpack
from maapro.tactics import kb as K
from maapro.tactics.engine import Planner, Priors, adapt_native


def _out(obj) -> None:
    print(json.dumps(obj, ensure_ascii=False, indent=2))


def _rules(p: Path | None) -> dict:
    return jsonio.load(p) if p else {}


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(prog="maapro tactics")
    sub = ap.add_subparsers(dest="cmd", required=True)

    def add(name, maa=True, theme=False):
        p = sub.add_parser(name)
        if maa:
            p.add_argument("--maa", required=True, type=Path)
        if theme:
            p.add_argument("--theme", default="Phantom", choices=maares.THEMES)
            p.add_argument("--roster", type=Path, help="MAA OperBoxInfo 回調 JSON 或 {幹員: 精英}")
            p.add_argument("--rules", type=Path)
        return p

    p = add("plan", theme=True)
    p.add_argument("--stage", required=True)
    p.add_argument("--explain", action="store_true")
    add("adapt", theme=True).add_argument("--stage", required=True)
    p = add("eval")
    p.add_argument("--rules", type=Path)
    p.add_argument("--split", default="test", choices=("test", "train", "all"))
    p = add("pack", theme=True)
    p.add_argument("--out", required=True, type=Path)
    p.add_argument("--stages", nargs="*")
    for name in ("learn", "bundle"):
        p = add(name, maa=False)
        p.add_argument("--runs", type=Path, help="records runs.jsonl（預設 stdin）")
        p.add_argument("--rules", type=Path)
        p.add_argument("--out", required=True, type=Path)
        if name == "learn":
            p.add_argument("--min-battles", type=int, default=5)
            p.add_argument("--loss-lower", type=float, default=0.25)
    p = add("review", maa=False)
    p.add_argument("--rules", type=Path)
    p.add_argument("--patch", required=True, type=Path)
    p.add_argument("--out", required=True, type=Path)
    a = ap.parse_args(argv)

    if a.cmd in ("plan", "adapt", "pack"):
        m = maares.MaaTree(a.maa)
        roster = K.Roster.load(a.roster)
        rules = _rules(a.rules)
        if a.cmd == "pack":
            gen = tpack.generate(m, a.theme, roster, rules, stages=a.stages)
            tpack.write(gen, a.out)
            _out({"out": str(a.out), "profiles": {k: len(v["patches"]) for k, v in gen["pack"]["profiles"].items()}})
            return 0
        maps = m.stage_maps(a.theme, a.stage)
        if not maps:
            _out({"error": f"找不到地圖：{a.stage}"})
            return 1
        kb, _ = tpack.load_kb(m, a.theme)
        if a.cmd == "plan":
            res = Planner(kb, roster, Priors(), rules).plan(a.stage, maps[0]["tiles"])
            _out(res if a.explain else res["doc"])
            return 0
        rel = m.autopilot_files(a.theme).get(a.stage)
        if rel is None:
            _out({"error": f"官方沒有 {a.stage} 的作業，請用 plan"})
            return 1
        doc, changes = adapt_native(kb, roster, m.load_official(rel)[0], maps[0]["tiles"])
        _out({"changes": changes, "doc": doc})
        return 0
    if a.cmd == "eval":
        cases = evaluate.dataset(maares.MaaTree(a.maa))
        tr, te = evaluate.split(cases)
        cs = {"test": te, "train": tr, "all": cases}[a.split]
        rules = _rules(a.rules)
        _out({meth: {k: v for k, v in evaluate.run(cs, meth, rules=rules).items() if k != "rows"}
              for meth in ("draft_v01", "engine")} | {"cases": len(cs)})
        return 0
    if a.cmd in ("learn", "bundle"):
        src = a.runs.read_text(encoding="utf-8").splitlines() if a.runs else sys.stdin
        runs = records.from_jsonl(src)
        rules = _rules(a.rules)
        if a.cmd == "learn":
            new, changes = learn.propose(runs, rules, min_battles=a.min_battles, loss_lower=a.loss_lower)
            jsonio.dump(new, a.out)
            _out({"out": str(a.out), "changes": changes})
            return 0
        a.out.mkdir(parents=True, exist_ok=True)
        for name, text in learn.bundle(runs, rules).items():
            (a.out / name).write_text(text, encoding="utf-8")
        _out({"out": str(a.out)})
        return 0
    if a.cmd == "review":
        try:
            new = learn.apply_review(_rules(a.rules), jsonio.load(a.patch))
        except ValueError as e:
            _out({"error": str(e)})
            return 1
        jsonio.dump(new, a.out)
        _out({"out": str(a.out)})
        return 0
    return 2
