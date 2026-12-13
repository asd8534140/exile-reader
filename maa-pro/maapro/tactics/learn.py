"""盤後學習：從實戰紀錄（records runs.jsonl）找出常敗關卡，以「有上下界的規則調整」改善本機決策。

全部離線、確定性、零 Token：
- stage_stats：每關戰鬥場數、敗場、敗率 Wilson 95% 區間。
- propose：敗率下界超過門檻的關卡，依固定階梯調整 rules.stage_overrides（每次一步、有上限），並記入 history。
- bundle：匯出 Markdown/JSON 給「可選的」本機或人工 AI 盤後分析；本模組不呼叫任何 API。
- apply_review：驗證 AI（或人）提出的規則補丁，只接受白名單欄位與範圍內的值，其餘一律拒絕。
"""
from __future__ import annotations

import copy
import datetime as _dt
import json
from typing import Any

from maapro import records
from maapro.tactics.engine import DEFAULT_RULES

# 可調欄位與範圍（AI 補丁與自動調整共用）
BOUNDS: dict[str, dict[str, tuple[float, float]]] = {
    "slots": {"blocker_extra": (0, 3), "ranged": (1, 5), "healer": (0, 3), "healer_per_blockers": (1, 6),
              "pioneer": (0, 2), "support": (0, 2), "special": (0, 2)},
    "weights": {k: (-10.0, 10.0) for k in DEFAULT_RULES["weights"]},
    "scalar": {"block_end_peak": (0.0, 6.0)},
}
SKILL_BOUNDS = {"skill": (1, 3), "skill_usage": (0, 3), "skill_times": (1, 9)}
# 調整階梯：常敗關卡先加阻擋，再加治療，再加遠程；全到上限就標記 prefer_native（回到人工作業／原生泛用）
LADDER = [("slots", "blocker_extra", 1), ("slots", "healer", 1), ("slots", "ranged", 1)]


def stage_stats(runs: list[records.Run]) -> dict[str, dict[str, Any]]:
    out: dict[str, dict[str, Any]] = {}
    for r in runs:
        for b in r.battles:
            if b.result == "unknown":
                continue
            s = out.setdefault(b.stage, {"battles": 0, "losses": 0, "profiles": {}})
            s["battles"] += 1
            s["losses"] += b.result == "lose"
            s["profiles"][r.profile] = s["profiles"].get(r.profile, 0) + 1
    for s in out.values():
        lo, hi = records.wilson(s["losses"], s["battles"])
        s["loss_rate"] = round(s["losses"] / s["battles"], 3)
        s["loss_ci95"] = [round(lo, 3), round(hi, 3)]
    return dict(sorted(out.items(), key=lambda kv: -kv[1]["loss_ci95"][0]))


def _effective(rules: dict, stage: str, sec: str, key: str) -> float:
    ov = rules.get("stage_overrides", {}).get(stage, {}).get(sec, {})
    if key in ov:
        return ov[key]
    if key in rules.get(sec, {}):
        return rules[sec][key]
    return DEFAULT_RULES[sec][key]


def propose(runs: list[records.Run], rules: dict | None = None, *, min_battles: int = 5,
            loss_lower: float = 0.25, now: str | None = None) -> tuple[dict, list[dict]]:
    """敗率 Wilson 下界 ≥ loss_lower 且至少 min_battles 場的關卡，沿 LADDER 走一步。回傳 (新規則, 變更)。"""
    new = copy.deepcopy(rules or {})
    new.setdefault("stage_overrides", {})
    hist = new.setdefault("history", [])
    now = now or _dt.datetime.now(_dt.timezone.utc).isoformat(timespec="seconds")
    changes = []
    for stage, s in stage_stats(runs).items():
        if s["battles"] < min_battles or s["loss_ci95"][0] < loss_lower:
            continue
        ov = new["stage_overrides"].setdefault(stage, {})
        done = None
        for sec, key, step in LADDER:
            cur = _effective(new, stage, sec, key)
            hi = BOUNDS[sec][key][1]
            if cur + step <= hi:
                ov.setdefault(sec, {})[key] = cur + step
                done = {"stage": stage, "set": f"{sec}.{key}", "from": cur, "to": cur + step}
                break
        if done is None and not ov.get("prefer_native"):
            ov["prefer_native"] = True
            done = {"stage": stage, "set": "prefer_native", "from": False, "to": True}
        if done:
            done.update({"evidence": {k: s[k] for k in ("battles", "losses", "loss_ci95")}, "at": now,
                         "source": "learn.propose"})
            changes.append(done)
            hist.append(done)
    return new, changes


