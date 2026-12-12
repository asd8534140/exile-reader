"""產生 v0.3 各主題獨立策略包（packs/<theme>/）。可重現：同一份 MAA 資源 → 相同輸出。

  python3 tools/gen_packs.py --maa <MAA目錄> [--out packs]

每包三類設定檔（schema 2，build.py 強制）：
- baseline   deployable=true   純原版，A/B 對照組
- fixes      deployable=true   只含 static_verified 修補（audit 證明永不成功的條目；op 皆 optional，上游修好自動略過）
- candidate* deployable=false  理論候選（必須 --allow-candidate 才能裝，僅供 A/B）

不讀寫 strategies/phantom（v0.1/v0.2 批次測試使用中）；只從中複製 v0.1 草稿內容。
"""
from __future__ import annotations

import argparse
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from maapro import audit, jsonio, maares, synergy, validate  # noqa: E402

PACK_VERSION = "0.3.0"
COMPAT = {"maa_core": ">=6.23.3,<6.24.0", "resource_last_updated_min": "2026-12-02 07:13:25.000"}
THEME_DIR = {"Phantom": "phantom", "Mizuki": "mizuki", "Sami": "sami", "Sarkaz": "sarkaz",
             "JieGarden": "jiegarden", "BlackFlow": "blackflow"}
V01 = ROOT / "strategies" / "phantom"
BOSS_STAGES = {"别无所求", "诸事不顺"}  # 傀影 BOSS 關且官方 v6.23.3 無作業
_IDX = re.compile(r"\.deploy_plan\[(\d+)\]")


def fix_patches(maa: maares.MaaTree, theme: str) -> tuple[list[dict], list[dict]]:
    """audit 證明永不成功、且該關其餘條目吻合地圖（fix_eligible）的條目 → 刪除補丁。
    回傳 (補丁, 不合格關卡報告)。不合格（疑似地圖版本不符）只報告，不修。"""
    r = audit.audit(maa, theme)
    rec = maa.load_official(maares.rel_recruitment(theme))[0]
    groups = {g["name"] for g in rec["priority"]}
    positions = validate.group_positions(rec, maa.chars_by_name())
    out, suspect = [], []
    for stage, fit in sorted(r["stage_fit"].items()):
        if fit["error_entries"] == 0:
            continue
        if not audit.fix_eligible(fit):
            suspect.append({"stage": stage, **fit})
            continue
        doc, _, sha = maa.load_official(fit["rel"])
        issues = validate.autopilot(doc, fit["rel"], groups=groups, maps=maa.stage_maps(theme, stage),
                                    positions=positions)
        bad = sorted({int(_IDX.search(i.where).group(1)) for i in issues
                      if i.level == "error" and _IDX.search(i.where)})
        ops, why = [], []
        for idx in bad:
            e = doc["deploy_plan"][idx]
            ops.append({"op": "remove_entry", "match": {"location": e["location"], "groups": e["groups"]},
                        "all": True, "optional": True})
            why += [f"{i.code} @ deploy_plan[{idx}] {e['location']}: {i.message}" for i in issues
                    if i.level == "error" and i.where.endswith(f".deploy_plan[{idx}]")]
        out.append({
            "id": f"F{len(out) + 1:03d}", "version": 1, "target": "autopilot", "stage": stage,
            "status": "promoted", "kind": "defect_fix", "risk": "low", "evidence_level": "static_verified",
            "rationale": ("條目落在不可部署地塊或與所有組的位置類型不符，MAA 拖放後仍登記該格已佔用"
                          "（BattleHelper.cpp:516），只造成一次無效拖放與錯誤戰場狀態。刪除不影響其他條目。"
                          f"該關其餘條目地圖吻合率 {fit['map_fit']}。"),
            "evidence": why, "requires": {"base_sha256": sha}, "ops": ops,
        })
    return out, suspect


