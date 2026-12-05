# POE1 桌面小精靈（桌寵）— 第三輪：原版小克動畫移植

Windows 桌面小精靈：永遠置頂、透明背景、可拖曳。在遊戲裡對裝備按 **Ctrl+C**，自動讀剪貼簿、拆詞綴、查價；另有獨立的「幫我買」分頁。

## 怎麼開啟測試

1. 雙擊 **`啟動桌寵.bat`**（第一次執行會用 Windows 內建的 C# 編譯器現場編出 `bin\PoePet.exe`，不需安裝任何東西；動畫素材在 `data\pet\`。**倉庫不再附 Linux 編的 exe**，因為它在 Windows 上沒驗證過）。**解壓即用版**：執行 `package.bat`（或下載 GitHub Actions 的 `PoePet-windows-test-build`），得到 `PoePet.exe + pet\ + Start-PoePet.bat + Diagnose-PoePet.bat`。**啟動沒反應請先雙擊 `Diagnose-PoePet.bat`**（視窗不會自動關閉），並看 `%APPDATA%\PoePet\startup.log`。
2. 螢幕右下角出現原版橘髮女僕小克（Android 1.29.12 的 orange-maid，29 個動作），系統匣也有圖示（右鍵可離開）。**拖曳**移動（懸空→落地）、**點一下** = Q 彈＋頭頂圈圈選單（編年史／查價／幫我買／動作／機體／設定／離開）與聊天小長條，再點一次收起。閒置會做待機小動作，10 分鐘後睡著，碰一下就醒。動畫預覽見 `docs/preview/`。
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

- **查價**：Ctrl+C 後自動拆出 基底／稀有度／物品等級／插槽／固有／工藝／破裂／一般詞綴（以 `--------` 分段，需求、屬性、插槽、傳奇故事文字不會當詞綴），列出勾選清單與可改的上下限，向官方市集查價。台服／國際服於面板右上切換（**每個分頁各自記住自己的伺服器**）。
- **非裝備內容安靜忽略**：一般文字、網址、空白、寶石／通貨／地圖等一律不彈窗、不查價、不呼叫任何 AI。
- **自動勾選（嚴格）**：只有 T1～T2 原生詞綴、高階（T1～T2）工藝詞綴、破裂詞綴、勢力詞綴會勾；低階、階級未知、待確認一律不勾。
- **階級來源**：進階複製（Ctrl+Alt+C）用標頭的 T；一般複製則由資料庫依「基底＋物品等級＋數值範圍」反推（標「推算」）。同一數值可能跨階級、基底未收錄、數值範圍外 → 標「階級待確認」，不猜、不勾。
- **幫我買**（獨立分頁，狀態、輸入框、伺服器都與查價分開）：白話需求送到雲端後端轉成官方市集搜尋並開啟網頁，支援傳奇變體（魔血穢生）。預設 `noAI=true`，不動用後端的付費 AI（設定頁可自行開啟）。
- **連線安全**：只連 `teach-room.asd8534140.workers.dev`（認證只送這裡）與官方市集（`pathofexile.tw`／`www.pathofexile.com`）；不跟隨轉址；連線碼用 Windows DPAPI 加密保存；程式與倉庫內沒有任何金鑰。
- **不搶焦點**：小精靈與面板都是「不可啟用」視窗；只有你用滑鼠點進輸入框時才暫時允許輸入。

## 重要說明

- 階級資料來自 Path of Building（與既有專案文件同一上游），遊戲改版後可能與實際有落差；**標「推算」的階級請當參考**。重新產生資料：`python3 tools/build_affix_data.py`。
- **雲端連線碼**：「幫我買」需要你自己的 `ROOM_TOKEN`，請到「設定」分頁填入。
- 無法自動驗證的遊戲焦點問題見 `MANUAL-TEST.md`（**待人工實測**）。

## 自動編譯與測試

- `build.bat`：用 Windows 內建 csc 編譯（資料表內嵌為資源）。`tests\run-tests.bat`：回歸測試（模擬資料，不呼叫真實 API）。`python3 tools/scan_secrets.py`：金鑰掃描。
- GitHub Actions：`.github/workflows/desktop-pet.yml`（windows-latest；只編譯與測試，不用 secrets）。

## 開發

- 技術：C# + WinForms，只用 Windows 內建的 .NET Framework 4（C# 5 語法，可被內建 `csc.exe` 編譯）。
- 重新編譯：`build.bat`（見上）。
- 解析核心測試（需 mono）：`mcs -out:tests/tests.exe -r:System.Web.Extensions.dll -r:System.Security.dll -r:System.Windows.Forms.dll -r:System.Drawing.dll tests/ParserTests.cs src/{ItemParser,StatDb,Settings,Http,TradeClient}.cs && mono tests/tests.exe`
- 原始碼：`src/Affix.cs`（階級反推）、`CopyGate.cs`（去重／防呆）、`src/ItemParser.cs`（分段解析）、`StatDb.cs`（官方詞綴對照）、`TradeClient.cs`（查價）、`BuyClient.cs`（雲端後端）、`PanelForm.cs`／`SpriteForm.cs`（介面）。
