"""結構化戰報：只用狀態序列與追蹤器事件產生（模擬與真實辨識共用），不呼叫任何 AI。

欄位：
  leaks        漏怪事件與原因：flying_no_coverage / no_blocker_on_path / blocker_overflow / intercept_cost_short /
               intercept_no_card / intercept_failed
  deploy_failures  部署失敗（原因：cost_short / tile_occupied / card_missing / cooling / drag_failed）
  cost_short   費用不足次數（部署等待、攔截買不起）
  skill_misjudge   技能誤判：開了但沒有效果（逾時未啟動），或啟動後射程內沒有敵人
  deaths       幹員陣亡與原因：no_medic_coverage / over_block / ranged_fire / rescue_failed
  low_conf     低信心幀數與比例
  handoff      控制權交接異常（斷路器、核心回報失敗、協定錯誤）
aggregate() 匯總多場；hints() 把重複出現的問題轉成 learn.validate_patch 相容的**候選**規則補丁（不自動套用）。
"""
from __future__ import annotations

import math
from collections import Counter
from typing import Any

from maapro.battle.state import BattleState


def build(states: list[BattleState], tracker, *, result: str = "unknown", stage: str = "", advisor=None) -> dict[str, Any]:
    ev = tracker.events
    rep: dict[str, Any] = {"stage": stage or (states[0].stage if states else ""), "result": result,
                           "frames": len(states), "duration": round(states[-1].t - states[0].t, 1) if states else 0.0}
    # 部署失敗、費用不足
    fails = [e for e in ev if e["event"] == "failed"]
    rep["deploy_failures"] = dict(Counter(e["cause"] for e in fails if e["kind"] == "deploy"))
    waits = Counter(e["reason"] for e in ev if e["event"] == "wait")
    rep["cost_short"] = {"deploy": waits.get("deploy_cost_short", 0), "reserved": waits.get("deploy_reserved", 0),
                         "intercept": waits.get("intercept_cost_short", 0)}
    # 技能誤判
    mis = [e for e in fails if e["kind"] == "skill"]
    rep["skill_misjudge"] = {"no_effect": len(mis), "issued": sum(1 for e in ev if e["event"] == "issued" and e["kind"] == "skill")}
    # 低信心
    lc = sum(1 for e in ev if e["event"] == "low_conf")
    rep["low_conf"] = {"frames": lc, "ratio": round(lc / max(len(states), 1), 3)}
    # 交接
    rep["handoff"] = {"native": bool(tracker.open),
                      "causes": [e["cause"] for e in ev if e["event"] == "handoff_native"],
                      "core_errors": sum(1 for e in ev if e["event"] == "core_result" and not e.get("ok"))}
    rep["leaks"] = _leaks(states, ev, advisor)
    rep["deaths"] = _deaths(states, ev, advisor)
    rep["actions"] = dict(Counter(f'{e["kind"]}:{e["reason"]}' for e in ev if e["event"] == "issued"))
    rep["confirmed"] = sum(1 for e in ev if e["event"] == "confirmed")
    return rep


def _leaks(states, ev, adv) -> list[dict]:
    out = []
    for a, b in zip(states, states[1:]):
        if a.life is None or b.life is None or b.life >= a.life:
            continue
        lost = a.life - b.life
        gone = [e for e in a.enemies if e.id not in {x.id for x in b.enemies}]
        gone.sort(key=lambda e: e.dist_to_gate if e.dist_to_gate is not None else _dist(adv, e))
        picks = gone[:lost] + [None] * max(0, lost - len(gone))
        for e in picks:
            out.append({"t": b.t, "cause": _leak_cause(a, e, ev, adv), "enemy": e.id if e else None})
    return out


def _dist(adv, e) -> float:
    if adv is None:
        return 99.0
    p = adv.path_of(e)
    return p[1] if p else 99.0


def _leak_cause(s: BattleState, e, ev, adv) -> str:
    if e is None:
        return "unknown"
    if e.flying:
        return "flying_no_coverage"
    recent = [x for x in ev if s.t - 8 <= x["t"] <= s.t + 1]
    if any(x["event"] == "wait" and x.get("reason") == "intercept_cost_short" for x in recent):
        return "intercept_cost_short"
    if any(x["event"] == "wait" and x.get("reason") == "intercept_no_card" for x in recent):
        return "intercept_no_card"
    if any(x["event"] == "failed" and x.get("reason") == "intercept" for x in recent):
        return "intercept_failed"
    if adv is not None:
        p = adv.path_of(e)
        if p and any(tuple(u.tile) in {tuple(c) for c in p[0]} and adv.blocks(u.name) for u in s.units):
            return "blocker_overflow"
    return "no_blocker_on_path"


