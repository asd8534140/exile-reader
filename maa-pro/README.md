# MAA Pro v0.6.1：智慧策略核心＋本機戰術決策引擎＋自主戰鬥引擎原型＋測試版 MaaCore Shadow 整合

> **v0.3 新增**（詳見 [`docs/V0.3.md`](docs/V0.3.md)）：六個主題的獨立策略包 `packs/<theme>/`、證據分級（實證／理論候選，候選不可部署，`ensure` 需 `--allow-candidate`）、收藏品協同規則 `maapro synergy`、傀影 BOSS 候選 B001。
> **v0.3.1**：Research-v3 問題分級（`maapro triage`）、六主題候選整合、統一切換介面 `maapro select`（多主題一代安裝＋開局參數驗證），見 [`docs/V0.3.md`](docs/V0.3.md) 與 [`docs/research-v3-triage.md`](docs/research-v3-triage.md)。
> **v0.4**：本機戰術決策引擎 `maapro tactics`（依幹員盒＋地圖決定部署位置/朝向/順序/替代組/技能用法 → 原生作業；盤後有界學習；零 Token），見 [`docs/TACTICS.md`](docs/TACTICS.md) 與整合說明 [`HANDOFF.md`](HANDOFF.md)。
> **v0.5**：ArknightsGameData 補資料（費用/技能/路線/波次/敵人/收藏品）、威脅加權站位與費用排序、離線戰鬥模擬器與局內策略原型、MaaFramework 局內接入可行性（結論：本約束下不可行，保留戰前架構），見 [`docs/V0.5.md`](docs/V0.5.md)。
> **v0.6**：本機自主戰鬥引擎離線原型 `maapro.battle`（統一戰場狀態、重用 MAA ONNX 辨識、即時顧問、確認後才提交、斷路器、閉環模擬與回放、結構化戰報）；控制權交接核實後推薦「測試版 MaaCore 顧問掛鉤」（未編譯、未接實機），見 [`docs/V0.6.md`](docs/V0.6.md)。
> **v0.6.1**：測試版 MaaCore 整合原型（方案 A）：v6.23.3 最小侵入 patch（編譯開關預設關閉，Linux 已編譯 OFF/ON）＋ Shadow Mode 顧問（只觀察、建議、記錄分歧，MaaCore 永遠是唯一控制者）、波次預測、滿血敵人動態基線、離線素材回放；**未開啟接管、未實機驗證**，見 [`docs/V0.6.1.md`](docs/V0.6.1.md) 與 [`maacore/README.md`](maacore/README.md)。
> v0.1 策略包 `strategies/phantom` 保持不變，供進行中的批次測試使用。

零 Token、不改原版 MAA 的肉鴿策略覆蓋層。產出的全是 **MAA 原生 schema 的 JSON**，戰鬥仍由 MAA 本身以原有速度（含二倍速）執行。
程式只用 Python 標準函式庫（≥3.10；僅 v0.6 辨識模組需要選用套件 numpy／opencv／onnxruntime），授權 AGPL-3.0（與 MAA、MaaPilot、AUTO-MAS 相同）。

依據版本：MAA `v6.23.3`（2ad2c02）。研究背景見 `../research/`。

## 一、設計重點（皆有原始碼依據）

| 決策 | 依據 |
|---|---|
| **不用 MAA 的 `X_custom.json`** | `ResourceLoader.cpp` 的 custom 檔一律放資源根目錄、只取檔名主幹。肉鴿 `recruitment.json` 的 custom 檔名 `recruitment_custom.json` 和公招的 `recruitment.json` 相同，會被公招 `RecruitConfig::parse`（`at("tags")`）讀到而載入失敗；`autopilot` 的 custom 會被當目錄遍歷。v6.23.3 下不可用。 |
| **改寫入 `<MAA>/cache/resource`** | GUI `AsstProxy.cs` LoadResource()：官服先載 `resource` 再載 `cache/resource`；`ResourceLoader::load_resource` 缺檔時沿用前者。後載同名檔即覆蓋。 |
| **招募檔要輸出完整檔** | `RoguelikeRecruitConfig::parse` 開頭 `clear(theme)`，後載的會整個取代該主題。 |
| **作業以關卡為單位覆蓋** | `RoguelikeCopilotConfig::parse` 用 `insert_or_assign(stage_name)`。 |
| **沿用 MAA 原生槽位化戰術** | `deploy_plan` 以「組」為單位，替代幹員由組內順序遞補（`do_best_deploy`），所以不另做槽位系統。 |
| **條件在掛機前評估** | MAA 一次載入資源，局內不能依分隊或難度切換，所以 `applies_to` 在建置時評估。 |

## 二、指令

```bash
pip install -e maa-pro        # 或直接在 maa-pro/ 下用 python -m maapro.cli
```

```bash
maapro audit  --maa "D:/MAA"                                          # 審計官方資源缺陷（唯讀）
```

```bash
maapro ensure --maa "D:/MAA" --pack maa-pro/strategies/phantom --profile fixes --ctx maa_core=6.23.3
```

```bash
maapro status --maa "D:/MAA"
```

```bash
maapro rollback --maa "D:/MAA"                                        # 回到上一代；沒有上一代就回到純原版
```

```bash
maapro uninstall --maa "D:/MAA"                                       # 純原版
```

`ensure` 是冪等的，建議放在**每次掛機前**執行：

