"""戰績：從 MaaCore 回調串流整理每局/每場戰鬥紀錄，並做 A/B 統計（零 token）。

輸入：每行一個 JSON `{"msg": <AsstMsg 整數>, "details": {...}}`
（MaaPilot `crew/maacore_runner.py` 的 stdout 正是此格式；其他橋接只要輸出同格式即可）。
事件依據（MAA v6.23.3）：
- AsstMsg：SubTaskStart=20001、SubTaskExtraInfo=20003（src/MaaCore/Common/AsstMsg.h）
- what=StageInfo（details.name 關卡名）→ 戰鬥開始（RoguelikeBattleTaskPlugin::calc_stage_info）
- what=RoguelikeCombatEnd → 戰鬥結束，不分勝負（同檔 _run 結尾）
- 子任務 `*Roguelike@MissionFailedFlag` / `*Roguelike@MissionCompletedFlag` → 本場勝負（resource/tasks/Roguelike/*.json）
- what=RoguelikeSettlement，details.game_pass → 本局是否通關（RoguelikeSettlementTaskPlugin）
- 子任務 `*Roguelike@ExitThenAbandon` → 放棄本局
勝負旗標的觸發時機未實測，解析結果須以實戰 log 校驗（records 內保留 raw 事件計數方便核對）。
"""
from __future__ import annotations

import json
import math
from dataclasses import asdict, dataclass, field
from typing import Iterable

SUB_START, SUB_EXTRA = 20001, 20003


@dataclass
class Battle:
    stage: str
    result: str = "unknown"  # win | lose | unknown


@dataclass
class Run:
    profile: str
    battles: list[Battle] = field(default_factory=list)
    result: str = "unknown"  # pass | fail | abandon | unknown
    stage_info_errors: int = 0


def parse_callbacks(lines: Iterable[str], profile: str) -> list[Run]:
    runs: list[Run] = []
    cur: Run | None = None
    last: Battle | None = None
    for line in lines:
        line = line.strip()
        if not line.startswith("{"):
            continue
        try:
            ev = json.loads(line)
        except ValueError:
            continue
        msg, d = ev.get("msg"), ev.get("details") or {}
        if msg == SUB_EXTRA:
            what = d.get("what")
            if what == "StageInfo":
                if cur is None:
                    cur = Run(profile)
                last = Battle(stage=(d.get("details") or {}).get("name", "?"))
                cur.battles.append(last)
            elif what == "StageInfoError":
                cur = cur or Run(profile)
                cur.stage_info_errors += 1
            elif what == "RoguelikeSettlement":
                cur = cur or Run(profile)
                cur.result = "pass" if (d.get("details") or {}).get("game_pass") else (
                    cur.result if cur.result == "abandon" else "fail")
                runs.append(cur)
                cur, last = None, None
        elif msg == SUB_START:
            task = (d.get("details") or {}).get("task", "")
            if task.endswith("Roguelike@MissionFailedFlag") and last and last.result == "unknown":
                last.result = "lose"
            elif task.endswith("Roguelike@MissionCompletedFlag") and last and last.result == "unknown":
                last.result = "win"
            elif task.endswith("Roguelike@ExitThenAbandon") and cur is not None:
                cur.result = "abandon"
    if cur is not None and cur.battles:
        runs.append(cur)
    return runs


def to_jsonl(runs: list[Run]) -> str:
    return "".join(json.dumps(asdict(r), ensure_ascii=False) + "\n" for r in runs)


def from_jsonl(lines: Iterable[str]) -> list[Run]:
    out = []
    for line in lines:
        if line.strip():
            d = json.loads(line)
            out.append(Run(d["profile"], [Battle(**b) for b in d.get("battles", [])], d.get("result", "unknown"),
                           d.get("stage_info_errors", 0)))
    return out


# ---- 統計 -------------------------------------------------------------------------------------

def wilson(k: int, n: int, z: float = 1.96) -> tuple[float, float]:
    if n == 0:
        return 0.0, 1.0
    p = k / n
    den = 1 + z * z / n
    c = (p + z * z / (2 * n)) / den
    h = z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / den
    return max(0.0, c - h), min(1.0, c + h)


def two_prop_p(k1: int, n1: int, k2: int, n2: int) -> float:
    """雙尾兩比例 z 檢定 p 值（樣本小時僅供參考）。"""
    if n1 == 0 or n2 == 0:
        return 1.0
    p = (k1 + k2) / (n1 + n2)
    se = math.sqrt(p * (1 - p) * (1 / n1 + 1 / n2))
    if se == 0:
        return 1.0
    z = abs(k1 / n1 - k2 / n2) / se
    return math.erfc(z / math.sqrt(2))


def summarize(runs: list[Run]) -> dict:
    by: dict[str, dict] = {}
    for r in runs:
        s = by.setdefault(r.profile, {"runs": 0, "pass": 0, "battles": 0, "battle_wins": 0, "battle_known": 0,
                                      "stage_losses": {}})
        s["runs"] += 1
        s["pass"] += r.result == "pass"
        for b in r.battles:
            s["battles"] += 1
            if b.result != "unknown":
                s["battle_known"] += 1
                s["battle_wins"] += b.result == "win"
            if b.result == "lose":
                s["stage_losses"][b.stage] = s["stage_losses"].get(b.stage, 0) + 1
    for s in by.values():
        s["pass_rate_ci95"] = wilson(s["pass"], s["runs"])
        s["battle_win_rate_ci95"] = wilson(s["battle_wins"], s["battle_known"])
    return by


def compare(runs: list[Run], baseline: str, candidate: str, min_runs: int = 30) -> dict:
    """升級規則（保守）：候選與基準各至少 min_runs 局；本局通關率不顯著變差（p≥0.05 或候選較高），
    且單場戰鬥勝率候選較高且 p<0.05 → promote；樣本不足 → need_more；顯著變差 → reject。"""
    s = summarize(runs)
    a, b = s.get(baseline), s.get(candidate)
    if not a or not b or a["runs"] < min_runs or b["runs"] < min_runs:
        return {"decision": "need_more", "summary": s, "min_runs": min_runs}
    p_run = two_prop_p(a["pass"], a["runs"], b["pass"], b["runs"])
    p_bat = two_prop_p(a["battle_wins"], a["battle_known"], b["battle_wins"], b["battle_known"])
    worse_run = b["pass"] / b["runs"] < a["pass"] / a["runs"] and p_run < 0.05
    better_bat = (b["battle_known"] and a["battle_known"] and
                  b["battle_wins"] / b["battle_known"] > a["battle_wins"] / a["battle_known"] and p_bat < 0.05)
    better_run = b["pass"] / b["runs"] > a["pass"] / a["runs"] and p_run < 0.05
    if worse_run:
        decision = "reject"
    elif better_run or better_bat:
        decision = "promote"
    else:
        decision = "no_difference"
    return {"decision": decision, "p_run": p_run, "p_battle": p_bat, "summary": s}