def _deaths(states, ev, adv) -> list[dict]:
    out = []
    retreated = {(e["oper"]) for e in ev if e["event"] == "confirmed" and e["kind"] == "retreat"}
    rescue_fail = {e["oper"] for e in ev if e["event"] == "failed" and e["kind"] == "retreat"}
    for a, b in zip(states, states[1:]):
        names = {u.name for u in b.units}
        for u in a.units:
            if u.name in names:
                continue
            if any(x["event"] == "confirmed" and x["kind"] == "retreat" and x["oper"] == u.name and abs(x["t"] - b.t) < 3
                   for x in ev):
                continue
            if u.name in retreated and (u.hp_ratio or 1) > 0.5:
                continue
            out.append({"t": b.t, "oper": u.name, "cause": _death_cause(a, u, adv, u.name in rescue_fail),
                        "hp_last": u.hp_ratio})
    return out


def _death_cause(s, u, adv, rescue_failed: bool) -> str:
    if rescue_failed:
        return "rescue_failed"
    if adv is not None:
        st = adv.stats(u.name)
        medics = [m for m in s.units if m.name != u.name and (ms := adv.stats(m.name)) and ms.profession == "MEDIC"]
        if (u.blocking or 0) == 0:
            return "ranged_fire"
        if st and (u.blocking or 0) >= st.block:
            if not any(tuple(u.tile) in adv.cells(m) for m in medics):
                return "over_block_no_medic"
            return "over_block"
        if not any(tuple(u.tile) in adv.cells(m) for m in medics):
            return "no_medic_coverage"
    return "unknown"


def aggregate(reports: list[dict]) -> dict[str, Any]:
    per: dict[str, dict] = {}
    for r in reports:
        a = per.setdefault(r.get("stage", ""), {"battles": 0, "leaks": Counter(), "deaths": Counter(),
                                                 "deploy_failures": Counter(), "cost_short": 0, "low_conf_frames": 0,
                                                 "frames": 0, "handoffs": 0, "skill_no_effect": 0})
        a["battles"] += 1
        a["leaks"].update(x["cause"] for x in r.get("leaks", []))
        a["deaths"].update(x["cause"] for x in r.get("deaths", []))
        a["deploy_failures"].update(r.get("deploy_failures", {}))
        a["cost_short"] += sum(r.get("cost_short", {}).values())
        a["low_conf_frames"] += r.get("low_conf", {}).get("frames", 0)
        a["frames"] += r.get("frames", 0)
        a["handoffs"] += int(r.get("handoff", {}).get("native", False))
        a["skill_no_effect"] += r.get("skill_misjudge", {}).get("no_effect", 0)
    return {k: {**v, **{f: dict(v[f]) for f in ("leaks", "deaths", "deploy_failures")}} for k, v in per.items()}


def hints(agg: dict[str, Any], *, min_battles: int = 3) -> dict[str, Any]:
    """重複問題 → learn 相容的候選補丁（stage_overrides）。只建議、不套用；須經 learn.validate_patch 與實戰驗證。"""
    patch: dict[str, Any] = {"stage_overrides": {}}
    notes = []
    for stage, a in agg.items():
        n = a["battles"]
        if n < min_battles:
            continue
        ov: dict[str, Any] = {}
        no_block = a["leaks"].get("no_blocker_on_path", 0) + a["leaks"].get("intercept_no_card", 0)
        if no_block / n >= 1.0:
            ov.setdefault("slots", {})["blocker_extra"] = 1
        med = a["deaths"].get("no_medic_coverage", 0) + a["deaths"].get("over_block_no_medic", 0)
        if med / n >= 1.0:
            ov.setdefault("slots", {})["healer"] = 2
        if a["leaks"].get("flying_no_coverage", 0) / n >= 1.0:
            ov.setdefault("slots", {})["ranged"] = 4
        if a["handoffs"] / n >= 0.5 or (a["frames"] and a["low_conf_frames"] / a["frames"] >= 0.3):
            ov["prefer_native"] = True
        if ov:
            patch["stage_overrides"][stage] = ov
            notes.append({"stage": stage, "battles": n, "set": ov})
    return {"patch": patch, "notes": notes, "status": "candidate"}