def phantom_candidates(maa: maares.MaaTree) -> list[dict]:
    """傀影理論候選：v0.1 C001/D001–D007 + v0.3 B001（BOSS）。"""
    out = []
    for f in sorted((V01 / "patches").glob("[CD]*.json")):
        p = jsonio.load(f)
        p["version"] = p.get("version", 1)
        p["evidence_level"] = "map_heuristic" if p["id"].startswith("D") else "research_hypothesis"
        if p.get("stage") in BOSS_STAGES:
            p["tags"] = ["boss", "high_risk"]
            p["rationale"] += (" BOSS 關：草稿只保證阻擋點覆蓋全部地面路徑，BOSS 機制（傷心的大锁/剧团喉舌）"
                               "需人工標註輔助位與擊殺數窗口後再測。")
        out.append(p)
    rel = maa.autopilot_files("Phantom")["覆水难收"]
    _, _, sha = maa.load_official(rel)
    out.append({
        "id": "B001", "version": 1, "target": "autopilot", "stage": "覆水难收", "status": "candidate",
        "kind": "boss_route_cover", "risk": "medium", "evidence_level": "map_heuristic", "tags": ["boss", "high_risk"],
        "rationale": ("覆水难收（N7 傀影 BOSS 關 ISW-DF）右下出怪點 (11,6) 沿第 6 列直走到終點 (0,6)/(0,5)；"
                      "原生作業阻擋點集中在中段 (3,4)(4,3)(4,4) 與上方 (3,1)(4,1)，第 6 列沒有任何條目，"
                      "下路漏怪只能靠高台輸出。於 (3,6)（tile_road，buildableType=1）補一個面向右側的地面阻擋，"
                      "排在醫療條目之後、輸出條目之前。純地圖推導，須 A/B。"),
        "evidence": ["Arknights-Tile-Pos level_rogue1_b-6：tiles[6][11]=tile_start，第 6 列 x=3,4,7,8 為 road1",
                     f"{rel} deploy_plan 無 y=6 條目"],
        "requires": {"base_sha256": sha},
        "ops": [{"op": "insert_entry",
                 "before": {"location": [5, 4], "groups": ["速狙", "狙击"]},
                 "entry": {"groups": ["地面阻挡", "地面单切", "炮灰", "其他地面"], "location": [3, 6],
                           "direction": "right"}}],
    })
    return out


def gen(maa: maares.MaaTree, theme: str, out_dir: Path) -> dict:
    d = out_dir / THEME_DIR[theme]
    if d.exists():
        shutil.rmtree(d)
    (d / "patches").mkdir(parents=True)
    fixes, suspect = fix_patches(maa, theme)
    cands: list[dict] = []
    if theme == "Phantom":
        cands += phantom_candidates(maa)
        shutil.copytree(V01 / "stages", d / "stages")
    shop = maa.load_official(maares.rel_shopping(theme))[0]
    ana = synergy.analyse(shop, maa.load_official(maares.rel_recruitment(theme))[0], maa.battle_chars())
    sp = synergy.shop_patch(theme, ana)
    if sp:
        cands.append(sp)
    for p in fixes + cands:
        jsonio.dump(p, d / "patches" / f"{p['id']}.json")
    fid = [p["id"] for p in fixes]
    profiles = {
        "baseline": {"description": "純原版（A/B 對照組）", "deployable": True, "patches": []},
        "fixes": {"description": "只含 static_verified 修補，可部署", "deployable": True, "patches": fid},
    }
    groups = {
        "candidate_boss": ("fixes + BOSS/高風險關候選", [p for p in cands if "boss" in p.get("tags", [])]),
        "candidate_synergy": ("fixes + 收藏品協同（商店 chars 擴充）", [p for p in cands if p["target"] == "shopping"]),
        "candidate_all": ("fixes + 全部理論候選", cands),
    }
    for name, (desc, plist) in groups.items():
        if plist:
            profiles[name] = {"description": desc + "，僅供 A/B，不可直接部署", "deployable": False,
                              "patches": fid + [p["id"] for p in plist]}
    jsonio.dump({
        "name": f"maapro-{THEME_DIR[theme]}", "version": PACK_VERSION, "schema": 2, "theme": theme,
        "description": f"MAA Pro {theme} 策略包 v0.3（tools/gen_packs.py 產生）。",
        "compat": COMPAT, "profiles": profiles,
        "report": {"fix_suspect_stages": suspect,
                   "synergy_profession_only": [a["name"] for a in ana if a["field"] == "profession" and a["add"]],
                   "synergy_inconsistent": [a["name"] for a in ana if not a["consistent"]]},
    }, d / "pack.json")
    return {"theme": theme, "fixes": fid, "candidates": [p["id"] for p in cands],
            "suspect": [s["stage"] for s in suspect]}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--maa", required=True, type=Path)
    ap.add_argument("--out", type=Path, default=ROOT / "packs")
    a = ap.parse_args()
    maa = maares.MaaTree(a.maa)
    for t in maares.THEMES:
        print(gen(maa, t, a.out))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
