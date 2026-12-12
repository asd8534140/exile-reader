"""研究包問題清單分級（Research-v3 audit/issues.json 格式）。每筆都對目前 MAA 資源重新驗證，不沿用研究結論。

分級（依 MaaCore v6.23.3 原始碼判定執行期影響）：
- real_defect      執行期有代價：拖放到放不下的格子後 BattleHelper.cpp:516 仍登記該格已佔用，浪費一次拖放並汙染戰場狀態。
- intent_defect    執行期無代價，但作者設定的戰術永遠不會發生（整條的組都不存在、作業檔名對不上地圖）。
- harmless         無任何效果：RoguelikeBattleTaskPlugin.cpp:409-410 在拖放前就跳過黑名單格；部分組不存在時其餘組照常部署。
- not_reproduced   目前資源已不成立（上游已修或版本不同）。
覆蓋項目（stage_not_in_snapshot）另分：native_present / native_dead_name / generic_fallback / not_a_stage。
"""
from __future__ import annotations

import difflib
import re
from pathlib import Path
from typing import Any

from maapro import jsonio, maares, validate

SRC_BLACKLIST = "RoguelikeBattleTaskPlugin.cpp:409-410（部署前檢查 m_blacklist_location，命中即跳過，不拖放、不等費）"
SRC_GROUP = "RoguelikeBattleTaskPlugin.cpp:370-400（m_deploy_plan 以組名為鍵，招募檔沒有的組不會有幹員命中）"
SRC_DRAG = "BattleHelper.cpp:516（拖放後無條件登記格子已佔用）"
SRC_NAME = "RoguelikeBattleTaskPlugin.cpp:145-155（關卡名須能在 Arknights-Tile-Pos 找到）＋ RoguelikeCopilotConfig.cpp:222（以 stage_name 為鍵）"
_PTR = re.compile(r"^/(deploy_plan|retreat_plan)/(\d+)/")


def _pack_refs(packs: Path | None) -> dict[str, list[str]]:
    """研究問題 id → 處理它的策略包補丁（補丁的 research_issues 欄位）。"""
    out: dict[str, list[str]] = {}
    if packs is None:
        return out
    for f in sorted(Path(packs).glob("*/patches/*.json")):
        p = jsonio.load(f)
        for iid in p.get("research_issues", []):
            out.setdefault(iid, []).append(f"{f.parent.parent.name}/{p['id']}({p.get('evidence_level')})")
    return out


class _Ctx:
    def __init__(self, maa: maares.MaaTree):
        self.maa = maa
        self.chars = maa.chars_by_name()
        self._theme: dict[str, tuple] = {}

    def theme(self, t: str):
        if t not in self._theme:
            rec = self.maa.load_official(maares.rel_recruitment(t))[0]
            self._theme[t] = ({g["name"] for g in rec["priority"]}, validate.group_positions(rec, self.chars),
                              self.maa.autopilot_files(t))
        return self._theme[t]


def _entry(ctx: _Ctx, it: dict) -> tuple[dict | None, dict | None, str]:
    groups, _, files = ctx.theme(it["theme"])
    rel = files.get(it["stage"])
    if rel is None:
        return None, None, ""
    doc = ctx.maa.load_official(rel)[0]
    m = _PTR.match(it.get("pointer", ""))
    if not m:
        return doc, None, rel
    plan = doc.get(m.group(1)) or []
    i = int(m.group(2))
    return doc, (plan[i] if i < len(plan) else None), rel


