# MAA Pro shadow advisor patch for MaaCore（測試版專用）

- 基準：官方 MaaAssistantArknights **v6.23.3**（commit `2ad2c02`），授權 AGPL-3.0（patch 同授權）。
- 檔案：`patches/0001-maapro-shadow-advisor.patch`（6 個既有檔案、3 個新檔）、`apply_patch.py`（版本檢查／套用／撤銷）。
- **只建在另外 clone 的原始碼上，產出的 MaaCore.dll 只放進獨立的測試用 MAA 資料夾。** 正式 MAA、AUTO-MAS 一律不動。
- Shadow 模式：MaaCore 永遠是唯一控制者；patch 只**寫出**事件，不讀取任何回覆，沒有任何從顧問回到遊戲的路徑。

## 1. 三層開關（任何一層關閉 = 官方行為）

| 層 | 開關 | 關閉時 |
|---|---|---|
| 編譯 | `-DWITH_MAAPRO_ADVISOR=ON`（預設 OFF） | 所有修改都在 `#ifdef ASST_WITH_MAAPRO_ADVISOR` 內，編出的程式與官方相同（已在 Linux 驗證 OFF 建置不含任何 MaaPro 符號） |
| 執行 | 環境變數 `MAAPRO_ADVISOR_PORT` | 未設定 → 不建立連線、不開執行緒、不寫檔 |
| 主題 | `MAAPRO_ADVISOR_THEMES`（預設 `Phantom`；`*`＝全部） | 其他主題不送事件 |

回滾：把測試資料夾的 `MaaCore.dll` 換回官方檔，或取消 `MAAPRO_ADVISOR_PORT`；原始碼用 `python maacore/apply_patch.py <src> --revert`。

## 2. 掛鉤點（對照 v6.23.3 原始碼）

| 位置 | 內容 |
|---|---|
| `BattleHelper.h` | `protected virtual on_battle_action(kind, role, name, loc, direction, ok)`，預設空函式 |
| `BattleHelper::deploy_oper` | 找不到幹員／格子 → `ok=false`；`register_deployed_oper` 之後 → `ok=true`（MaaCore 本身就是樂觀登記，`ok` 只代表「已送出輸入」） |
| `BattleHelper::retreat_oper(Point,bool)` | 點擊前從 `m_used_tiles` 取名字，成功／失敗都回報（`retreat_oper(name)`、自動撤退、8 分鐘全近戰撤退都經過這裡） |
| `BattleHelper::use_skill(Point,int)` | 回報是否送出（`use_all_ready_skill`、`check_and_use_skill` 都經過這裡） |
| `RoguelikeBattleTaskPlugin::_run` | `speed_up()` 之後 `shadow_begin()`；迴圈結束、`RoguelikeCombatEnd` 回調之前 `shadow_end(reason)` |
| `RoguelikeBattleTaskPlugin::do_once` | `update_kills` 之後、`do_best_deploy` 之前 `shadow_frame(image)`：快照就是原生這一輪決策時看到的資料 |
| 新檔 `Task/Roguelike/MaaPro/AdvisorShadow.{h,cpp}` | 非阻塞傳輸（見 §4） |
| 新檔 `Task/Roguelike/MaaPro/RoguelikeBattleShadow.cpp` | 事件內容 |

為什麼不放在 `BattleProcessTask`（一般作業）：本階段只整合傀影；`BattleHelper` 的掛鉤是共用的，之後主線／活動／EX／突襲只要在 `BattleProcessTask` 覆寫同一個 `on_battle_action` 並加上 begin/frame/end 即可，事件格式不變（`game_mode` 欄位區分）。

## 3. 事件（JSON Lines，UTF-8，MaaCore → 127.0.0.1:`MAAPRO_ADVISOR_PORT`）

```json
{"type":"battle_begin","v":1,"mode":"shadow","battle_id":"1765600000000-1","maa_version":"v6.23.3","patch":"maapro-shadow-0.6.1","base":"v6.23.3","game_mode":"roguelike","theme":"Phantom","difficulty":0,"stage":"驯兽小屋","level_id":"obt/roguelike/ro1/level_rogue1_1-1","width":9,"height":6,"elites":[{"name":"山","elite":2}]}
{"type":"frame","battle_id":"…","frame":17,"t_ms":8350,"cost":14,"kills":3,"total_kills":20,"speedup":true,"cards":[{"name":"山","role":"Warrior","cost":17,"available":false,"cooling":false,"index":0}],"battlefield":[{"name":"能天使","role":"Sniper","x":3,"y":1}],"dropped":0,"image":"C:/…/maapro_frames/frame_004.jpg"}
{"type":"native_action","battle_id":"…","action_id":5,"frame":17,"t_ms":8420,"kind":"deploy","name":"山","role":"Warrior","x":4,"y":2,"direction":"left","issued":true,"kills":3,"cost":14}
{"type":"battle_end","battle_id":"…","reason":"end","frames":240,"kills":20,"total_kills":20,"dropped":0}
```

- `battle_id`：epoch 毫秒＋序號，每場唯一；`action_id`：程序內遞增，唯一；`frame`：每場從 1 遞增。
- `cards[].available` 是 MaaCore 的「**現在買得起**」，不是「卡在手上」；`cooling` 才是冷卻。
- `battlefield` 是 MaaCore 的 `m_battlefield_opers`（樂觀登記，不等於遊戲畫面），確認要看後續幀的卡片是否消失。
- `native_action.frame` 是動作前最後送出的幀；技能與自動撤退在 `do_once` 開頭執行，所以比該幀的快照早。
- `reason`：`end`／`timeout`（8 分鐘撤退後結束）／`stopped`（使用者停止）。
- `image` 只有開啟截圖環時才有，見下。

## 4. 故障隔離與資源上限

