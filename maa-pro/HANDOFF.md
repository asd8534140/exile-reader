# HANDOFF：MAA Pro → Codex 一次性整合

分支：`claude/clever-newton-9l0fik`（repo `asd8534140/exile-reader`），目錄 `maa-pro/`。
依據：MAA v6.23.3（CN 官服）。Python ≥3.10，純標準函式庫，AGPL-3.0。
硬性原則：不改 MAA、AUTO-MAS 與既有掛機流程；正常戰鬥零 Token、二倍速；不用付費 API；未經實戰的一律是候選。

## 1. 成果清單

| 版本 | 內容 | 位置 |
|---|---|---|
| v0.1 | 覆蓋層核心：審計、補丁、建置、安裝（cache 目錄、多代、回滾、自癒）、草稿、戰績、A/B | `maapro/*.py`、`strategies/phantom`（**位元組凍結**，v0.2 實測使用中） |
| v0.3 | 六主題策略包、證據分級（候選不可部署）、收藏品協同 | `packs/<theme>/`、`docs/V0.3.md` |
| v0.3.1 | Research-v3 分級、統一切換 `select`、開局參數 | `docs/research-v3-triage.*`、`tools/` |
| v0.4 | 本機戰術決策引擎：依幹員盒與地圖決定位置/朝向/順序/替代組/技能用法 → 原生作業；盤後學習 | `maapro/tactics/`、`docs/TACTICS.md` |
| **v0.5** | **ArknightsGameData 補資料（費用/技能/路線/波次/敵人/收藏品）、威脅加權站位與費用排序、戰前後備阻擋、離線戰鬥模擬器與局內策略原型、MaaFramework 可行性結論** | `maapro/gamedata.py`、`tactics/threat.py`、`tactics/sim.py`、`docs/V0.5.md` |

研究背景：`../research/`。

## 2. v0.4 模組

| 檔案 | 職責 |
|---|---|
| `tactics/kb.py` | 幹員、射程（MaaCore 同款旋轉與預設）、組→戰術類別、幹員盒載入（OperBoxInfo） |
| `tactics/geo.py` | 地圖模型：地面路徑權重、咽喉、距藍門、空中線、覆蓋與朝向 |
| `tactics/engine.py` | `DEFAULT_RULES`、`Planner`（槽位＋評分＋集束搜尋）、`adapt_native`、`skill_ops` |
| `tactics/evaluate.py` | 206 關人工作業資料集、確定性切分、吻合度指標、（實驗用）權重搜尋 |
| `tactics/tpack.py` | 決策 → schema-2 候選策略包（`tactics_new` / `tactics_adapt` / `tactics_skill` / `tactics_all`） |
| `tactics/learn.py` | 盤後：每關 Wilson 統計、有界階梯調整、分析包匯出、AI 補丁白名單驗證 |
| `tactics/cli.py` | `maapro tactics plan / adapt / eval / pack / learn / bundle / review / sim / data` |
| `gamedata.py`（v0.5） | 讀使用者本機 ArknightsGameData：幹員費用/數值/技能、真實路線（WAIT/傳送）、波次、敵人、收藏品。**不散布資料**（該庫無授權） |
| `tactics/threat.py`（v0.5） | DataMapModel：威脅加權路線、遠程敵人射程（exposure）、最早到達時間（arrival） |
| `tactics/sim.py`（v0.5） | 近似戰鬥模擬器（相對比較用）＋局內策略：`Policy`（MAA 原生）與 `SmartPolicy`（技能時機/殘血救援/漏怪攔截原型） |

## 3. 整合步驟（建議順序）

1. **取得幹員盒**：MAA 執行「幹員識別」任務（OperBox），從回調中取 `msg=SubTaskExtraInfo, what=OperBoxInfo` 的 `details` 存成 `roster.json`，可直接當 `--roster` 使用。
2. **產生候選包**（每次幹員盒或規則變動時，離線執行，約 1 秒/主題）：

   ```bash
   maapro tactics pack --maa "D:/MAA" --theme Sarkaz --roster roster.json --rules rules.json --out packs-local/tactics-sarkaz
   ```

3. **A/B**：依 README「給 Codex 的整合點」走 `ensure --allow-candidate` 交替跑 `baseline` 與 `tactics_all`（或 `tactics_new`），再用 `maapro compare` 判定。**不可直接當正式設定部署。**
4. **盤後學習**（跑完一批後）：

   ```bash
   maapro parse --profile tactics_all < callbacks.jsonl >> runs.jsonl
   ```

   ```bash
   maapro tactics learn --runs runs.jsonl --rules rules.json --out rules.json
   ```

   之後回到第 2 步重新產生候選包。
