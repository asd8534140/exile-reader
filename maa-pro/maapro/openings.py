"""開局任務參數（MAA 原生 Roguelike 任務參數，非資源檔）驗證與輸出。

參數名依 MaaCore v6.23.3 `Task/Roguelike/RoguelikeConfig.cpp`（theme、mode、difficulty、squad、roles、
core_char_list[{name,use_support}]）與 `RoguelikeCustomStartTaskPlugin.cpp:91-92`（squad、roles）。
合法值取自 GUI `MaaWpfGui/ViewModels/UserControl/TaskQueue/RoguelikeTaskUserControlModel.cs` 與
`Configuration/Single/MaaTask/RoguelikeTask.cs`（RoguelikeMode）。分隊名稱由 OCR 比對文字，寫錯就選不到。
"""
from __future__ import annotations

from typing import Any

from maapro import maares

MAX_DIFFICULTY = {"Phantom": 15, "Mizuki": 18, "Sami": 15, "Sarkaz": 18, "JieGarden": 18, "BlackFlow": 16}
_BASE_MODES = {0, 1, 4, 6, 7}  # Exp, Investment, Collectible, Squad, Exploration
MODES = {"Phantom": _BASE_MODES, "Mizuki": _BASE_MODES, "Sami": _BASE_MODES | {5}, "Sarkaz": _BASE_MODES,
         "JieGarden": _BASE_MODES | {20001}, "BlackFlow": {0, 1, 30003}}
_ROLES = ["先手必胜", "稳扎稳打", "取长补短", "随心所欲"]
ROLES = {t: set(_ROLES) for t in MAX_DIFFICULTY}
ROLES["JieGarden"] |= {"灵活部署", "坚不可摧"}
ROLES["BlackFlow"] |= {"灵活部署", "坚不可摧"}
_COMMON_SQUADS = ["指挥分队", "后勤分队", "突击战术分队", "堡垒战术分队", "远程战术分队", "破坏战术分队"]
_THEME_SQUADS = {
    "Phantom": ["集群分队", "矛头分队", "研究分队"],
    "Mizuki": ["集群分队", "矛头分队", "心胜于物分队", "物尽其用分队", "以人为本分队", "研究分队"],
    "Sami": ["集群分队", "矛头分队", "永恒狩猎分队", "生活至上分队", "科学主义分队", "特训分队"],
    "Sarkaz": ["集群分队", "矛头分队", "魂灵护送分队", "博闻广记分队", "蓝图测绘分队", "因地制宜分队", "异想天开分队",
               "点刺成锭分队", "拟态学者分队", "专业人士分队"],
    "JieGarden": ["特勤分队", "高台突破分队", "地面突破分队", "游客分队", "司岁台分队", "天师府分队", "花团锦簇分队",
                  "棋行险着分队", "岁影回音分队", "代理人分队", "知学分队", "商贾分队"],
    "BlackFlow": ["特勤分队", "矛头分队", "高台突破分队", "地面突破分队", "本源研修分队", "文明开化分队", "开拓者分队",
                  "多边贸易分队", "地质调查分队", "团结阵线分队", "踏足遍历分队"],
}
SQUADS = {t: set(v) | set(_COMMON_SQUADS) | ({"高规格分队"} if t != "BlackFlow" else set())
          for t, v in _THEME_SQUADS.items()}
KNOWN_KEYS = {"theme", "mode", "difficulty", "squad", "roles", "core_char_list", "core_char", "use_support",
              "starts_count", "investment_enabled", "stop_at_final_boss", "refresh_trader_with_dice",
              "start_with_elite_two", "only_start_with_elite_two", "collectible_mode_squad", "collectible_mode_roles",
              "collectible_mode_shopping", "collectible_mode_core_char_list", "investment_with_more_score",
              "first_floor_foldartal", "start_foldartal_list", "blackflow_start_utopia", "blackflow_start_rewards",
              "blackflow_start_animals", "blackflow_start_reward_priority"}


def validate_params(params: dict, maa: maares.MaaTree | None = None) -> list[str]:
    """回傳錯誤訊息列表（空＝可被 MAA 接受）。core_char 會對照該主題 recruitment.json（GUI 也只列這些人）。"""
    errs: list[str] = []
    t = params.get("theme")
    if t not in MAX_DIFFICULTY:
        return [f"未知主題：{t}"]
    for k in params:
        if k not in KNOWN_KEYS:
            errs.append(f"MaaCore 不讀取的參數：{k}")
    if params.get("mode", 0) not in MODES[t]:
        errs.append(f"{t} 不支援 mode={params.get('mode')}（可用 {sorted(MODES[t])}）")
    d = params.get("difficulty")
    if d is None:
        errs.append("缺少 difficulty（需依帳號已解鎖難度填寫）")
    elif not (isinstance(d, int) and -1 <= d <= MAX_DIFFICULTY[t]):
        errs.append(f"difficulty={d} 超出 {t} 範圍 0–{MAX_DIFFICULTY[t]}")
    if params.get("squad") and params["squad"] not in SQUADS[t]:
        errs.append(f"{t} 沒有分隊「{params['squad']}」")
    if params.get("roles") and params["roles"] not in ROLES[t]:
        errs.append(f"{t} 沒有職業組合「{params['roles']}」")
    if maa is not None:
        rec = maa.load_official(maares.rel_recruitment(t))[0]
        pool = {o["name"] for g in rec["priority"] for o in g["opers"]}
        for c in params.get("core_char_list", []) or []:
            if c.get("name") not in pool:
                errs.append(f"核心幹員「{c.get('name')}」不在 {t} recruitment.json")
    return errs


def resolve(openings: list[dict], oid: str, overrides: dict[str, Any] | None = None) -> dict:
    o = next((x for x in openings if x["id"] == oid), None)
    if o is None:
        raise KeyError(f"沒有開局 {oid}（可用：{', '.join(x['id'] for x in openings)}）")
    params = dict(o["params"])
    params.update(overrides or {})
    return {"id": oid, "deployable": bool(o.get("deployable", False)), "evidence_level": o.get("evidence_level"),
            "params": params}
