# 策略包格式

```
strategies/<主題>/
  pack.json          名稱、版本、主題、相容範圍、設定檔
  patches/*.json     補丁（一檔一個）
  stages/*.json      新關卡作業（MAA autopilot 原生格式），由補丁的 create_from 引用
```

## pack.json

```json
{
  "name": "maapro-phantom", "version": "0.1.0", "theme": "Phantom",
  "compat": {"maa_core": ">=6.23.3,<6.24.0", "resource_last_updated_min": "2026-12-02 07:13:25.000"},
  "profiles": {"baseline": {"patches": []}, "fixes": {"patches": ["F001"]}}
}
```

- `maa_core`：由 `--ctx maa_core=x.y.z` 提供才會核對。不提供時只發出警告，因為檔案裡讀不到 MAA 本體版本。
- `ensure` 以策略包**內容雜湊**判斷是否需要重新套用，不依賴版本號。即使版本號沒改，內容一變就會重新套用。

## 補丁

```json
{
  "id": "F001", "version": 1,
  "target": "autopilot | recruitment | shopping | encounter",
  "stage": "關卡名（autopilot 必填）",
  "status": "promoted | candidate", "kind": "defect_fix | behavior_change | new_stage_draft", "risk": "low | medium | high",
  "rationale": "為什麼改", "evidence": ["審計結果、檔案路徑、A/B 結果"],
  "applies_to": {"difficulty": [15], "squad": ["指挥分队"]},
  "requires": {"base_sha256": "官方檔雜湊"}, "on_base_change": "try | fail",
  "create_from": "stages/xxx.json", "on_official_exists": "skip | override",
  "ops": []
}
```

v0.3（`pack.json` 設 `"schema": 2`，見 `../docs/V0.3.md`）另外要求：每個補丁填 `evidence_level`（`static_verified` / `in_game_validated` 為實證，其餘為理論候選）；每個設定檔填 `deployable`，可部署設定檔只能含實證補丁。任一 op 可加 `"optional": true`：目標不存在時略過（警告 `op_skipped`），不讓建置失敗。

| target | ops |
|---|---|
| recruitment | `set_oper {group, oper, fields}`、`add_oper {group, oper, before/after}`、`remove_oper`、`move_oper {group, oper, before/after}`、`add_group {group, before/after}`、`set_team_complete {conditions}` |
| shopping | `set_item {name, fields}`、`move_item {name, before/after}`、`add_item {item, before/after}`、`remove_item {name}` |
| encounter | `set_event {name, fields}`（`file` 指定 default / deposit） |
| autopilot | `replace_group {from, to}`、`remove_entry {match, all?}`、`set_entry {match, fields}`、`insert_entry {entry, before?}`、`set_field {fields}` |

- `match` 可用 `location`、`groups`（完全相同）、`groups_contains`。命中多條時必須設 `all: true`。
- `fields` 裡值為 `null` 表示刪除該欄位。
- 所有定位都用名稱或座標，不用陣列索引。目標不存在時整次建置失敗，不會半套用。

## 升級規則

1. `defect_fix` 只能刪除審計判定為「必然失敗」的條目（`unbuildable` / `position_mismatch`），整合測試會強制檢查。
2. `behavior_change` / `new_stage_draft` 先放 `trial`，通過 `maapro compare` 判定 `promote` 才能移進預設設定檔。
3. 每次升級在補丁的 `evidence` 記錄 A/B 結果（局數、通關率、p 值）。