def _classify(ctx: _Ctx, it: dict) -> dict[str, Any]:
    code = it["code"]
    if code == "stage_not_in_snapshot":
        return _coverage(ctx, it)
    doc, e, rel = _entry(ctx, it)
    if e is None:
        return {"class": "not_reproduced", "why": "目前資源找不到該作業或條目"}
    groups, positions, _ = ctx.theme(it["theme"])
    if code == "blacklisted_deploy":
        if e.get("location") in (doc.get("blacklist_location") or []):
            return {"class": "harmless", "why": f"條目座標在 blacklist_location，執行期直接跳過。{SRC_BLACKLIST}",
                    "note": "作者設定互相矛盾（想部署卻封格）；刪除條目不改變任何行為，故不出補丁。"}
        return {"class": "not_reproduced", "why": "座標已不在黑名單"}
    if code == "undefined_group":
        missing = [g for g in e.get("groups", []) if g not in groups]
        if not missing:
            return {"class": "not_reproduced", "why": "組皆已存在"}
        if len(missing) == len(e.get("groups", [])):
            return {"class": "intent_defect", "why": f"整條的組都不存在：{missing}，此部署永不發生。{SRC_GROUP}"}
        return {"class": "harmless", "why": f"部分組不存在：{missing}；其餘組照常部署。{SRC_GROUP}"}
    if code == "bad_kill_window":
        cond = e.get("condition") or [0, 0]
        if not (len(cond) == 2 and cond[0] > cond[1]):
            return {"class": "not_reproduced", "why": f"擊殺數窗口已正常：{cond}"}
        used = {tuple(p["location"]) for p in doc.get("deploy_plan", [])}
        if tuple(e.get("location", [])) not in used:
            return {"class": "harmless", "why": f"窗口 {cond} 永不成立，但該格本來就沒有任何部署條目，撤退對象不存在。"}
        return {"class": "intent_defect", "why": f"窗口 {cond} 下限大於上限，此撤退永不觸發。"}
    if code == "static_nonbuildable":
        maps = ctx.maa.stage_maps(it["theme"], it["stage"])
        iss = validate.autopilot({"stage_name": it["stage"], "deploy_plan": [e]}, rel, groups=groups,
                                 maps=maps, positions=positions)
        errs = [i for i in iss if i.level == "error"]
        if errs:
            return {"class": "real_defect", "why": f"{errs[0].message}（全部地圖變體皆不成立）。{SRC_DRAG}"}
        return {"class": "not_reproduced", "why": "至少一個地圖變體可部署"}
    return {"class": "unknown", "why": f"未知類型 {code}"}


def _coverage(ctx: _Ctx, it: dict) -> dict[str, Any]:
    t, name = it["theme"], it["stage"]
    _, _, files = ctx.theme(t)
    levels = set(ctx.maa.theme_stage_names(t))
    base = re.split(r"[（(]", name)[0].strip()
    native = {s.removesuffix("_collapse"): r for s, r in files.items()}
    cand = [n for n in (name, base, f"“{base}”") if n]
    for n in cand:
        if n in native:
            return {"class": "native_present", "why": f"v6.23.3 已有作業 {native[n]}（研究包快照未收錄或名稱需正規化）"}
    level = next((n for n in cand if n in levels), None)
    if level is None:
        close = difflib.get_close_matches(base, levels, 1, 0.75)
        level = close[0] if close else None
    if level is None:
        return {"class": "not_a_stage", "why": "本主題地圖資料沒有此關卡名（解析殘片、BOSS 階段名或非戰鬥節點）"}
    dead = [s for s in native if s not in levels and difflib.SequenceMatcher(None, s, level).ratio() >= 0.75]
    if dead:
        return {"class": "native_dead_name", "level": level,
                "why": f"官方作業 {native[dead[0]]} 的 stage_name「{dead[0]}」與地圖名「{level}」不符，永遠載不到。{SRC_NAME}"}
    if level in native:
        return {"class": "native_present", "why": f"v6.23.3 已有作業 {native[level]}"}
    return {"class": "generic_fallback", "level": level, "why": "有地圖、無專屬作業：MAA 以通用部署邏輯作戰（不可用缺失清單自動複製別關模板）"}


def triage(maa: maares.MaaTree, issues: list[dict], packs: Path | None = None) -> dict[str, Any]:
    ctx = _Ctx(maa)
    refs = _pack_refs(packs)
    rows = []
    for it in issues:
        r = _classify(ctx, it)
        rows.append({"id": it["id"], "theme": it["theme"], "stage": it["stage"], "pointer": it.get("pointer", ""),
                     "code": it["code"], "research_status": it.get("status"), **r, "handled_by": refs.get(it["id"], [])})
    summary: dict[str, dict[str, int]] = {}
    for r in rows:
        summary.setdefault(r["research_status"] or "?", {}).setdefault(r["class"], 0)
        summary[r["research_status"] or "?"][r["class"]] += 1
    return {"maa_resource_last_updated": maa.resource_last_updated(), "summary": summary, "rows": rows}