| 情況 | 行為 |
|---|---|
| 已安裝、檔案完好、策略包內容與情境未變 | 不動作 |
| MAA 熱更新覆蓋了我們的檔 | 以新的官方檔為基底重新套用補丁 |
| 補丁套用或驗證失敗 | 自動移除覆蓋、退回純原版，退出碼 0（不阻斷掛機），結果 `action=fallback_original` |

戰術引擎：`maapro tactics plan|adapt|eval|pack|learn|bundle|review|sim|data`（見 `docs/TACTICS.md`、`docs/V0.5.md`；`--gamedata` 啟用 v0.5）。

戰鬥引擎原型（v0.6，離線）：`python -m maapro.battle sim|replay|serve|vision|report`（見 `docs/V0.6.md`）。

其他：`build`、`install`（分步執行）、`draft --stage <關>`（產生草稿）、`parse` / `compare`（A/B 統計）。所有輸出都是 JSON。

## 三、給 Codex 的整合點

1. **AUTO-MAS（GUI 路線）**：在 AUTO-MAS 的「任務前腳本」（`AutoProxy.run_user_scripts_before`）呼叫 `maapro ensure ...`。MAA 啟動時就會載入覆蓋。
2. **MaaPilot / 直接呼叫 MaaCore**：`maapro build --out <dir>` 之後，把 `<dir>` 加進 `maacore_runner` 的 `resources` 陣列（放在官方與 cache 之後）。這樣不寫 MAA 目錄，最乾淨。
3. **戰績蒐集**：`maacore_runner` 的 stdout 每行是 `{"msg","details"}`，可直接執行：

   ```bash
   maapro parse --profile fixes < callbacks.jsonl >> runs.jsonl
   ```

   GUI 路線還沒有 parser，需要從 `asst.log` 轉換，待取得實際 log 後實作。
4. **A/B 判定**：

   ```bash
   maapro compare --baseline baseline --candidate trial < runs.jsonl
   ```

   每組至少 30 局。整局通關率顯著變差 → `reject`；通關率或單場勝率顯著提升 → `promote`；否則 `need_more` 或 `no_difference`。
   建議 baseline 與候選交替跑（ABAB），每局前用 `ensure` 切換設定檔。
5. **AI 盤後改進**：AI 只在盤後讀 `runs.jsonl` 和 `audit` 結果，產出新的補丁檔（`strategies/<主題>/patches/*.json`），經 `build` 驗證與 A/B 後才升級。正常掛機不呼叫任何 LLM。

## 四、策略包（`strategies/phantom`）v0.1 內容

| 設定檔 | 補丁 | 說明 |
|---|---|---|
| `baseline` | 無 | 純原版，A/B 對照組 |
| `fixes`（建議預設） | F001–F003 | 刪除 4 條永不成功的部署條目：大盜當頭 [8,2]（tile_floor）、寒淵惜別 [2,6]（tile_forbidden）與 [5,3]、感化 [9,4]（後兩者是治療組放在近戰格）。MAA 拖放後會無條件登記格子為已佔用（`BattleHelper.cpp:516`），所以這些條目每場會浪費一次拖放，並留下錯誤的戰場狀態。 |
| `trial` | fixes + C001 + D001–D007 | C001：觀察 [5,3] 引用傀影不存在的「处决者」組，條目永不命中，改為「地面单切」（Sami 处决者組 18 人中有 15 人在此組）。D001–D007：7 個官方沒有作業的關卡（烏薩斯的渴求、別無所求、薩卡茲的渴求、諸事不順、這位烏薩斯人、高普尼克之拳、鴨爵的宴會）的地圖草稿。 |

- **草稿演算法**：阻擋點涵蓋所有出怪點到藍門的最短路徑，遠程位依距離分配。在 47 張有人工作業的傀影地圖上，阻擋點與人工 `replacement_home` 距離 ≤1 的吻合率是 28/47。這只是候選，**必須 A/B 驗證**。
- **官方日後補上同名作業時**：草稿自動讓位（`on_official_exists: skip`）。

**v0.1 沒有改招募、晉升、藏品、商店、事件**：目前沒有任何實戰數據能證明哪個優先級該改。工具已支援這些修改（見 `strategies/README.md`），等第一批 A/B 數據再出補丁，不憑感覺改參數。

## 五、限制（需要改核心或外層才能做到）

- **傀影選路**：`RoguelikeRoutingTaskPlugin` 只對 Sarkaz / JieGarden 啟用，傀影沒有可用 JSON 調整的路線權重。
- **依局內狀態切換作業**（血量、藏品、敵人）：MAA 只支援擊殺數條件（`condition`）。
- **勝負事件解析**：`MissionFailedFlag` / `MissionCompletedFlag` 的觸發時機未經實戰驗證，`records.py` 需用實際 log 校驗。
- **未實機驗證**：本階段沒有啟動遊戲。所有結論來自原始碼與資源檔交叉驗證，以及單元與整合測試。

## 六、測試

```bash
cd maa-pro && python -m unittest discover -s . -p 'test_*.py'
```

```bash
MAA_ROOT=/path/to/MAA python -m unittest discover -s . -p 'test_*.py'   # 加跑真實資源整合測試
```

共 156 個測試（v0.1 29 個＋v0.3 34 個＋v0.4 18 個＋v0.5 19 個＋v0.6 39 個＋v0.6.1 17 個），涵蓋：補丁操作；鏡像 MaaCore 的 schema 驗證；建置採 fail-closed；相容版本檢查；安裝與移除後位元組還原；多代回滾；熱更新覆蓋後的自癒；失敗時退回原版；草稿品質門檻；戰績解析與 A/B 判定。