def validate_patch(patch: dict) -> list[str]:
    """AI 補丁格式：{"stage_overrides": {關卡: {"slots": {...}, "weights": {...}, "block_end_peak": x,
    "prefer_native": bool}}, "skill_overrides": {幹員: {"skill": n, "skill_usage": n, "skill_times": n}},
    "rationale": "..."}。回傳錯誤清單（空 = 通過）。"""
    errs: list[str] = []
    if not isinstance(patch, dict):
        return ["補丁必須是 JSON 物件"]
    for k in patch:
        if k not in ("stage_overrides", "skill_overrides", "rationale"):
            errs.append(f"不允許的頂層欄位：{k}")

    def num(path: str, v: Any, lo: float, hi: float, integer: bool) -> None:
        if isinstance(v, bool) or not isinstance(v, (int, float)) or (integer and int(v) != v):
            errs.append(f"{path} 必須是{'整數' if integer else '數字'}")
        elif not lo <= v <= hi:
            errs.append(f"{path}={v} 超出範圍 [{lo}, {hi}]")

    for stage, ov in (patch.get("stage_overrides") or {}).items():
        if not isinstance(ov, dict):
            errs.append(f"stage_overrides.{stage} 必須是物件")
            continue
        for k, v in ov.items():
            p = f"stage_overrides.{stage}.{k}"
            if k in ("slots", "weights") and isinstance(v, dict):
                for kk, vv in v.items():
                    if kk not in BOUNDS[k]:
                        errs.append(f"{p}.{kk} 不是可調欄位")
                    else:
                        num(f"{p}.{kk}", vv, *BOUNDS[k][kk], integer=(k == "slots"))
            elif k in BOUNDS["scalar"]:
                num(p, v, *BOUNDS["scalar"][k], integer=False)
            elif k == "prefer_native":
                if not isinstance(v, bool):
                    errs.append(f"{p} 必須是布林")
            else:
                errs.append(f"{p} 不是可調欄位")
    for oper, ov in (patch.get("skill_overrides") or {}).items():
        if not isinstance(ov, dict) or not ov:
            errs.append(f"skill_overrides.{oper} 必須是非空物件")
            continue
        for k, v in ov.items():
            if k not in SKILL_BOUNDS:
                errs.append(f"skill_overrides.{oper}.{k} 不是可調欄位")
            else:
                num(f"skill_overrides.{oper}.{k}", v, *SKILL_BOUNDS[k], integer=True)
    return errs


def apply_review(rules: dict, patch: dict, *, source: str = "review", now: str | None = None) -> dict:
    errs = validate_patch(patch)
    if errs:
        raise ValueError("規則補丁未通過驗證：" + "；".join(errs))
    new = copy.deepcopy(rules or {})
    so = new.setdefault("stage_overrides", {})
    for stage, ov in (patch.get("stage_overrides") or {}).items():
        cur = so.setdefault(stage, {})
        for k, v in ov.items():
            if isinstance(v, dict):
                cur.setdefault(k, {}).update(v)
            else:
                cur[k] = v
    for oper, ov in (patch.get("skill_overrides") or {}).items():
        new.setdefault("skill_overrides", {}).setdefault(oper, {}).update(ov)
    new.setdefault("history", []).append({
        "source": source, "at": now or _dt.datetime.now(_dt.timezone.utc).isoformat(timespec="seconds"),
        "patch": {k: v for k, v in patch.items() if k != "rationale"}, "rationale": patch.get("rationale", "")})
    return new


def bundle(runs: list[records.Run], rules: dict | None = None, *, plans: dict[str, dict] | None = None,
           top: int = 10) -> dict[str, str]:
    """產生盤後分析包（不呼叫任何 API）。回傳 {"bundle.json": ..., "bundle.md": ...}。"""
    stats = stage_stats(runs)
    worst = dict(list(stats.items())[:top])
    data = {"summary": records.summarize(runs), "worst_stages": worst,
            "rules": rules or {}, "plans": {k: v for k, v in (plans or {}).items() if k in worst},
            "patch_schema": validate_patch.__doc__, "bounds": BOUNDS, "skill_bounds": SKILL_BOUNDS}
    md = ["# MAA Pro 盤後分析包", "",
          "請只回傳一個 JSON 規則補丁（格式見文末），不得要求改 MAA 原始碼、不得指定座標重放。",
          "補丁會經 `maapro tactics review` 驗證範圍後才寫入規則，且產物一律為候選、須 A/B。", "",
          "| 關卡 | 場數 | 敗場 | 敗率 95% 區間 |", "|---|---|---|---|"]
    for st, s in worst.items():
        md.append(f"| {st} | {s['battles']} | {s['losses']} | {s['loss_ci95'][0]}–{s['loss_ci95'][1]} |")
    md += ["", "## 補丁格式", "", "```", (validate_patch.__doc__ or "").strip(), "```", "",
           "## 範圍", "", "```json", json.dumps({"bounds": BOUNDS, "skill_bounds": SKILL_BOUNDS},
                                               ensure_ascii=False), "```", ""]
    return {"bundle.json": json.dumps(data, ensure_ascii=False, indent=2), "bundle.md": "\n".join(md)}
