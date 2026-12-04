package tw.poepocket.reader;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.JSONObject;

/**
 * 離線檢查（不連網、不花 API）：
 * 1. PoB 筆記純翻譯的工具：顏色碼記號來回、AI 亂加的記號與開場白清掉、分段、專有名詞對照表、存檔讀檔、只翻譯不加料的規定。
 * 2. 截圖查價「上次結果」存檔：存下 → 重建（同一套核心，不再問 AI）→ 勾選、數值、開關都跟存之前一樣，查詢內容一字不差。
 * 用法：StateMemoryCheck <assets/appraiser/data/poe1/> <assets/remote/trade-stats.tsv.gz> <assets/itemdb/shot-tiers.tsv.gz> <screenshot-mock 題目資料夾>
 */
public final class StateMemoryCheck {
    private static int failed, passed;

    private static void check(boolean ok, String name) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) throws Exception {
        notes();
        listings();
        buyNumbers();
        buyOptions();
        shots(args[0], args[1], args[2], args[3]);
        System.out.println(failed == 0 ? "StateMemoryCheck OK（" + passed + " 項）" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }

    private static void notes() throws Exception {
        String notes = "^xFF7F00Leveling^7\nUse Righteous Fire with ^2Elemental Focus^7 and Burning Damage.\n\n- Get Divine Flesh\n- Cap resistances";
        String plain = PobNotesTranslator.clean("\n" + notes + "  \r\n\n");
        check(plain.equals("Leveling\nUse Righteous Fire with Elemental Focus and Burning Damage.\n\n- Get Divine Flesh\n- Cap resistances"),
            "送出前清掉行內顏色碼、保留換行與空行：" + plain);
        check(PobNotesTranslator.cleanReply("```\n譯文\n```").equals("譯文"), "去掉 ``` 外框");
        check(PobNotesTranslator.cleanReply("以下是翻譯：\n練功").equals("練功"), "去掉「以下是翻譯：」開頭");
        check(PobNotesTranslator.cleanReply("<<<\n練功\n>>>").equals("練功"), "去掉 <<< >>>");
        check(PobNotesTranslator.cleanReply("使用正義之火：最強").equals("使用正義之火：最強"), "正文裡的冒號不會被當成開頭刪掉");

        StringBuilder longNotes = new StringBuilder();
        for (int i = 0; i < 130; i++) longNotes.append(i % 10 == 9 ? "" : "Line " + i + " use Righteous Fire").append(i < 129 ? "\n" : "");
        List<String> parts = PobNotesTranslator.batches(longNotes.toString());
        boolean sized = true;
        for (int i = 0; i < parts.size(); i++) {
            int n = parts.get(i).split("\n", -1).length;
            sized &= n <= PobNotesTranslator.BATCH_MAX && (i == parts.size() - 1 || n >= PobNotesTranslator.BATCH_MIN);
        }
        check(parts.size() == 5 && sized && String.join("\n", parts).equals(longNotes.toString()),
            "長筆記按行切成每批 25～30 行（" + parts.size() + " 批），照順序接回和原文相同");
        check(PobNotesTranslator.batches("short").size() == 1, "短筆記一批");
        StringBuilder wide = new StringBuilder();
        for (int i = 0; i < 10; i++) wide.append("x".repeat(900)).append("\n");
        for (String part : PobNotesTranslator.batches(wide.toString())) check(part.length() <= PobNotesTranslator.BATCH_CHARS, "極長的行也不會一批塞太多字");
        String src = "Use Righteous Fire with Elemental Focus.\nGet Divine Flesh early.\nCap your resistances first.\nThen buy a good chest armour.";
        check(PobNotesTranslator.untranslated(src, src) && PobNotesTranslator.untranslated(src, "")
            && PobNotesTranslator.untranslated(src, "使用正義之火搭配元素集中。"), "殘留大量英文或漏掉好幾行 → 要重翻");
        check(!PobNotesTranslator.untranslated(src, "使用正義之火搭配元素集中。\n早點拿神聖血肉。\n先把抗性補滿。\n然後買一件好胸甲。"), "完整翻好的不重翻");
        check(PobNotesTranslator.retryPrompt("a", new java.util.ArrayList<>(), 0, 1).contains("漏翻"), "重翻時加強提醒");

        Map<String, String> dict = new HashMap<>();
        dict.put("Righteous Fire", "正義之火");
        dict.put("Elemental Focus", "元素集中");
        dict.put("Divine Flesh", "神聖血肉");
        List<String[]> g = PobNotesTranslator.glossary(PobCode.plainNotes(notes), dict::get, 80);
        Set<String> got = new HashSet<>();
        for (String[] x : g) got.add(x[0] + "=" + x[1]);
        check(got.contains("Righteous Fire=正義之火") && got.contains("Elemental Focus=元素集中") && got.contains("Divine Flesh=神聖血肉") && g.size() == 3,
            "對照表只放筆記裡出現的名稱：" + got);
        String prompt = PobNotesTranslator.prompt("Leveling\nUse RF", g, 1, 3);
        check(prompt.contains("Righteous Fire = 正義之火") && prompt.contains("只輸出譯文") && prompt.contains("共 2 行") && prompt.contains("第 2／3 批")
            && prompt.contains("不可跳過") && prompt.length() < 4000, "給 AI 的題目：對照表、行數、第幾批、不可跳過：" + prompt);
        String rules = PobNotesTranslator.system();
        check(rules.contains("逐行") && rules.contains("不可跳過") && rules.contains("只輸出譯文") && rules.contains("不要開場白") && rules.contains("不要總結") && rules.contains("建議") && rules.contains("台服"),
            "規定：只直譯、不加建議、不開場白、不總結、專有名詞用台服名稱");

        check(PobNotesTranslator.english(notes) && !PobNotesTranslator.english("練功用正義之火，抗性要滿。Use RF."), "英文筆記才提供翻譯");
        File dir = Files.createTempDirectory("pobnotes").toFile();
        check(PobNotesTranslator.load(dir, notes) == null, "沒翻過 → 沒有存檔");
        PobNotesTranslator.save(dir, notes, "^xFF7F00練功", "Gemini");
        String[] saved = PobNotesTranslator.load(dir, notes);
        check(saved != null && saved[0].equals("^xFF7F00練功") && saved[1].equals("Gemini"), "翻好存起來，下次直接讀（同一份只翻一次）");
        check(PobNotesTranslator.load(dir, notes + " ") == null, "筆記內容不同 → 不會拿錯翻譯");
        Files.write(new File(dir, PobNotesTranslator.hash(notes) + ".json").toPath(), "{壞掉".getBytes(StandardCharsets.UTF_8));
        check(PobNotesTranslator.load(dir, notes) == null, "存檔壞掉 → 當作沒翻過，不閃退");
        Files.write(new File(dir, PobNotesTranslator.hash(notes) + ".json").toPath(), "{\"zh\":\"舊版漏翻\",\"by\":\"Gemini\"}".getBytes(StandardCharsets.UTF_8));
        check(PobNotesTranslator.load(dir, notes) == null, "舊版（可能漏翻）的存檔不再沿用");
        PobNotesTranslator.save(dir, notes, "練功", "Gemini");
        PobNotesTranslator.forget(dir, notes);
        check(PobNotesTranslator.load(dir, notes) == null, "按「重翻」會先清掉這份的舊翻譯");
    }

    private static void buyOptions() throws Exception {
        TradeFinder.Plan plan = new TradeFinder.Plan();
        plan.category = "armour.chest";
        plan.categoryLabel = "胸甲";
        TradeFinder.Condition life = new TradeFinder.Condition("explicit.stat_3299347043", "+# 最大生命");
        life.min = 90;
        plan.conditions.add(life);
        org.json.JSONObject type = TradeFinder.request(plan, "tw").getJSONObject("query").getJSONObject("filters").getJSONObject("type_filters").getJSONObject("filters");
        check(type.getJSONObject("rarity").getString("option").equals("nonunique") && TradeFinder.corruptedChoice(plan) == 0, "原文沒提：稀有度不限（部位搜尋照舊非傳奇）、汙染不限");
        TradeFinder.setRarity(plan, "nonunique");
        check("非傳奇".equals(plan.rarityLabel), "下拉選「非傳奇」");
        TradeFinder.setRarity(plan, "rare");
        TradeFinder.setCorrupted(plan, 1);
        plan.links = 6;
        for (String realm : new String[]{"tw", "intl"}) {
            org.json.JSONObject filters = TradeFinder.request(plan, realm).getJSONObject("query").getJSONObject("filters");
            check(filters.getJSONObject("type_filters").getJSONObject("filters").getJSONObject("rarity").getString("option").equals("rare")
                && filters.getJSONObject("misc_filters").getJSONObject("filters").getJSONObject("corrupted").getString("option").equals("false")
                && filters.getJSONObject("socket_filters").getJSONObject("filters").getJSONObject("links").getInt("min") == 6
                && TradeFinder.request(plan, realm).toString().contains("\"min\":90"),
                realm + "：稀有、未汙染、6 連與手填數字都帶進交易站搜尋");
        }
        TradeFinder.setCorrupted(plan, 2);
        check(Boolean.TRUE.equals(plan.corrupted) && TradeFinder.corruptedChoice(plan) == 2, "已汙染");
        TradeFinder.setCorrupted(plan, 0);
        TradeFinder.setRarity(plan, null);
        check(plan.corrupted == null && plan.rarity == null && plan.rarityLabel == null, "改回不限");
    }

    private static void buyNumbers() {
        TradeFinder.Condition flask = new TradeFinder.Condition("explicit.stat_2388347909", "最左邊 # 的魔法功能藥劑持續套用它的藥劑效果至你身上");
        check(TradeFinder.numeric(flask) && flask.describe().contains("不限數值"), "「最左邊 N 的魔法功能藥劑…」有數值格，空白＝不限數值");
        flask.min = TradeFinder.parseBound("2");
        check(flask.describe().endsWith("≥ 2") && flask.describe().contains("最左邊 N"), "填下限 2 → 查 ≥ 2：" + flask.describe());
        flask.max = TradeFinder.parseBound("2");
        check(flask.describe().endsWith("2～2"), "下限上限都填 2 → 指定值");
        flask.min = TradeFinder.parseBound(""); flask.max = TradeFinder.parseBound(" ");
        check(flask.min == null && flask.max == null && flask.describe().contains("不限數值"), "清空 → 回到不限數值");
        check(TradeFinder.parseBound("+30") == 30 && TradeFinder.parseBound("-5") == -5 && TradeFinder.parseBound("-") == null && TradeFinder.parseBound("abc") == null, "＋號、負數、亂打都不閃退");
        TradeFinder.Condition fixed = new TradeFinder.Condition("explicit.stat_1", "你的血量為 1");
        TradeFinder.Condition not = new TradeFinder.Condition("explicit.stat_2", "+# 最大生命");
        not.not = true;
        check(!TradeFinder.numeric(fixed) && !TradeFinder.numeric(not), "沒有 N 的固定詞、「排除」條件不出現數值格");
    }

    private static void listings() throws Exception {
        check(ShotListing.relative("3 hr. ago").equals("3 小時前") && ShotListing.relative("12 min. ago").equals("12 分鐘前")
            && ShotListing.relative("2 days ago").equals("2 天前") && ShotListing.relative("1 mo. ago").equals("1 個月前"), "上架時間英文換中文");
        check(ShotListing.relative("3 小時前").equals("3 小時前") && ShotListing.relative("").equals("時間不明"), "已經是中文的照用、沒有時間不閃退");
        JSONObject row = new JSONObject().put("amount", 12.5).put("currency", "chaos").put("relative", "5 min. ago").put("status", "online")
            .put("ign", "MyChar").put("itemLevel", "84").put("corrupted", true).put("keys", new org.json.JSONArray().put("+80 to maximum Life").put("20% increased Spell Damage"));
        String[] t = ShotListing.lines(row, 0);
        check(t[0].equals("1. 12.5 混沌石 · 5 分鐘前 · 線上"), "第一行：價格・通貨・上架時間・狀態：" + t[0]);
        check(t[1].contains("物等 84") && t[1].contains("已汙染") && t[1].contains("MyChar"), "第二行：物等、汙染、角色：" + t[1]);
        check(t[2].equals("+80 to maximum Life\n20% increased Spell Damage"), "關鍵數值一行一條");
        String[] bare = ShotListing.lines(new JSONObject().put("currency", "no price"), 2);
        check(bare[0].startsWith("3. 未標價") && bare[2].isEmpty(), "沒標價、沒有關鍵數值也能顯示");
        JSONObject result = new JSONObject().put("total", 37).put("inexact", false).put("results", new org.json.JSONArray().put(row).put(new JSONObject(row.toString()).put("amount", 20)));
        check(ShotListing.summary(result).contains("交易站共 37 筆") && ShotListing.summary(result).contains("混沌石"), "清單上方建議價＋總筆數：" + ShotListing.summary(result));
    }

    private static void shots(String data, String tsv, String tiersPath, String fixtures) throws Exception {
        OfficialTerms zh = OfficialTerms.load(new FileInputStream(data + "cmn-Hant/items.ndjson"), new FileInputStream(data + "cmn-Hant/stats.ndjson"));
        OfficialTerms en = OfficialTerms.load(new FileInputStream(data + "en/items.ndjson"), new FileInputStream(data + "en/stats.ndjson"));
        try (FileInputStream in = new FileInputStream(tsv)) { OfficialTerms.addOfficial(zh, en, in, "check"); }
        ShotTiers tiers;
        try (FileInputStream in = new FileInputStream(tiersPath)) { tiers = new ShotTiers(in); }
        File dir = Files.createTempDirectory("shotmemory").toFile();
        check(ShotMemory.load(dir) == null, "沒有上次的截圖查價 → null（會改成截圖）");

        // 塑界調和魔盾：改勾選、改數值、改開關後存檔，再重建
        JSONObject shield = fixture(fixtures, "01-shaper-spirit-shield-en.json");
        ScreenshotPrice.Result a = ScreenshotPrice.build(ScreenshotVision.parse(shield.getJSONObject("reply").toString()), zh, en, new ArrayList<>(), tiers);
        ScreenshotPrice.settle(a);
        a.reading.provider = "gemini"; a.reading.model = "gemini-2.5-flash"; a.reading.millis = 4321;
        a.rows.get(1).on = false;
        for (ScreenshotPrice.Row row : a.rows) if (!row.tiers.isEmpty()) { row.pick(row.tiers.get(0)); break; }
        a.rows.get(a.rows.size() - 1).any();
        a.itemLevelOn = !a.itemLevelOn;
        a.influencesOn = false;
        String before = ScreenshotPrice.body(a, "tw", "online").toString();
        ShotMemory.save(dir, a);
        JSONObject stored = ShotMemory.load(dir);
        check(stored != null && stored.optString("raw").contains("Transfer-attuned"), "存下 AI 看圖原文");
        ScreenshotPrice.Result b = ShotMemory.fromJson(stored, zh, en, tiers);
        check(ScreenshotPrice.body(b, "tw", "online").toString().equals(before), "重建後查詢內容一字不差（勾選、下限、T 階、不限數值、物等、勢力開關）");
        check(b.rows.size() == a.rows.size() && !b.rows.get(1).on, "重建後取消的勾選還是取消");
        check(b.reading.provider.equals("gemini") && b.reading.millis == 4321, "看圖的 AI 與秒數照舊顯示");
        check(ScreenshotPrice.body(b, "intl", "online").toString().equals(ScreenshotPrice.body(a, "intl", "online").toString()), "切國際服也一樣");

        // AI 從候選補救的那一條：重建時照用存下的回覆，不再問 AI
        JSONObject typo = fixture(fixtures, "14-ai-pick-typo.json");
        ScreenshotPrice.Result c = ScreenshotPrice.build(ScreenshotVision.parse(typo.getJSONObject("reply").toString()), zh, en, new ArrayList<>(), tiers);
        int pick = -1;
        for (int i = 0; i < c.missing.get(0).candidates.size(); i++)
            if (c.missing.get(0).candidates.get(i).ids.contains(typo.getString("aiPickId"))) pick = i;
        c.aiAnswer = "{\"picks\":[{\"line\":0,\"choice\":" + pick + "}]}";
        ScreenshotMods.applyPicks(c.missing, c.aiAnswer, zh);
        ScreenshotPrice.settle(c);
        ShotMemory.save(dir, c);
        ScreenshotPrice.Result d = ShotMemory.fromJson(ShotMemory.load(dir), zh, en, tiers);
        check(d.rows.size() == 1 && d.rows.get(0).condition.id.equals("explicit.stat_1606263610") && d.rows.get(0).condition.approximate && d.unmatched.isEmpty(),
            "AI 補救的那條重建後還在（標示請確認），沒有再問 AI");

        // 存檔壞掉／版本不同：不閃退，改成重新截圖
        Files.write(new File(dir, ShotMemory.FILE).toPath(), "{壞".getBytes(StandardCharsets.UTF_8));
        check(ShotMemory.load(dir) == null && !new File(dir, ShotMemory.FILE).exists(), "存檔壞掉 → 刪掉、當作沒有");
        boolean refused = false;
        try { ShotMemory.fromJson(new JSONObject().put("v", 99).put("raw", "{}"), zh, en, tiers); } catch (org.json.JSONException expected) { refused = true; }
        check(refused, "版本不同的存檔不硬讀");
        // 傳奇也能存（上一頁回到摘要卡片）
        JSONObject unique = fixture(fixtures, "04-unique-tabula-en.json");
        ScreenshotPrice.Result u = ScreenshotPrice.build(ScreenshotVision.parse(unique.getJSONObject("reply").toString()), zh, en, new ArrayList<>(), tiers);
        ScreenshotPrice.settle(u);
        u.linksOn = !u.linksOn;
        ShotMemory.save(dir, u);
        ScreenshotPrice.Result u2 = ShotMemory.fromJson(ShotMemory.load(dir), zh, en, tiers);
        check(u2.kind.equals(ScreenshotPrice.UNIQUE) && ScreenshotPrice.body(u2, "tw", "online").toString().equals(ScreenshotPrice.body(u, "tw", "online").toString()), "傳奇的結果與開關也能還原");
    }

    private static JSONObject fixture(String dir, String name) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(new File(dir, name).toPath()), StandardCharsets.UTF_8));
    }
}
