"""maapro 命令列。所有輸出為 JSON（方便 Codex / AUTO-MAS / MaaPilot 解析）。

  maapro audit    --maa <MAA目錄> [--theme Phantom]
  maapro build    --maa <MAA目錄> --pack <策略包> --profile <名> --out <目錄> [--ctx k=v ...]
  maapro install  --maa <MAA目錄> --build <建置目錄>
  maapro ensure   --maa <MAA目錄> --pack <策略包> --profile <名> [--ctx k=v ...]   # 掛機前呼叫
  maapro status   --maa <MAA目錄>
  maapro rollback --maa <MAA目錄> [--to gNNNN]
  maapro uninstall --maa <MAA目錄>
  maapro draft    --maa <MAA目錄> --stage <關卡名> [--theme Phantom]
  maapro synergy  --maa <MAA目錄> [--theme Phantom] [--team 甲,乙] [--owned 收藏品,...]   # 收藏品協同分析/評分
  maapro parse    --profile <名> < callbacks.jsonl > runs.jsonl
  maapro compare  --baseline <名> --candidate <名> [--min-runs 30] < runs.jsonl
退出碼：0 成功；1 執行失敗（含驗證失敗）；2 參數錯誤。ensure 退回原版時仍回 0（不阻斷掛機），結果裡 action=fallback_original。
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from maapro import audit as _audit
from maapro import build as _build
from maapro import draft as _draft
from maapro import install as _install
from maapro import maares, records
from maapro import synergy as _synergy


def _ctx(items: list[str] | None) -> dict:
    out: dict = {}
    for it in items or []:
        if "=" not in it:
            raise SystemExit(f"--ctx 需要 k=v：{it}")
        k, v = it.split("=", 1)
        out[k] = int(v) if v.lstrip("-").isdigit() else v
    return out


def _print(obj) -> None:
    sys.stdout.write(json.dumps(obj, ensure_ascii=False, indent=2, default=str) + "\n")


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(prog="maapro")
    sub = ap.add_subparsers(dest="cmd", required=True)

    def add(name, *, maa=True, pack=False):
        p = sub.add_parser(name)
        if maa:
            p.add_argument("--maa", required=True, type=Path)
        if pack:
            p.add_argument("--pack", required=True, type=Path)
            p.add_argument("--profile", required=True)
            p.add_argument("--ctx", nargs="*")
        return p

    add("audit").add_argument("--theme", default="Phantom")
    add("build", pack=True).add_argument("--out", required=True, type=Path)
    add("install").add_argument("--build", required=True, type=Path)
    add("ensure", pack=True).add_argument("--allow-candidate", action="store_true")
    add("status")
    add("rollback").add_argument("--to")
    add("uninstall")
    p = add("draft")
    p.add_argument("--stage", required=True)
    p.add_argument("--theme", default="Phantom")
    p = add("synergy")
    p.add_argument("--theme", default="Phantom")
    p.add_argument("--team", default="")
    p.add_argument("--owned", default="")
    p.add_argument("--min-rarity", type=int, default=4)
    add("parse", maa=False).add_argument("--profile", required=True)
    p = add("compare", maa=False)
    p.add_argument("--baseline", required=True)
    p.add_argument("--candidate", required=True)
    p.add_argument("--min-runs", type=int, default=30)
    a = ap.parse_args(argv)

    try:
        if a.cmd == "audit":
            r = _audit.audit(maares.MaaTree(a.maa), a.theme)
            _print(r)
            return 0
        if a.cmd == "build":
            inst = _install.Installer(a.maa)
            res = _build.build(inst.tree(), _build.Pack.load(a.pack), a.profile, _ctx(a.ctx))
            _build.write(res, a.out)
            _print({"out": str(a.out), "manifest": res.manifest, "warnings": [str(i) for i in res.issues]})
            return 0
        if a.cmd == "install":
            _print(_install.Installer(a.maa).install(a.build))
            return 0
        if a.cmd == "ensure":
            _print(_install.Installer(a.maa).ensure(_build.Pack.load(a.pack), a.profile, _ctx(a.ctx),
                                                    allow_candidate=a.allow_candidate))
            return 0
        if a.cmd == "status":
            _print(_install.Installer(a.maa).status())
            return 0
        if a.cmd == "rollback":
            g = _install.Installer(a.maa).rollback(a.to)
            _print({"current": g["id"] if g else None})
            return 0
        if a.cmd == "uninstall":
            _install.Installer(a.maa).uninstall()
            _print({"current": None})
            return 0
        if a.cmd == "draft":
            m = maares.MaaTree(a.maa)
            maps = m.stage_maps(a.theme, a.stage)
            if not maps:
                raise SystemExit(f"找不到地圖：{a.stage}")
            rec = m.load_official(maares.rel_recruitment(a.theme))[0]
            _print(_draft.generate(a.stage, maps[0]["tiles"], {g["name"] for g in rec["priority"]}))
            return 0
        if a.cmd == "synergy":
            m = maares.MaaTree(a.maa)
            bc = m.battle_chars()
            shop = m.load_official(maares.rel_shopping(a.theme))[0]
            ana = _synergy.analyse(shop, m.load_official(maares.rel_recruitment(a.theme))[0], bc,
                                   min_rarity=a.min_rarity)
            out = {"theme": a.theme, "analysis": ana, "patch": _synergy.shop_patch(a.theme, ana)}
            team = [x for x in a.team.split(",") if x]
            if team:
                out["team_score"] = _synergy.score_team(team, shop, bc, owned=[x for x in a.owned.split(",") if x])
            _print(out)
            return 0
        if a.cmd == "parse":
            sys.stdout.write(records.to_jsonl(records.parse_callbacks(sys.stdin, a.profile)))
            return 0
        if a.cmd == "compare":
            _print(records.compare(records.from_jsonl(sys.stdin), a.baseline, a.candidate, a.min_runs))
            return 0
    except _build.BuildError as e:
        _print({"error": str(e), "issues": [str(i) for i in e.issues]})
        return 1
    except (_install.InstallError, FileNotFoundError) as e:
        _print({"error": str(e)})
        return 1
    return 2


if __name__ == "__main__":
    raise SystemExit(main())
