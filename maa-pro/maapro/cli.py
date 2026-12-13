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
  maapro triage   --maa <MAA目錄> --issues <issues.json 或 research-v3.json> [--packs packs]  # 研究問題重新驗證分級
  maapro packs    --packs <packs目錄>                                                        # 列出主題/設定檔/開局
  maapro select   --maa <MAA目錄> --packs <packs目錄> --use phantom=fixes mizuki=fixes [--opening ID --set k=v]
                  [--allow-candidate] [--dry-run] [--ctx k=v ...]   # 統一切換：多主題一代安裝＋輸出開局任務參數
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
from maapro import openings as _openings
from maapro import triage as _triage
from maapro import jsonio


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


def _list_packs(root: Path) -> list[dict]:
    out = []
    for d in sorted(Path(root).iterdir()):
        if not (d / "pack.json").is_file():
            continue
        pk = _build.Pack.load(d)
        ops = jsonio.load(d / "openings.json")["openings"] if (d / "openings.json").is_file() else []
        out.append({"dir": d.name, "theme": pk.theme, "version": pk.meta.get("version"),
                    "profiles": {n: {"deployable": pk.is_deployable(n), "patches": p.get("patches", [])}
                                 for n, p in pk.meta["profiles"].items()},
                    "openings": [{"id": o["id"], "deployable": o.get("deployable", False),
                                  "validation_errors": o.get("validation_errors", [])} for o in ops]})
    return out


def _select(a) -> int:
    root = Path(a.packs)
    selection = []
    for item in a.use:
        if "=" not in item:
            raise SystemExit(f"--use 需要 主題目錄=設定檔：{item}")
        d, prof = item.split("=", 1)
        selection.append((_build.Pack.load(root / d), prof))
    ctx = _ctx(a.ctx)
    out: dict = {}
    if a.opening:
        theme_dirs = {pk.theme: d for (pk, _), d in zip(selection, (i.split("=")[0] for i in a.use))}
        od = next((root / d for d in sorted(p.name for p in root.iterdir())
                   if (root / d / "openings.json").is_file()
                   and any(o["id"] == a.opening for o in jsonio.load(root / d / "openings.json")["openings"])), None)
        if od is None:
            raise SystemExit(f"找不到開局：{a.opening}")
        ops = jsonio.load(od / "openings.json")["openings"]
        o = _openings.resolve(ops, a.opening, _ctx(a.set))
        if o["params"]["theme"] not in theme_dirs:
            raise SystemExit(f"開局 {a.opening} 的主題 {o['params']['theme']} 不在 --use 選取中")
        o["validation_errors"] = _openings.validate_params(o["params"], maares.MaaTree(a.maa))
        if not o["deployable"] and not a.allow_candidate:
            out["opening"] = {"action": "refused", "id": a.opening,
                              "reason": "開局為理論候選（deployable=false），需 --allow-candidate 才輸出任務參數"}
        elif o["validation_errors"]:
            out["opening"] = {"action": "invalid", **o}
        else:
            out["opening"] = {"action": "ok", **o}
    inst = _install.Installer(a.maa)
    if a.dry_run:
        bad = [f"{p.theme}:{prof}" for p, prof in selection if not p.is_deployable(prof)]
        if bad and not a.allow_candidate:
            out["resources"] = {"action": "refused", "reason": f"含理論候選設定檔 {bad}"}
        else:
            res = _build.build_selection(inst.tree(), selection, ctx)
            out["resources"] = {"action": "dry_run", "deployable": res.manifest["deployable"],
                                "outputs": sorted(res.manifest["outputs"]),
                                "warnings": len([i for i in res.issues if i.level == "warning"])}
    else:
        out["resources"] = inst.ensure_selection(selection, ctx, allow_candidate=a.allow_candidate)
    _print(out)
    return 0


def main(argv: list[str] | None = None) -> int:
    argv = sys.argv[1:] if argv is None else argv
    if argv[:1] == ["tactics"]:
        from maapro.tactics import cli as _tactics
        return _tactics.main(argv[1:])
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
    p = add("install")
    p.add_argument("--build", required=True, type=Path)
    p.add_argument("--allow-candidate", action="store_true")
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
    p = add("triage")
    p.add_argument("--issues", required=True, type=Path)
    p.add_argument("--packs", type=Path)
    add("packs", maa=False).add_argument("--packs", required=True, type=Path)
    p = add("select")
    p.add_argument("--packs", required=True, type=Path)
    p.add_argument("--use", nargs="+", required=True, help="主題目錄=設定檔，例如 phantom=fixes")
    p.add_argument("--opening")
    p.add_argument("--set", nargs="*", help="覆寫開局參數 k=v（例 difficulty=7）")
    p.add_argument("--allow-candidate", action="store_true")
    p.add_argument("--dry-run", action="store_true", help="只建置驗證，不安裝")
    p.add_argument("--ctx", nargs="*")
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
            _print(_install.Installer(a.maa).install(a.build, allow_candidate=a.allow_candidate))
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
        if a.cmd == "triage":
            data = jsonio.load(a.issues)
            issues = data["issues"] if isinstance(data, dict) else data
            _print(_triage.triage(maares.MaaTree(a.maa), issues, a.packs))
            return 0
        if a.cmd == "packs":
            _print(_list_packs(a.packs))
            return 0
        if a.cmd == "select":
            return _select(a)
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
