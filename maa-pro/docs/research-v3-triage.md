# Research-v3 問題分級（對 MAA v6.23.3 重新驗證）

由 `maapro triage --issues tools/data/research-v3.json --packs packs` 產生，完整逐筆結果見 `research-v3-triage.json`。每筆都重新讀取 v6.23.3 資源判定，不沿用研究包結論。

| 研究狀態 | 筆數 | 分級結果 |
|---|---|---|
| confirmed | 32 | harmless 30、intent_defect 2 |
| review | 9 | real_defect 9 |
| coverage | 223 | generic_fallback 216、native_dead_name 2、not_a_stage 3、native_present 2 |

分級依據：`real_defect` 執行期有代價（BattleHelper.cpp:516 拖放後仍登記格子已佔用）；`intent_defect` 無執行期代價但設定的戰術永不發生；`harmless` 無任何效果（RoguelikeBattleTaskPlugin.cpp:409-410 部署前即跳過黑名單格；部分組不存在時其餘組照常部署）。

## 一、32 項已確認問題 + 9 處地形

| 主題 | 關卡 | 位置 | 研究分類 | 分級 | 處理 |
|---|---|---|---|---|---|
| JieGarden | 去晦 | `/deploy_plan/9/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Mizuki | 大君遗脉 | `/deploy_plan/10/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Mizuki | 失控 | `/deploy_plan/8/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Mizuki | 失控 | `/deploy_plan/9/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Mizuki | 射手部队 | `/deploy_plan/6/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Mizuki | 射手部队 | `/deploy_plan/7/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Mizuki | 射手部队 | `/deploy_plan/8/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Mizuki | 狩猎场 | `/deploy_plan/8/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Mizuki | 纠错 | `/deploy_plan/8/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Mizuki | 订正 | `/deploy_plan/10/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Phantom | 似曾相识 | `/deploy_plan/5/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Phantom | 寒渊惜别 | `/deploy_plan/14/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Phantom | 隔岸观火 | `/deploy_plan/10/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Phantom | 隔岸观火 | `/deploy_plan/9/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Sami | 半吊子之旅 | `/deploy_plan/6/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Sami | 弄假成真 | `/deploy_plan/16/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Sami | 虫虫别回头 | `/deploy_plan/14/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Sami | 违和 | `/retreat_plan/0/condition` | bad_kill_window | **harmless** | 不出補丁（無害） |
| Sarkaz | 安全检查 | `/deploy_plan/2/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Sarkaz | 炉工志愿队 | `/deploy_plan/4/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Sarkaz | 见闻峰会 | `/deploy_plan/3/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Sarkaz | 见闻峰会 | `/deploy_plan/4/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Sarkaz | 见闻峰会 | `/deploy_plan/5/location` | blacklisted_deploy | **harmless** | 不出補丁（無害） |
| Mizuki | 好梦在何方 | `/deploy_plan/5/groups` | undefined_group | **intent_defect** | mizuki/G001(research_hypothesis) |
| Phantom | 观察 | `/deploy_plan/6/groups` | undefined_group | **intent_defect** | phantom/C001(research_hypothesis) |
| Sami | 呼吸 | `/deploy_plan/4/groups` | undefined_group | **harmless** | sami/G002(research_hypothesis) |
| Sami | 大地醒转 | `/deploy_plan/9/groups` | undefined_group | **harmless** | 不出補丁（無害） |
| Sami | 还之彼身 | `/deploy_plan/5/groups` | undefined_group | **harmless** | sami/G001(research_hypothesis) |
| Sarkaz | 卡兹瀑布 | `/deploy_plan/3/groups` | undefined_group | **harmless** | sarkaz/G001(research_hypothesis) |
| Sarkaz | 血脉之辩 | `/deploy_plan/5/groups` | undefined_group | **harmless** | sarkaz/G002(research_hypothesis) |
| Sarkaz | 血脉之辩 | `/deploy_plan/6/groups` | undefined_group | **harmless** | sarkaz/G002(research_hypothesis) |
| Sarkaz | 见闻峰会 | `/deploy_plan/1/groups` | undefined_group | **harmless** | sarkaz/G003(research_hypothesis) |
| JieGarden | 仁·义·武 | `/deploy_plan/7/location` | static_nonbuildable | **real_defect** | jiegarden/F001(static_verified) |
| Mizuki | 机械之灾 | `/deploy_plan/13/location` | static_nonbuildable | **real_defect** | mizuki/F001(static_verified) |
| Sami | 天途半道 | `/deploy_plan/4/location` | static_nonbuildable | **real_defect** | sami/F001(static_verified) |
| Sami | 混乱的表象 | `/deploy_plan/15/location` | static_nonbuildable | **real_defect** | sami/F002(static_verified) |
| Sarkaz | 卫士不语功 | `/deploy_plan/3/location` | static_nonbuildable | **real_defect** | sarkaz/T001(map_heuristic) |
| Sarkaz | 卫士不语功 | `/deploy_plan/4/location` | static_nonbuildable | **real_defect** | sarkaz/T001(map_heuristic) |
| Sarkaz | 奉献 | `/deploy_plan/3/location` | static_nonbuildable | **real_defect** | sarkaz/T002(map_heuristic) |
| Sarkaz | 奉献 | `/deploy_plan/4/location` | static_nonbuildable | **real_defect** | sarkaz/T002(map_heuristic) |
| Sarkaz | 有序清场 | `/deploy_plan/5/location` | static_nonbuildable | **real_defect** | sarkaz/F001(static_verified) |

## 二、223 筆覆蓋項目

| 主題 | generic_fallback（有地圖無作業，走通用邏輯） | native_present | native_dead_name | not_a_stage |
|---|---|---|---|---|
| Phantom | 4 | 1 | 0 | 0 |
| Mizuki | 12 | 0 | 0 | 0 |
| Sami | 14 | 0 | 0 | 0 |
| Sarkaz | 47 | 1 | 1 | 0 |
| JieGarden | 62 | 0 | 1 | 3 |
| BlackFlow | 77 | 0 | 0 | 0 |

- **native_dead_name（真缺陷，2 筆）**：官方作業 stage_name 寫錯字，MaaCore 只接受地圖資料中的關卡名，作業從未被使用：往事喑哑 ← roguelike/JieGarden/autopilot/往事暗哑.json（jiegarden/A001(upstream_native)）；盲盒商场 ← roguelike/Sarkaz/autopilot/盲盒广场.json（sarkaz/A001(upstream_native)）。
- **native_present（2 筆）**：v6.23.3 已有作業，研究包快照漏收或名稱需正規化：Phantom 骑士对决；Sarkaz 紧急授课(羯磨)。
- **not_a_stage（3 筆）**：解析殘片（`单座`、`/`、`二座`）。
- **generic_fallback（216 筆，去重後 203 張地圖）**：界園 BOSS 的單座／二座等階段名指向同一張地圖。依研究包指示，不以缺失清單自動複製別關模板；傀影 4 筆由既有草稿 D001–D004 處理（候選）。

## 三、研究包未列出、本工具另外發現

- 傀影 大盗当头 [8,2]、寒渊惜别 [2,6]（不可部署）與寒渊惜别 [5,3]、感化 [9,4]（醫療放近戰格）：v0.1 F001–F003（static_verified）。
- 薩卡茲 卫士不语功／奉献 `[9,3]`：只列高台/醫療組卻是地面格（位置類型不符，同屬 real_defect），併入 T001/T002。
- 界園 夕娥忆：3 條位置類型不符，地圖含動態地塊（dygm），無法靜態判定，只報告。
- 薩卡茲 血脉之辨：與 血脉之辩 同一張圖的另一份作業，stage_name 不是地圖名，永遠不用；現行版本是 血脉之辩，無害。
- **跨主題遮蔽**：`RoguelikeCopilotConfig` 以 stage_name 全域覆蓋，黑流 `暗箭难防.json`（黑流沒有這張圖）覆蓋了界園同名作業；兩份只差兩個界園不存在的組，影響輕微，列警告。
- 薩米 违和 `retreat_plan` [3,6]：窗口 [5,2] 永不成立，且 [3,6] 是禁區格、沒有任何部署，撤退對象不存在 → harmless。
