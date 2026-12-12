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

from maapro import audit, jsonio, maares, openings, synergy, triage, validate  # noqa: E402

PACK_VERSION = "0.3.1"
COMPAT = {"maa_core": ">=6.23.3,<6.24.0", "resource_last_updated_min": "2026-12-02 07:13:25.000"}
THEME_DIR = {"Phantom": "phantom", "Mizuki": "mizuki", "Sami": "sami", "Sarkaz": "sarkaz",
             "JieGarden": "jiegarden", "BlackFlow": "blackflow"}
V01 = ROOT / "strategies" / "phantom"
RESEARCH = ROOT / "tools" / "data" / "research-v3.json"
BOSS_STAGES = {"别无所求", "诸事不顺"}  # 傀影 BOSS 關且官方 v6.23.3 無作業
_IDX = re.compile(r"\.deploy_plan\[(\d+)\]")


def _ids(rows: list[dict], theme: str, stage: str, locs: list | None = None, codes: tuple = ()) -> list[str]:
    """策略包補丁 ↔ 研究問題 id（triage 重新驗證過的列）。"""
    out = []
    for r in rows:
        if r["theme"] != theme or r["stage"] != stage or (codes and r["code"] not in codes):
            continue
        if locs is not None:
            m = triage._PTR.match(r["pointer"])
            if not m:
                continue
            obs = r.get("observed_location")
            if obs is not None and obs not in locs:
                continue
        out.append(r["id"])
    return out


def fix_patches(maa: maares.MaaTree, theme: str, rows: list[dict] | None = None) -> tuple[list[dict], list[dict]]:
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
        ops, why, locs = [], [], []
        for idx in bad:
            e = doc["deploy_plan"][idx]
            locs.append(e["location"])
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
            "research_issues": _ids(rows or [], theme, stage, locs, ("static_nonbuildable",)),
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


def _stage_sha(maa: maares.MaaTree, theme: str, stage: str) -> str:
    return maa.load_official(maa.autopilot_files(theme)[stage])[2]


def terrain_candidates(maa: maares.MaaTree, theme: str, rows: list[dict]) -> list[dict]:
    """卫士不语功 / 奉献（同一張 ro4 b-2 地圖的兩個變體）：三個高台/醫療條目都落在地板或地面格，
    正下方一列就是空著的高台格 → 推測作者用舊版地圖或寫錯一列。整關吻合率 <0.8，不做靜態刪除，改出搬移候選。"""
    if theme != "Sarkaz":
        return []
    out = []
    plans = {"卫士不语功": [([3, 4], [3, 5]), ([2, 4], [2, 5]), ([9, 3], None)],  # [9,2] 已被本關另一條使用 → 刪除
             "奉献": [([3, 4], [3, 5]), ([2, 4], [2, 5]), ([9, 3], [9, 2])]}
    for i, (stage, moves) in enumerate(plans.items(), 1):
        ops = []
        for src, dst in moves:
            if dst is None:
                ops.append({"op": "remove_entry", "match": {"location": src}})
            else:
                ops.append({"op": "set_entry", "match": {"location": src}, "fields": {"location": dst}})
        out.append({
            "id": f"T{i:03d}", "version": 1, "target": "autopilot", "stage": stage, "status": "candidate",
            "kind": "terrain_relocation", "risk": "medium", "evidence_level": "map_heuristic", "category": "terrain",
            "rationale": ("[3,4][2,4] 為 tile_floor（不可部署）、[9,3] 為地面格卻只列高台/醫療組；正下方 [3,5][2,5] 與 [9,2] "
                          "是本關未使用的高台格。三處同一方向偏一列，推測地圖改版或筆誤。改到最近的同類空格；"
                          "整關其餘條目吻合率 0.67–0.7，未必只差這三處，須 A/B。"),
            "evidence": ["Arknights-Tile-Pos level_rogue4_b-2 / b-2-b 第 4、5 列地塊類型", "maapro audit stage_fit"],
            "requires": {"base_sha256": _stage_sha(maa, theme, stage)}, "ops": ops,
            "research_issues": _ids(rows, theme, stage, codes=("static_nonbuildable",)),
        })
    return out


