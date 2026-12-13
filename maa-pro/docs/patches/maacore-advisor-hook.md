# 方案 A：MaaCore 測試版「戰鬥顧問」掛鉤（草稿，**未編譯、未實機測試**）

> **已由 v0.6.1 的 `maacore/`（實際 patch、已在 Linux 編譯）取代。** 本檔保留作為 v0.6 設計紀錄；v0.6.1 改為唯寫 shadow 事件流，沒有回傳通道。

對照 MAA v6.23.3 原始碼（`src/MaaCore/Task/Roguelike/RoguelikeBattleTaskPlugin.cpp`、`Task/BattleHelper.cpp`）。
只改測試版核心，**不覆蓋正式 MAA、不改 AUTO-MAS**。MAA 為 AGPL-3.0：此修改若散布須公開原始碼；自用不受影響。

## 原則
1. 單一控制權：所有截圖、拖曳、點擊仍由 MaaCore 自己的 controller 執行；顧問只回建議。
2. 不中斷任務：戰鬥仍在 `RoguelikeBattleTaskPlugin::_run` 內，`RoguelikeStatus`（希望、幹員、收藏品…）全程保留，
   不需要 AsstStop / 重啟 / 續接，AUTO-MAS 看到的是正常 MAA 日誌。
3. 失敗即退回原生：連不上、逾時（300 ms）、回 `native` → 本場走原本 `do_best_deploy` 等邏輯。
4. 確認後才提交：MaaCore 原本 `deploy_oper` 拖完就 `register_deployed_oper`（樂觀提交，BattleHelper.cpp:409-520）；
   掛鉤版本在下一次 `update_deployment` 看到卡片消失、費用下降後才回報成功，失敗交給顧問追蹤器判定原因。
5. 防止誤關技能：`click_skill` 的模板 `BattleSkillReadyOnClick-TopView` 含 `BattleSkillStopOnClick-TopView.png`
   （tasks 定義），也就是看到「停止」鈕也會點 → 對持續型技能是關閉。顧問動作只在辨識為「就緒」時點，
   掛鉤先單獨比對 Stop 模板，命中就放棄。

## 改動點（虛擬碼，C++20，風格同 MaaCore）

```cpp
// RoguelikeBattleTaskPlugin.h：新增
#include "Utils/AdvisorClient.h"            // 新檔：127.0.0.1 TCP + JSON Lines（meojson 已在專案內）
std::unique_ptr<AdvisorClient> m_advisor;   // nullptr = 原生
bool m_advisor_native = false;

// _run()：calc_stage_info() 與 update_deployment(true) 之後
if (auto port = Config.get_options().advisor_port; port > 0) {         // 新增選項，預設 0 = 關閉
    m_advisor = AdvisorClient::connect("127.0.0.1", port, 300ms);
    if (m_advisor && !m_advisor->hello(stage_json())) m_advisor.reset();  // 版本不符或拒絕 → 原生
}

// do_once()：在 update_cost / update_kills 之後、原本的 deploy 決策之前
if (m_advisor && !m_advisor_native) {
    json::value st = make_state(image);   // 見下方欄位對照
    auto reply = m_advisor->call({{"type","state"},{"state",st}});      // 逾時回 nullopt
    if (!reply || reply->at("type").as_string() == "native") {
        m_advisor_native = true;           // 本場不再詢問，直接落到下面原生邏輯
    } else {
        for (auto& a : reply->at("actions").as_array()) {
            if (!execute_advice(a, image)) break;   // 一次最多一個拖曳；失敗不重試，交給下一幀
        }
        return true;                       // 本幀已由顧問處理（未處理時才走原生）
    }
}
```

```cpp
bool RoguelikeBattleTaskPlugin::execute_advice(const json::value& a, const cv::Mat& image) {
    const auto kind = a.at("kind").as_string();
    const auto name = a.at("oper").as_string();
    if (kind == "deploy") {
        Point loc(a.at("tile")[0].as_integer(), a.at("tile")[1].as_integer());
        if (!m_side_tile_info.contains(loc) || m_used_tiles.contains(loc)) return false;   // 格子不存在／已佔用
        auto dir = parse_direction(a.at("direction").as_string());
        return deploy_oper(name, loc, dir);          // MaaCore 自己的拖曳（含 SWIPE_WITH_PAUSE、方向拖曳）
    }
    if (kind == "retreat") return retreat_oper(name);
    if (kind == "skill") {
        if (!is_skill_ready(name, image)) return false;     // skill_ready_cls 必須是 y
        if (stop_button_visible(name)) return false;        // 看到 Stop 模板 → 技能啟動中，不點（防誤關）
        return use_skill(name, /*timeout_ms=*/0);
    }
    return false;
}
```

## make_state 欄位對照（MaaCore 既有資料 → BattleState）
| BattleState | MaaCore 來源 |
|---|---|
| cost / cost_conf | `m_cost`（update_cost，OCR；失敗時 conf=0） |
| kills / total | `m_kills` / `m_total_kills` |
| cards[] | `m_cur_deployment_opers`：name、cost、available、cooling、role；elite 取 `RoguelikeStatus.opers` |
| units[] | `m_battlefield_opers` ＋ `m_used_tiles`；skill_ready ← `is_skill_ready(loc, image)`；direction ← 部署時記錄 |
| units[].hp_ratio | MaaCore **沒有**：由顧問端用 `operators_det` 血條框＋`maapro.battle.vision.hp_ratio` 補，或傳 frame |
| enemies[] | MaaCore **沒有敵人辨識**：傳 frame（JPEG base64 或 tmpfs 路徑）給顧問端跑偵測器；無偵測器時為空 |
| phase | `check_in_battle(image)`／`check_pause_button(image)` |
| deploy_left | 關卡 characterLimit − 已部署數（`calc_stage_info` 的 Tile-Pos 關卡資料） |

## 建置與隔離（使用者決策後才執行）
- 另建資料夾（例：`D:\MAA-advisor-test\`）放完整 MAA 可攜版＋測試版 `MaaCore.dll`；正式 MAA 資料夾不動。
- AUTO-MAS 不改；測試時手動開測試版 MAA GUI，或把 AUTO-MAS 的某一個測試用排程指向測試資料夾（使用者自行決定）。
- 顧問端：`python -m maapro.battle serve --port 37651 ...`（只綁 127.0.0.1）。
- 回到正式使用：關閉測試版即可；正式 MAA 未被修改。
