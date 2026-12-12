"""收藏品協同：把「【分支】/【職業】干員獲得 X」類效果轉成本機規則（零 token、純查表）。

問題（MAA v6.23.3 原生資料實測）：商店 `chars` 條件只列少數幹員，例如傀影「扩散之手」效果涵蓋
【扩散术师】【链术师】【轰击术师】，`chars` 卻只有 ["异客"]；隊伍裡有伊芙利特、莫斯提马時 MAA 不會優先買。

做法：
1. 效果文字的【標籤】→ subProfessionId / profession。對照表取自 MaaCore 原始碼
   `Common/AsstBattleDef.h`（SubRole 註解中文名）與 `Config/Miscellaneous/BattleDataConfig.h`（id ↔ SubRole），
   不靠記憶。
2. 一致性檢查：原生 `chars` 每個幹員都必須落在標籤範圍內，否則判定為「不是單純分支加成」而不動它。
3. 擴充對象只限該主題 recruitment.json 出現過的幹員（MAA 會招的人），且稀有度 ≥ min_rarity。

限制（照實記錄）：招募的 `collection_priority_offsets` 只看商店買到的收藏品（RoguelikeShoppingTaskPlugin.cpp:291
才寫入 status().collections），事件/戰鬥掉落的收藏品 MAA 不知道。所以本模組只產生商店補丁，不產生招募偏移。
證據等級：effect_text_derived（理論候選，不可直接部署）。
"""
from __future__ import annotations

import re
from typing import Any, Iterable

# 中文分支名 → battle_data subProfessionId（由 MaaCore v6.23.3 原始碼自動抽出，73 項）
BRANCH_IDS: dict[str, str] = {
    '尖兵': 'pioneer', '冲锋手': 'charger', '战术家': 'tactician', '执旗手': 'bearer', '情报官': 'agent',
    '策士': 'counsellor', '强攻手': 'centurion', '斗士': 'fighter', '术战者': 'artsfghter', '教官': 'instructor',
    '领主': 'lord', '剑豪': 'sword', '武者': 'musha', '无畏者': 'fearless', '收割者': 'reaper',
    '解放者': 'librator', '重剑手': 'crusher', '撼地者': 'hammer', '本源近卫': 'primguard', '佣兵': 'mercenary',
    '铁卫': 'protector', '守护者': 'guardian', '不屈者': 'unyield', '驭法铁卫': 'artsprotector',
    '决战者': 'duelist', '要塞': 'fortress', '哨戒铁卫': 'shotprotector', '本源铁卫': 'primprotector',
    '速射手': 'fastshot', '重射手': 'closerange', '炮手': 'aoesniper', '神射手': 'longrange',
    '散射手': 'reaperrange', '攻城手': 'siegesniper', '投掷手': 'bombarder', '猎手': 'hunter',
    '回环射手': 'loopshooter', '裂空炮手': 'skybreaker', '中坚术师': 'corecaster', '扩散术师': 'splashcaster',
    '驭械术师': 'funnel', '阵法术师': 'phalanx', '秘术师': 'mystic', '链术师': 'chain', '轰击术师': 'blastcaster',
    '本源术师': 'primcaster', '塑灵术师': 'soulcaster', '医师': 'physician', '群愈师': 'ringhealer',
    '疗养师': 'healer', '行医': 'wandermedic', '咒愈师': 'incantationmedic', '链愈师': 'chainhealer',
    '守望者': 'watchman', '凝滞师': 'slower', '削弱者': 'underminer', '吟游者': 'bard', '护佑者': 'blessing',
    '召唤师': 'summoner', '工匠': 'craftsman', '巫役': 'ritualist', '游击手': 'supportiveranger',
    '处决者': 'executor', '推击手': 'pusher', '伏击客': 'stalker', '钩索师': 'hookmaster', '怪杰': 'geek',
    '行商': 'merchant', '陷阱师': 'traper', '傀儡师': 'dollkeeper', '炼金师': 'alchemist', '巡空者': 'skywalker',
    '调度者': 'dispatcher',
}
PROFESSION_IDS: dict[str, str] = {
    '先锋': 'PIONEER', '近卫': 'WARRIOR', '重装': 'TANK', '狙击': 'SNIPER',
    '术师': 'CASTER', '医疗': 'MEDIC', '辅助': 'SUPPORT', '特种': 'SPECIAL',
}
_OPER_PROFESSIONS = set(PROFESSION_IDS.values())
_TAG = re.compile(r"【(.+?)】")


def operators_by_name(battle_chars: Iterable[dict]) -> dict[str, dict]:
    """名稱 → 幹員。同名時優先真正幹員（異客另有同名 TRAP 裝置）。"""
    out: dict[str, dict] = {}
    for c in battle_chars:
        n = c.get("name", "")
        if c.get("profession") in _OPER_PROFESSIONS or n not in out:
            if n in out and out[n].get("profession") in _OPER_PROFESSIONS:
                continue
            out[n] = c
    return out