GROUP_FIXES = {  # (主題, 關卡): [(不存在的組, 本主題存在的對應組, 依據)]
    ("Mizuki", "好梦在何方"): [("大范围奶", "群奶", "整條只有此組；水月有「群奶」（群愈師）")],
    ("Sami", "还之彼身"): [("苇草", "焰苇", "「焰苇」組成員為焰影苇草、缇缇")],
    ("Sami", "呼吸"): [("术士", "术师", "所有主題都沒有「术士」組，只有「术师」")],
    ("Sarkaz", "卡兹瀑布"): [("术士", "术师", "同上")],
    ("Sarkaz", "血脉之辩"): [("术士", "术师", "同上")],
    ("Sarkaz", "见闻峰会"): [("术士", "术师", "同上")],
}


def group_candidates(maa: maares.MaaTree, theme: str, rows: list[dict], start: int) -> list[dict]:
    rec = maa.load_official(maares.rel_recruitment(theme))[0]
    names = {g["name"] for g in rec["priority"]}
    out = []
    for (t, stage), fixes in GROUP_FIXES.items():
        if t != theme or stage not in maa.autopilot_files(theme):
            continue
        ops = [{"op": "replace_group", "from": a, "to": b, "optional": True} for a, b, _ in fixes if b in names]
        if not ops:
            continue
        whole = any(r["class"] == "intent_defect" for r in rows if r["theme"] == t and r["stage"] == stage)
        out.append({
            "id": f"G{start + len(out):03d}", "version": 1, "target": "autopilot", "stage": stage,
            "status": "candidate", "kind": "group_name_fix", "risk": "medium" if whole else "low",
            "evidence_level": "research_hypothesis", "category": "groups",
            "rationale": ("作業引用不存在的組（MaaCore 以組名查幹員，不存在的組不會命中）。"
                          + ("整條只有此組，部署永不發生；" if whole else "同條其餘組照常部署，現況無害；")
                          + "改成本主題實際存在、語意最接近的組：" + "；".join(f"{a}→{b}（{why}）" for a, b, why in fixes)
                          + "。會新增實際部署，須 A/B。"),
            "evidence": ["maapro triage（Research-v3 undefined_group 重新驗證）"],
            "requires": {"base_sha256": _stage_sha(maa, theme, stage)}, "ops": ops,
            "research_issues": _ids(rows, theme, stage, codes=("undefined_group",)),
        })
    return out


def alias_candidates(maa: maares.MaaTree, theme: str, rows: list[dict]) -> list[dict]:
    """官方作業 stage_name 寫錯字（與地圖名不同）→ 永遠載不到。以官方內容建立正確名稱的作業（clone_official）。"""
    out = []
    for r in rows:
        if r["theme"] != theme or r["class"] != "native_dead_name":
            continue
        dead = next(d for d in audit.audit(maa, theme)["dead_stage_files"] if r["why"].find(d["rel"]) >= 0)
        out.append({
            "id": f"A{len(out) + 1:03d}", "version": 1, "target": "autopilot", "stage": r["level"],
            "status": "candidate", "kind": "stage_name_alias", "risk": "medium", "evidence_level": "upstream_native",
            "category": "alias", "clone_official": dead["stage"],
            "rationale": (f"官方 {dead['rel']} 的 stage_name「{dead['stage']}」不是任何地圖名，MaaCore 只接受地圖資料中的關卡名"
                          f"（RoguelikeBattleTaskPlugin.cpp:145-155），此作業從未被使用；實際關卡「{r['level']}」目前走通用邏輯。"
                          "以官方作業內容建立正確名稱（全部條目在該地圖驗證通過）。上游作者撰寫但從未實際執行過，須 A/B。"
                          "官方日後補上正確名稱時自動讓位。"),
            "evidence": [r["why"]], "research_issues": [r["id"]], "ops": [],
        })
    return out