| 情況 | 行為 |
|---|---|
| 顧問沒開／當掉 | 連線失敗 → 該批事件丟棄並累計 `dropped`，2 秒後才重試；戰鬥照常 |
| 顧問太慢 | 佇列上限 256 行，滿了丟最舊的；socket 寫不進去就丟該行（部分寫出的行最多再等 20 ms，否則斷線重連） |
| 戰鬥執行緒 | 只做 `post()`（加鎖 push 一個字串）與 `offer_frame()`（最多 clone 一張圖）；連線、送出、JPEG 編碼全在背景執行緒 |
| 只連 127.0.0.1 | 程式碼寫死，其他位址拒絕 |
| 截圖 | 預設關閉。`MAAPRO_ADVISOR_FRAMES=N`（≤120）開啟循環覆寫 `frame_000..N-1.jpg`，`MAAPRO_ADVISOR_FRAME_INTERVAL` 秒一張（≥0.2，預設 2），前一張沒寫完就跳過；720p q80 約 100–150 KB/張 → 上限約 18 MB |
| 結束 | 解構時背景執行緒最多 50 ms 內結束 |

環境變數：`MAAPRO_ADVISOR_PORT`（必填，1–65535）、`MAAPRO_ADVISOR_THEMES`、`MAAPRO_ADVISOR_FRAMES`、`MAAPRO_ADVISOR_FRAME_DIR`（預設系統暫存資料夾 `maapro_frames`）、`MAAPRO_ADVISOR_FRAME_INTERVAL`。

## 5. Windows 本機建置（未在本環境執行；步驟依 v6.23.3 的 CMakePresets 與 CI）

需求：Windows 10/11 x64、Visual Studio 2026（「使用 C++ 的桌面開發」，含 MSVC v145 與 Windows SDK；preset `windows-x64` 使用 `Visual Studio 18 2026` 產生器）、CMake ≥ 4.0（presets v10）、Git、Python ≥ 3.10。約 10 GB 磁碟。

```powershell
git clone --branch v6.23.3 --recurse-submodules https://github.com/MaaAssistantArknights/MaaAssistantArknights.git D:\src\maa-shadow
```

```powershell
python D:\path\to\exile-reader\maa-pro\maacore\apply_patch.py D:\src\maa-shadow
```

```powershell
cd D:\src\maa-shadow; python tools\maadeps-download.py x64-windows
```

```powershell
cmake --preset windows-x64 -DWITH_MAAPRO_ADVISOR=ON -DBUILD_WPF_GUI=OFF -DMAA_HASH_VERSION=v6.23.3
```

```powershell
cmake --build build --config Release --target MaaCore
```

`MAA_HASH_VERSION` 不設時，自行建置的版本字串是 `DEBUG_VERSION`（`src/MaaUtils/cmake/version.cmake`），事件的 `maa_version` 也會是它。

產物：`build\bin\Release\MaaCore.dll`（或 `build\Release\`，依產生器）。`maadeps-download.py` 若因 GitHub API 限流失敗，可到 MaaDeps release 頁下載 `MaaDeps-x64-windows.tar.xz` 解壓到 `src\MaaUtils\MaaDeps`。

部署到**獨立的測試資料夾**（不要覆蓋正式 MAA）：

1. 把同版本 v6.23.3 的 MAA 完整複製一份（例如 `D:\MAA-shadow`），或解壓官方 v6.23.3 發行包到新資料夾；確認 AUTO-MAS 沒有指向這個資料夾。
2. 備份 `D:\MAA-shadow\MaaCore.dll` → `MaaCore.dll.official`，再放入剛編譯的 `MaaCore.dll`。
3. 先開顧問：

   ```powershell
   python -m maapro.battle shadow --port 37651 --log-dir D:\maapro-shadow-log --gamedata D:\ArknightsGameData --maa D:\MAA-shadow --capture
   ```

4. 在同一個 PowerShell 視窗設定環境變數並啟動測試版 MAA（環境變數只影響這個程序）：

   ```powershell
   $env:MAAPRO_ADVISOR_PORT="37651"; $env:MAAPRO_ADVISOR_FRAMES="30"; & D:\MAA-shadow\MAA.exe
   ```

5. 跑傀影肉鴿。戰鬥完全由 MaaCore 執行；顧問視窗關掉、當掉都不影響。
6. 回滾：關閉測試版 MAA，把 `MaaCore.dll.official` 改回 `MaaCore.dll`，或不設 `MAAPRO_ADVISOR_PORT`。

**注意**：測試版與正式 MAA 不可同時連同一台模擬器（禁止雙控制器）。

## 6. Linux 建置（本環境已驗證）

```bash
git clone --branch v6.23.3 https://github.com/MaaAssistantArknights/MaaAssistantArknights.git maa && cd maa && git submodule update --init src/MaaUtils
```

```bash
python3 ../maa-pro/maacore/apply_patch.py . && python3 tools/maadeps-download.py x64-linux
```

```bash
cmake --preset linux-x64 -B build-adv -DBUILD_WPF_GUI=OFF -DWITH_MAAPRO_ADVISOR=ON -DMAA_HASH_VERSION=v6.23.3 && cmake --build build-adv --config Release --target MaaCore
```

## 7. 傳輸層測試程式（`harness/`）

`harness/shadow_smoke.cpp` 連結 ON 建置的 `AdvisorShadow.cpp.o` 與 opencv；`harness/drive.py <執行檔> <暫存資料夾>` 跑「顧問未開／不讀／正常」三種情況，輸出丟棄數與 `post()` 最慢時間。編譯指令以 `ninja -t commands <AdvisorShadow.cpp.o>` 取得的參數為準（同一套工具鏈、`-flto=thin`）。結果見 `docs/V0.6.1.md` §3.3。
