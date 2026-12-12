# MAA v6.23.3 原始碼研究（階段一：僅原始碼，尚未取得安裝包與 Log）

來源：官方儲存庫 tag `v6.23.3`（commit 2ad2c02，Release v6.23.3）。所有結論附檔案依據。
尚未完成：安裝包內實際資源/設定核對、歷史 Log 失敗分析（等待壓縮檔）。

## 1. 已確認事實

### 1.1 MAA 已具備「槽位化」戰術（不要重複開發）
- `resource/roguelike/<主題>/recruitment.json`：`priority[]` 每項是「干員組(group)」，組內干員有序（`opers`），
  含 `recruit_priority / promote_priority / is_key / is_start / skill / skill_usage / auto_retreat /
  recruit_priority_offsets / collection_priority_offsets`；`team_complete_condition` 為陣容完備檢測。
  依據：`src/MaaCore/Config/Roguelike/RoguelikeRecruitConfig.h`、`docs/zh-cn/protocol/integrated-strategy-schema.md`。
- `resource/roguelike/<主題>/autopilot/*.json`（每關一檔）：`replacement_home`、`blacklist_location`、
  `deploy_plan[{groups[], location, direction, condition:[擊殺下限,上限]}]`、`retreat_plan`、
  `role_order`、`force_air_defense_when_deploy_blocking_num`（後兩者官方標示不推薦）。
  依據：`RoguelikeCopilotConfig.cpp`、`AsstBattleDef.h` 的 `CombatData`。
- 部署決策（`RoguelikeBattleTaskPlugin::do_best_deploy`）：目前手牌中的幹員 → 查其所屬 group → 取該關
  `deploy_plan[group]` 的所有 (座標, rank, 擊殺區間) → 依 rank 排序，第一個未被占用且不在黑名單的座標；
  幹員尚未可部署（費用不足）時直接等待。**這就是「組 + 地塊」的槽位化，且天然支援替代幹員**
  （同組內依 `order_in_group` 排序，缺人則下一組/下一幹員補位）。
- 未命中 deploy_plan 時回退 `calc_best_oper`：`role_order` + 阻擋/對空/醫療「緊急家門」邏輯（泛用邏輯）。
  關卡無作業檔時，家門取地圖 Home 地塊（`calc_stage_info`），`role_order` 用預設。
- 戰鬥關卡以 OCR 辨識關卡名，再查 `Arknights-Tile-Pos/overview.json`（4377 關）取地圖與地塊。

### 1.2 擴充與覆蓋機制
- `ResourceLoader.cpp` 的 `load_with_custom`：載入 X.json 後若資源根目錄存在 `X_custom.json` 會再載入。
  註解明示 custom 檔「始終位於資源根目錄」。
- **合併語意（關鍵）**：
  - 招募：`RoguelikeRecruitConfig::parse` 開頭 `clear(theme)` → custom **整個取代該主題**，不是增量合併。
  - 戰鬥作業：`autopilot` 為目錄遞迴載入，同 `stage_name` 後載入者覆蓋整關（以 stage 為單位）。
  - 因此覆蓋層應「複製官方檔 → 就地修改 → 以 custom 載入」，並在版本升級時做差異合併。
- 本地 OCR/模型也可 `_custom` 覆蓋（`PaddleOCR`、onnx），無需改核心。

### 1.3 路線、商店
- 傀影（Phantom）沒有路線規劃：`RoguelikeRoutingTaskPlugin` 僅對 Sarkaz 與 JieGarden 啟用
  （`Map/RoguelikeRoutingTaskPlugin.cpp:22`）；路線資料在 `resource/roguelike/{Sarkaz,JieGarden}/map.json`。
  傀影的選路走 tasks 流程，**無可用 JSON 權重**。
- 商店：`shopping.json`（有序藏品優先表，含 `no_longer_buy`）；遭遇事件：`encounter/default.json`
  （`option_num` / `choose`，固定選項索引，無條件式）。皆為純 JSON、可改。

### 1.4 傀影作業覆蓋率
- 傀影戰鬥關名共 54 個（`ISW-NO` 36、`DF` 9、`SP` 5、`DU` 4），已有作業 47 個。
- **無作業的 7 關（走泛用邏輯）**：乌萨斯的渴求、别无所求、萨卡兹的渴求、诸事不顺、这位乌萨斯人、
  高普尼克之拳、鸭爵的宴会。這是最先驗證的弱點候選，待 Log 確認。
- 他主題作業數：Mizuki 48、Sami 55(49 名)、Sarkaz 30、JieGarden 38、BlackFlow 1。

### 1.5 BlackFlow 為新範式
- `src/MaaCore/Task/Roguelike/BlackFlow/` 已含 Planner / Policy / SafetyValue / StateSpace（地圖感知 + 規劃式路線）。
  為官方內建規劃器的實例，可作為「JSON 之外需改核心」的參照設計，但僅適用 BlackFlow。

## 2. 可 JSON 修改 vs 需改核心（初判）
| 項目 | 可 JSON | 需改核心 |
|---|---|---|
| 招募優先、核心/開局、技能、完備度、藏品加成 | ✅ recruitment(_custom).json | |
| 每關部署座標/朝向/擊殺區間/撤退 | ✅ autopilot/*.json | |
| 商店購買順序、事件選項 | ✅ shopping/encounter | |
| 傀影選路（節點權重） | ❌ 無資料驅動 | ✅ 或外層控制 |
| 依「場上實時狀態」（血量/來怪類型/藏品）動態切換計畫 | ❌ 僅擊殺數條件 | ✅ 或外層控制 |
| 藏品→作業的條件式（例：持有X則用B計畫） | ❌（僅招募有 collection offset） | ✅ |
| 二倍速 | 內建於戰鬥任務（未於本階段深查） | |

## 3. 對 GPT/Codex 整合的含義
1. 不需自建槽位系統：以 MAA 的 group 作為共通「槽位語彙」，AI 學到的經驗產出為 `autopilot` + `recruitment` 的 custom 檔。
2. 戰術共享層可以 `stage_name` + `group` 為鍵；主線/活動作業（`resource/copilot/*`，幹員名為鍵）與肉鴿（group 為鍵）
   需要一張「幹員→group」映射表（來源：各主題 recruitment.json）。
3. Codex 的 battle replay 若為「固定幹員+座標+時間」，與 MAA 的「group+座標+擊殺數」格式不同，
   需要轉換器而非直接整合（待看其實際格式後確認）。

## 4. 待辦（需安裝包/Log）
- 比對安裝包 resource 與 tag 原始碼是否一致（是否含 hot-update 的 `cache/resource` 覆蓋）。
- 解析 `debug/asst.log`、`config/` 等：各關失敗/漏怪/卡死統計。
- 確認二倍速切換位置與條件；確認 `_custom` 在 hot-update 路徑下的載入順序。
- 驗證覆蓋層升級相容（官方 schema 欄位增減）與回滾（以檔案版本 + 啟動前雜湊檢查）。