5. **（選用）AI 盤後分析**：`maapro tactics bundle --runs runs.jsonl --rules rules.json --out review/`。把 `review/bundle.md` 交給本機 LLM（RTX 3070 Ti 建議 7–8B 4-bit）或人工，取回 JSON 補丁後執行 `maapro tactics review --rules rules.json --patch ai.json --out rules.json`；不合法就拒絕。**不接雲端付費 API。**

## 3.1 v0.5 追加（可選）

- 準備一份 ArknightsGameData：

  ```bash
  git clone --depth 1 --filter=blob:none --sparse https://github.com/Kengxxiao/ArknightsGameData
  ```

  再用 sparse-checkout 取下列路徑（約 190 MB）：
  - `zh_CN/gamedata/excel/` 下的 `character_table`、`skill_table`、`range_table`、`roguelike_topic_table`
  - `zh_CN/gamedata/levels/enemydata/`
  - `zh_CN/gamedata/levels/obt/roguelike/`

  資料版本應與 MAA 資源同期（本輪：AGD 2026-12-04 / MAA 2026-12-02）。
- `tactics pack` / `plan` / `sim` 加上 `--gamedata <路徑>`，就啟用 v0.5 的真實路線、波次與費用排序，並產生 `tactics_backstop` 設定檔。不加則行為與 v0.4 相同。
- **不要**把 AGD 的任何檔案放進 repo 或策略包，只在執行時讀取。
- 局內決策**不要接到實機**：MAA 局內無外部 API，與 MaaFramework 同時操作就是兩套控制器（見 `docs/V0.5.md` §3、§6）。

## 4. 介面約定

- `rules.json`：`{"weights":{}, "slots":{}, "block_end_peak":x, "stage_overrides":{關卡:{slots,weights,block_end_peak,prefer_native}}, "skill_overrides":{幹員:{skill,skill_usage,skill_times}}, "history":[]}`。未列的欄位沿用 `DEFAULT_RULES`。範圍見 `learn.BOUNDS`。
- `prefer_native=false`：即使官方已有作業，也以引擎作業取代（`on_official_exists=override`）。預設沿用官方作業，只做替代補強。
- 所有 tactics 補丁的 `evidence_level` 都是 `map_heuristic` 或 `research_hypothesis`，`deployable=false`。只有經 `compare` 判定為 promote 的補丁，才可人工改成 `in_game_validated`，再放進可部署設定檔。
- 所有命令都輸出 JSON；建置失敗時退出碼為 1，採 fail-closed，不寫入 MAA。

## 5. 驗證

```bash
cd maa-pro && python -m unittest discover -s tests -t .
```

```bash
MAA_ROOT=/path/to/MAA MAA_SRC=/path/to/MAA-source python -m unittest discover -s tests -t .
```

目前共 100 個測試全部通過（沒有 MAA_ROOT/AGD_ROOT 時跳過 22 個）。v0.5 真實資料測試需另設 `AGD_ROOT=<ArknightsGameData>`。
其中真實資源測試涵蓋兩項：
- 測試集 64 關上，引擎 F1 須比 v0.1 草稿高出 0.03 以上，且 home 吻合率不得較差（實測 0.466 對 0.394，home 0.625 對 0.609）。
- 六個主題在全盒與 60 人小盒兩種情況下，`tactics_all` 都要能建置，且沒有錯誤。

## 6. 尚未完成／需要實機

- **沒有任何實戰數據**：引擎的勝率未知，吻合度只是代理指標。
- GUI（AUTO-MAS）路線的 `asst.log` 轉 runs.jsonl 解析器，需要拿到實際 log 才能做。
- `MissionFailedFlag` / `MissionCompletedFlag` 的勝負判定，需要用實際 log 校驗。
- v0.5 已用 ArknightsGameData 補上費用、技能、路線、波次和敵人資料。模擬器沒有天賦、模組、收藏品和敵人技能，校準係數也是離線選定的，所以模擬只用於相對比較，必須用實機紀錄重新校準。
- v0.5 的戰前站位在模擬中的改善不一致（測試集變好、訓練集持平）；阻擋點吻合則穩定提升。是否有實效，以 A/B 結果為準。
- 局內接管（價值估計為漏怪 −25～−30%）需要三個先決條件：獨佔交接模式、敵人位置偵測、血量比例辨識。都沒做，是否投入由使用者決定。
