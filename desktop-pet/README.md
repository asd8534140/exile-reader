# POE1 桌面小精靈（桌寵）— 第一版

Windows 桌面小精靈：永遠置頂、透明背景、可拖曳。在遊戲裡對裝備按 **Ctrl+C**，自動讀剪貼簿、拆詞綴、查價；另有獨立的「幫我買」分頁。

## 怎麼開啟測試

1. 雙擊 **`啟動桌寵.bat`**（已附預先編好的 `bin\PoePet.exe`；若檔案不見，會自動用 Windows 內建編譯器重編，不需安裝任何東西）。
2. 螢幕右下角出現小精靈，系統匣也有圖示（右鍵可離開）。拖曳可移動，**點一下**展開面板。
3. 不開遊戲也能測：複製下面任一段文字，小精靈會變驚嘆號並展開面板。

```
Item Class: Rings
Rarity: Rare
Doom Whorl
Amethyst Ring
--------
Item Level: 84
--------
{ Prefix Modifier "Hale" (Tier: 1) — Life }
+97(90-100) to maximum Life
{ Suffix Modifier "of the Whelpling" (Tier: 4) — Cold Resistance }
+30(30-35)% to Cold Resistance (fractured)
```

遊戲請用「視窗化」或「無邊框全螢幕」，獨佔全螢幕無法被疊加。

## 功能

- **查價**：Ctrl+C 後自動拆出 基底／稀有度／物品等級／插槽／固有／工藝／破裂／一般詞綴，列出勾選清單與可改的上下限，向官方市集查價（顯示最低價、中位數、前 10 筆），小精靈下方標籤顯示最低價。台服／國際服於面板右上切換；物品語言與伺服器不符時自動切換。
- **自動勾選**：破裂詞綴、勢力詞綴（含古神）、高階數原生詞綴（預設 T1～T2，可在設定調整）、工藝詞綴預設打勾；其他不勾。
- **幫我買**（獨立分頁，與查價無關）：輸入「生命80 混抗20 紫晶戒指」，送到雲端後端 `teach-room.asd8534140.workers.dev` 轉成官方市集搜尋並自動開啟網頁。
- 詞綴庫使用官方交易站的 `/api/trade/data/stats`（與現有專案相同的 `explicit.stat_…` ID），快取 3 天。

## 重要說明

- **階級（T）只有進階複製才有**。遊戲的一般 Ctrl+C 不含階級，此時只能自動勾破裂／工藝／勢力；想自動勾高 T，請用 **Ctrl+Alt+C**（進階複製）。
- **雲端連線碼**：「幫我買」需要你自己的 `ROOM_TOKEN`，請到「設定」分頁填入。它只存在你的電腦（Windows DPAPI 加密），程式碼與倉庫內沒有任何金鑰。
- 效能：剪貼簿用系統事件監聽（不輪詢），閒置時 CPU 0%、記憶體約 20–30 MB。

## 開發

- 技術：C# + WinForms，只用 Windows 內建的 .NET Framework 4（C# 5 語法，可被內建 `csc.exe` 編譯）。
- 重新編譯：`build.bat`。
- 解析核心測試（需 mono）：`mcs -out:tests/tests.exe -r:System.Web.Extensions.dll -r:System.Security.dll -r:System.Windows.Forms.dll -r:System.Drawing.dll tests/ParserTests.cs src/{ItemParser,StatDb,Settings,Http,TradeClient}.cs && mono tests/tests.exe`
- 原始碼：`src/ItemParser.cs`（分段解析）、`StatDb.cs`（官方詞綴對照）、`TradeClient.cs`（查價）、`BuyClient.cs`（雲端後端）、`PanelForm.cs`／`SpriteForm.cs`（介面）。