def upstream_candidate(theme: str, research: dict) -> list[dict]:
    ops = research.get("upstream_recruitment_delta", {}).get(theme) or []
    if not ops:
        return []
    return [{
        "id": "U001", "version": 1, "target": "recruitment", "status": "candidate", "kind": "upstream_backport",
        "risk": "low", "evidence_level": "upstream_native", "category": "upstream",
        "rationale": ("上游 MAA dev-v2（Research-v3 快照）相對 v6.23.3 的招募差異：新增幹員莫菲丝（battle_data 已有）"
                      "與術師組優先級微調。上游尚未發佈為正式版、本機未實測，故列候選；正式版納入後此補丁會因目標已存在而失敗，屆時移除。"),
        "evidence": ["tools/data/research-v3.json upstream_recruitment_delta"],
        "ops": [dict(o, optional=True) for o in ops],
    }]


def opening_entries(maa: maares.MaaTree, theme: str, research: dict) -> list[dict]:
    out = []
    for o in research.get("openings", {}).get(theme, []):
        out.append({**o, "deployable": False, "evidence_level": "research_hypothesis",
                    "validation_errors": openings.validate_params(o["params"], maa)})
    return out


def gen(maa: maares.MaaTree, theme: str, out_dir: Path, research: dict | None = None,
        rows: list[dict] | None = None) -> dict:
    d = out_dir / THEME_DIR[theme]
    if d.exists():
        shutil.rmtree(d)
    (d / "patches").mkdir(parents=True)
    research = research or {}
    rows = rows or []
    fixes, suspect = fix_patches(maa, theme, rows)
    cands: list[dict] = []
    if theme == "Phantom":
        cands += phantom_candidates(maa)
        for p in cands:
            if p["id"].startswith(("D", "B")):
                p["research_issues"] = _ids(rows, "Phantom", p["stage"], codes=("stage_not_in_snapshot",))
            if p["id"] == "C001":
                p["research_issues"] = _ids(rows, "Phantom", "观察", codes=("undefined_group",))
                p["category"] = "groups"
        shutil.copytree(V01 / "stages", d / "stages")
    cands += terrain_candidates(maa, theme, rows)
    cands += group_candidates(maa, theme, rows, 1)
    cands += alias_candidates(maa, theme, rows)
    cands += upstream_candidate(theme, research)
    shop = maa.load_official(maares.rel_shopping(theme))[0]
    ana = synergy.analyse(shop, maa.load_official(maares.rel_recruitment(theme))[0], maa.battle_chars())
    sp = synergy.shop_patch(theme, ana)
    if sp:
        sp["category"] = "synergy"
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
        "candidate_terrain": ("fixes + 地形搬移（疑似地圖改版的關卡）", [p for p in cands if p.get("category") == "terrain"]),
        "candidate_groups": ("fixes + 組名修正", [p for p in cands if p.get("category") == "groups"]),
        "candidate_alias": ("fixes + 官方作業檔名錯字的別名", [p for p in cands if p.get("category") == "alias"]),
        "candidate_upstream": ("fixes + 上游 dev-v2 招募回移", [p for p in cands if p.get("category") == "upstream"]),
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
    ops_ = opening_entries(maa, theme, research)
    if ops_:
        jsonio.dump({"theme": theme, "note": "MAA 原生 Roguelike 任務參數候選（非資源檔）。全部未經實戰，deployable=false；"
                                             "maapro select --opening 需 --allow-candidate 才輸出。", "openings": ops_},
                    d / "openings.json")
    return {"theme": theme, "fixes": fid, "candidates": [p["id"] for p in cands],
            "suspect": [s["stage"] for s in suspect]}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--maa", required=True, type=Path)
    ap.add_argument("--out", type=Path, default=ROOT / "packs")
    a = ap.parse_args()
    maa = maares.MaaTree(a.maa)
    research = jsonio.load(RESEARCH) if RESEARCH.is_file() else {}
    rows = triage.triage(maa, research.get("issues", []))["rows"] if research else []
    for r in rows:  # 研究問題的座標（供補丁對照）
        it = next(i for i in research["issues"] if i["id"] == r["id"])
        obs = it.get("observed")
        r["observed_location"] = obs if isinstance(obs, list) else (obs or {}).get("tile") if isinstance(obs, dict) else None
    for t in maares.THEMES:
        print(gen(maa, t, a.out, research, rows))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