def relic_scope(item: dict) -> dict | None:
    """效果文字 → {"field": subProfessionId|profession, "ids": [...], "tags": [...]}；
    無標籤、標籤混雜分支與職業、或含未知標籤（例：【召唤物】）回傳 None。"""
    tags = _TAG.findall(item.get("effect", ""))
    if not tags:
        return None
    if all(t in BRANCH_IDS for t in tags):
        return {"field": "subProfessionId", "ids": [BRANCH_IDS[t] for t in tags], "tags": tags}
    if all(t in PROFESSION_IDS for t in tags):
        return {"field": "profession", "ids": [PROFESSION_IDS[t] for t in tags], "tags": tags}
    return None


def in_scope(oper: dict | None, scope: dict) -> bool:
    return oper is not None and oper.get(scope["field"]) in scope["ids"]


def recruit_pool(recruitment: dict) -> list[str]:
    """該主題 recruitment.json 出現的幹員（保留首次出現順序）。"""
    seen: dict[str, None] = {}
    for g in recruitment.get("priority", []):
        for o in g.get("opers", []):
            seen.setdefault(o.get("name", ""), None)
    seen.pop("", None)
    return list(seen)


def analyse(shopping: dict, recruitment: dict, battle_chars: Iterable[dict], *, min_rarity: int = 4) -> list[dict]:
    """逐件檢查有 `chars` 條件且效果帶標籤的商品。回傳每件的範圍、一致性與建議新增幹員。"""
    opers = operators_by_name(battle_chars)
    pool = recruit_pool(recruitment)
    out = []
    for item in shopping.get("priority", []):
        if "chars" not in item:
            continue
        scope = relic_scope(item)
        if scope is None:
            continue
        native = list(item["chars"])
        outside = [n for n in native if not in_scope(opers.get(n), scope)]
        rec: dict[str, Any] = {"name": item["name"], "tags": scope["tags"], "field": scope["field"],
                               "ids": scope["ids"], "native_chars": native, "consistent": not outside,
                               "outside_scope": outside, "add": []}
        if not outside:
            rec["add"] = [n for n in pool if n not in native and in_scope(opers.get(n), scope)
                          and int(opers[n].get("rarity", 0)) >= min_rarity]
        out.append(rec)
    return out


def shop_patch(theme: str, analysis: list[dict], *, patch_id: str = "S001",
               fields: tuple[str, ...] = ("subProfessionId",)) -> dict | None:
    """把一致且有新增幹員的分析結果轉成 maapro 商店補丁（MAA 原生 schema 的 chars 欄位，set_item）。

    預設只擴充「分支型」（X之手）。職業型（所有【近卫】…）擴充後幾乎每隊都符合，等於取消原生的條件限制，
    與原作者「只為核心幹員買」的意圖不同，只列在分析報告，不產生補丁。
    """
    use = [a for a in analysis if a["consistent"] and a["add"] and a["field"] in fields]
    ops = [{"op": "set_item", "name": a["name"], "fields": {"chars": a["native_chars"] + a["add"]},
            "optional": True} for a in use]
    if not ops:
        return None
    summary = "；".join(f"{a['name']}+{len(a['add'])}" for a in use)
    return {
        "id": patch_id, "version": 1, "target": "shopping", "status": "candidate", "kind": "relic_synergy",
        "risk": "low", "evidence_level": "effect_text_derived",
        "rationale": (f"{theme} 收藏品效果涵蓋整個分支/職業，原生 chars 只列少數幹員。依效果標籤與 battle_data "
                      f"subProfessionId/profession 擴充為本主題招募池中同分支 ≥4★ 幹員（原生 chars 全數保留在前）：{summary}。"
                      "只改購買條件，不改商店順序。"),
        "evidence": ["maapro synergy（MaaCore AsstBattleDef.h + BattleDataConfig.h 分支對照）"],
        "ops": ops,
    }


def score_team(team: Iterable[str], shopping: dict, battle_chars: Iterable[dict], *,
               owned: Iterable[str] = ()) -> list[dict]:
    """離線評分：每件分支型收藏品對目前隊伍的受益人數。owned 為已持有的收藏品。

    分數 = 受益幹員數（同分支多人可同時受益）。供人工檢視、作業設計與 v0.4 A/B 參考；MAA 局內不讀這份評分。
    """
    opers = operators_by_name(battle_chars)
    team = list(team)
    owned = set(owned)
    rows = []
    for item in shopping.get("priority", []):
        scope = relic_scope(item)
        if scope is None:
            continue
        members = [n for n in team if in_scope(opers.get(n), scope)]
        if members:
            rows.append({"name": item["name"], "score": len(members), "members": members,
                         "owned": item["name"] in owned, "tags": scope["tags"]})
    rows.sort(key=lambda r: (-r["score"], r["owned"], r["name"]))
    return rows
