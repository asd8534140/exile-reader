package tw.poepocket.reader;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/**
 * 買裝（Gemini 解析）的離線檢查：Gemini 回覆 → 永久記憶 → 台服官方字庫表 → 交易站查詢。
 * 不連網路（Gemini 的回覆用固定文字代替）。參數：items.ndjson stats.ndjson
 */
public final class GeminiSearchCheck {
    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures++;
    }

    static TradeFinder.Plan plan(String sentence, String reply, List<SearchMemory.Rule> rules, OfficialTerms terms) throws Exception {
        GeminiSearch.Reading r = GeminiSearch.read(sentence, reply);
        GeminiSearch.applyMemory(r, rules);
        return GeminiSearch.toPlan(r, terms);
    }

    public static void main(String[] args) throws Exception {
        OfficialTerms terms = OfficialTerms.load(new FileInputStream(args[0]), new FileInputStream(args[1]));
        check(terms.items.size() > 4000 && terms.stats.size() > 10000, "字庫表載入 " + terms.items.size() + " 名稱、" + terms.stats.size() + " 詞綴");
        List<SearchMemory.Rule> none = new ArrayList<>();

        // 1. 瓦免腐血的風暴壟罩
        TradeFinder.Plan p = plan("瓦免腐血的風暴壟罩", "```json\n{\"item\":{\"name\":\"風暴籠罩\",\"source\":\"風暴壟罩\"},"
            + "\"conditions\":[{\"type\":\"implicit\",\"text\":\"腐化之血對你沒有影響\",\"source\":\"瓦免腐血\"}],\"corrupted\":true}\n```", none, terms);
        check(p.unique != null && p.unique.name.equals("風暴籠罩") && p.unique.baseName.equals("翠綠珠寶") && !p.itemApproximate, "物品 風暴籠罩（翠綠珠寶）");
        check(p.conditions.size() == 1 && p.conditions.get(0).id.equals("implicit.stat_1658498488"), "瓦詞 → implicit.stat_1658498488");
        JSONObject q = TradeFinder.request(p, "tw").getJSONObject("query");
        check(q.getString("name").equals("風暴籠罩") && q.getString("type").equals("翠綠珠寶"), "台服查詢用中文名稱＋基底");
        check(q.toString().contains("\"corrupted\":{\"option\":\"true\"}"), "已腐化");
        JSONObject intl = TradeFinder.request(p, "intl").getJSONObject("query");
        check(intl.getString("name").equals("Stormshroud") && intl.getString("type").equals("Viridian Jewel"), "國際服用英文名稱");

        // 2. 數字、總計、連線、預算、類別
        TradeFinder.Plan life = plan("80血 總抗100 六連 胸甲 1D內", "{\"item\":null,\"category\":\"armour.chest\",\"conditions\":["
            + "{\"type\":\"explicit\",\"text\":\"+# 最大生命\",\"source\":\"80血\",\"min\":80},"
            + "{\"type\":\"pseudo\",\"text\":\"+#% 總抗性\",\"source\":\"總抗100\",\"min\":100}],"
            + "\"links\":6,\"maxPrice\":1,\"currency\":\"divine\"}", none, terms);
        check(life.conditions.get(0).id.equals("explicit.stat_3299347043") && life.conditions.get(0).min == 80, "最大生命 ≥ 80");
        check(life.conditions.get(1).id.equals("pseudo.pseudo_total_resistance"), "總抗性 → pseudo");
        String s = TradeFinder.request(life, "tw").toString();
        check(s.contains("\"links\":{\"min\":6}") && s.contains("armour.chest") && s.contains("\"price\":{\"max\":1") && s.contains("divine"),
            "六連、胸甲、預算 1 神聖石");

        // 3. 永久記憶優先於 Gemini，也會補上漏掉的
        List<SearchMemory.Rule> rules = new ArrayList<>();
        rules.add(new SearchMemory.Rule("免腐血", "腐化之血對你沒有影響", SearchMemory.Rule.STAT, "implicit"));
        rules.add(new SearchMemory.Rule("風暴壟罩", "風暴籠罩", SearchMemory.Rule.ITEM, ""));
        TradeFinder.Plan wrong = plan("瓦免腐血的風暴壟罩", "{\"item\":{\"name\":\"風暴之贈\",\"source\":\"風暴壟罩\"},"
            + "\"conditions\":[{\"type\":\"explicit\",\"text\":\"免疫流血\",\"source\":\"瓦免腐血\"}]}", rules, terms);
        check(wrong.itemFromMemory && wrong.unique.name.equals("風暴籠罩"), "記憶蓋過錯的物品");
        check(wrong.conditions.size() == 1 && wrong.conditions.get(0).id.equals("implicit.stat_1658498488") && wrong.conditions.get(0).fromMemory,
            "記憶蓋過錯的詞綴（不重複）");
        TradeFinder.Plan missing = plan("免腐血", "{\"item\":null,\"conditions\":[]}", rules, terms);
        check(missing.conditions.size() == 1 && missing.unique == null, "Gemini 漏掉時記憶補上");
        String prompt = GeminiSearch.userPrompt("瓦免腐血的風暴壟罩", rules, new ArrayList<>());
        check(prompt.contains("免腐血 ＝ 腐化之血對你沒有影響") && prompt.contains("最高優先"), "記憶規則一起送給 Gemini");

        // 4. 每次獨立
        TradeFinder.Plan second = plan("混沌石", "{\"item\":{\"name\":\"混沌石\",\"source\":\"混沌石\"},\"conditions\":[]}", rules, terms);
        check(second.conditions.isEmpty() && second.corrupted == null && second.links == null && second.priceMax == null && second.unique == null,
            "第二筆沒有殘留上一筆的條件");
        check("混沌石".equals(TradeFinder.request(second, "tw").getJSONObject("query").optString("type")), "通貨用 type 查");

        // 5. 近似比對要標示；更正用的搜尋
        TradeFinder.Plan near = plan("x", "{\"item\":{\"name\":\"風暴壟罩\"},\"conditions\":[]}", none, terms);
        check(near.itemApproximate && near.official != null, "找不到一字不差 → 標示近似（" + (near.official == null ? "" : near.official.name) + "）");
        check(terms.searchItems("風暴籠", 5).get(0).name.equals("風暴籠罩"), "更正搜尋 風暴籠 → 風暴籠罩");
        check(terms.searchStats("腐化之血", 10).stream().anyMatch(st -> st.text.equals("腐化之血對你沒有影響")), "更正搜尋 腐化之血");

        // 6. 本地秒查（1.29.2）：整句都是記住的寫法／官方名稱就不問 Gemini
        GeminiSearch.Reading fast = GeminiSearch.local("瓦免腐血的風暴壟罩", rules, terms);
        check(fast != null && "風暴籠罩".equals(fast.itemName) && fast.conditions.size() == 1 && "implicit".equals(fast.conditions.get(0).type),
            "記憶整句命中 → 本地秒查（不連網）");
        TradeFinder.Plan fastPlan = fast == null ? null : GeminiSearch.toPlan(fast, terms);
        check(fastPlan != null && fastPlan.unique != null && fastPlan.conditions.size() == 1
            && fastPlan.conditions.get(0).id.equals("implicit.stat_1658498488"), "秒查結果和 Gemini 一樣能開市集");
        GeminiSearch.Reading plain = GeminiSearch.local("幫我找風暴籠罩", none, terms);
        check(plain != null && "風暴籠罩".equals(plain.itemName) && plain.conditions.isEmpty(), "官方名稱一字不差 → 秒查");
        check(GeminiSearch.local("風暴籠罩 6連", none, terms) == null, "有數字 → 交給 Gemini");
        check(GeminiSearch.local("免腐血的奇怪東西", rules, terms) == null, "有對不出來的字 → 交給 Gemini");
        check(GeminiSearch.local("瓦免腐血的風暴壟罩", none, terms) == null, "沒記住的寫法 → 交給 Gemini");

        // 7. 模型與塞車重試
        check(GeminiKey.DEFAULT_MODEL.equals("gemini-3.5-flash-lite"), "預設模型 gemini-3.5-flash-lite（1.29.5）");
        check(BuyAi.defaultModel(BuyAi.GEMINI).equals("gemini-3.5-flash-lite") && BuyAi.defaultModel(BuyAi.CLAUDE).startsWith("claude-")
            && BuyAi.defaultModel(BuyAi.GPT).startsWith("gpt-"), "三家各有預設模型");
        check(java.util.Arrays.asList(BuyAi.quickModels(BuyAi.GEMINI)).equals(java.util.Arrays.asList("gemini-3.5-flash-lite", "gemini-2.5-flash"))
            && java.util.Arrays.asList(BuyAi.quickModels(BuyAi.CLAUDE)).equals(java.util.Arrays.asList("claude-sonnet-4-5", "claude-haiku-4-5"))
            && java.util.Arrays.asList(BuyAi.quickModels(BuyAi.GPT)).equals(java.util.Arrays.asList("gpt-4o-mini", "gpt-4.1-mini")), "常用型號快速選單");
        check("{\"a\":1}".equals(BuyAi.replyText(BuyAi.CLAUDE, "{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"a\\\":1}\"}]}"))
            && "{\"a\":1}".equals(BuyAi.replyText(BuyAi.GPT, "{\"choices\":[{\"message\":{\"content\":\"{\\\"a\\\":1}\"}}]}")),
            "讀得懂 Claude／GPT 的回覆");
        check(BuyAi.friendlyError(BuyAi.GPT, 401, "").contains("GPT") && BuyAi.friendlyError(BuyAi.CLAUDE, 404, "").contains("模型"), "各家錯誤白話說明");
        boolean refused = false;
        try { AiHttp.post("https://example.com/x", new java.util.HashMap<>(), "{}", 1000, new int[1]); } catch (java.io.IOException e) { refused = e.getMessage().contains("官方"); }
        check(refused, "鑰匙只送官方網址");
        check(BuyAi.order(BuyAi.GEMINI, false).equals(java.util.Arrays.asList("gemini"))
            && BuyAi.order(BuyAi.GEMINI, true).equals(java.util.Arrays.asList("gemini", "claude", "gpt"))
            && BuyAi.order(BuyAi.GPT, true).equals(java.util.Arrays.asList("gpt", "gemini", "claude")), "接力順序：選的先，再 Gemini → Claude → GPT；關閉時只用選的");
        check(GeminiSearch.ATTEMPT_MS == 8000 && BuyAi.TEST_TIMEOUT_MS == 5000, "買裝 8 秒、測試 5 秒時限");
        List<SearchMemory.Rule> many = new ArrayList<>(rules);
        for (int i = 0; i < 300; i++) many.add(new SearchMemory.Rule("無關寫法" + (char) ('甲' + i), "某詞綴" + i, SearchMemory.Rule.STAT, ""));
        List<String[]> taught = new ArrayList<>();
        for (int i = 0; i < 200; i++) taught.add(new String[]{"教過" + (char) ('乙' + i), "意思" + i});
        taught.add(new String[]{"風暴", "風暴籠罩"});
        String slim = GeminiSearch.userPrompt("瓦免腐血的風暴壟罩", many, taught);
        check(slim.contains("免腐血 ＝") && slim.contains("風暴 ＝") && !slim.contains("無關寫法") && !slim.contains("- 教過"), "請求瘦身：只帶相關的記憶與教過的詞");
        check(GeminiSearch.bodyFor("gemini-2.5-flash", GeminiSearch.requestBody("x", none, new ArrayList<>())).contains("\"thinkingBudget\":0")
            && !GeminiSearch.bodyFor("gemini-flash-latest", GeminiSearch.requestBody("x", none, new ArrayList<>())).contains("thinkingBudget"),
            "2.5 Flash 關掉思考，其他模型不加");
        check(GeminiSearch.busy(503) && GeminiSearch.busy(429) && !GeminiSearch.busy(400) && !GeminiSearch.backupFor("gemini-2.5-flash").equals("gemini-2.5-flash"),
            "503／429 算塞車，有不同的備用模型");

        // 8. 天賦專精繁中對照表
        java.io.File assets = new java.io.File(args[0]).getAbsoluteFile().getParentFile().getParentFile().getParentFile().getParentFile().getParentFile();
        java.util.Map<String, String> mastery = TreeExtras.loadZh(new FileInputStream(new java.io.File(assets, "itemdb/mastery-zh.tsv")));
        check("閃電專精".equals(mastery.get("Lightning Mastery")) && "盾牌專精".equals(mastery.get("Shield Mastery")) && "魔力專精".equals(mastery.get("Mana Mastery"))
            && "40% 物理傷害轉換為閃電傷害".equals(mastery.get("40% of Physical Damage Converted to Lightning Damage")) && mastery.size() > 400,
            "專精名稱與效果繁中（" + mastery.size() + " 條）");

        // 9. 戰亂／永恆珠寶：將領名＋編號，最小＝最大
        GeminiSearch.Reading gv = GeminiSearch.local("光彩奪目 多里亞尼 1234", none, terms);
        TradeFinder.Plan gvPlan = gv == null ? null : GeminiSearch.toPlan(gv, terms);
        check(gvPlan != null && gvPlan.unique != null && gvPlan.unique.name.equals("輝煌的虛榮") && gvPlan.conditions.size() == 1
            && gvPlan.conditions.get(0).id.equals("explicit.pseudo_timeless_jewel_doryani")
            && Integer.valueOf(1234).equals(gvPlan.conditions.get(0).min) && Integer.valueOf(1234).equals(gvPlan.conditions.get(0).max),
            "光彩奪目 多里亞尼 1234 → 輝煌的虛榮＋多里亞尼 1234～1234");
        String gvQuery = gvPlan == null ? "" : TradeFinder.request(gvPlan, "tw").toString();
        check(gvQuery.contains("\"min\":1234") && gvQuery.contains("\"max\":1234"), "市集查詢最小值與最大值都是編號");
        GeminiSearch.Reading br = GeminiSearch.local("殘酷的約束 巴拉巴 5678", none, terms);
        TradeFinder.Plan brPlan = br == null ? null : GeminiSearch.toPlan(br, terms);
        check(brPlan != null && brPlan.unique != null && brPlan.unique.name.equals("殘酷的紀律")
            && brPlan.conditions.get(0).id.equals("explicit.pseudo_timeless_jewel_balbala") && Integer.valueOf(5678).equals(brPlan.conditions.get(0).max),
            "殘酷的約束 巴拉巴 5678 → 殘酷的紀律＋貝爾巴拉 5678～5678");
        TradeFinder.Plan fromGemini = plan("x", "{\"item\":{\"name\":\"輝煌的虛榮\"},\"conditions\":[{\"type\":\"explicit\","
            + "\"text\":\"浸泡在以多里亞尼之名獻祭的#條生命中\",\"min\":4321}]}", none, terms);
        check(fromGemini.conditions.size() == 1 && Integer.valueOf(4321).equals(fromGemini.conditions.get(0).max), "Gemini 只給最小值時自動補最大值");

        // 10. 記憶去數字、全抗、數字跟著關鍵詞
        check(SearchMemory.withoutNumbers("全抗70").equals("全抗") && SearchMemory.withoutNumbers("生命 100以上").equals("生命")
            && new SearchMemory.Rule("全抗70", "x", SearchMemory.Rule.STAT, "").key().equals("全抗"), "記憶自動去掉數字");
        List<SearchMemory.Rule> lifeRules = new ArrayList<>();
        lifeRules.add(new SearchMemory.Rule("生命100", "+# 最大生命", SearchMemory.Rule.STAT, "explicit"));
        GeminiSearch.Reading res = GeminiSearch.local("全抗70生命120的戒指", lifeRules, terms);
        TradeFinder.Plan resPlan = res == null ? null : GeminiSearch.toPlan(res, terms);
        boolean allRes = false, lifeOk = false;
        for (TradeFinder.Condition c : resPlan == null ? new ArrayList<TradeFinder.Condition>() : resPlan.conditions) {
            if (c.id.equals("pseudo.pseudo_total_all_elemental_resistances") && Integer.valueOf(70).equals(c.min) && c.label.contains("全部元素抗性")) allRes = true;
            if (c.label.contains("最大生命") && Integer.valueOf(120).equals(c.min)) lifeOk = true;
        }
        check(res != null && "accessory.ring".equals(res.category) && res.itemName == null, "「的戒指」→ 物品種類＝戒指（不是叫戒指的底材）");
        check(GeminiSearch.local("全抗70生命120的奇怪戒指", lifeRules, terms) == null, "有對不出來的字 → 交給 Gemini（不亂猜）");
        GeminiSearch.Reading res2 = GeminiSearch.local("全抗70生命120", lifeRules, terms);
        TradeFinder.Plan resPlan2 = res2 == null ? null : GeminiSearch.toPlan(res2, terms);
        for (TradeFinder.Condition c : resPlan2 == null ? new ArrayList<TradeFinder.Condition>() : resPlan2.conditions) {
            if (c.id.equals("pseudo.pseudo_total_all_elemental_resistances") && Integer.valueOf(70).equals(c.min) && c.label.contains("全部元素抗性")) allRes = true;
            if (c.label.contains("最大生命") && Integer.valueOf(120).equals(c.min)) lifeOk = true;
        }
        check(allRes && lifeOk, "全抗70生命120 → 總計全部元素抗性≥70、最大生命≥120（秒查，數字可換）");
        GeminiSearch.Reading wrongRes = GeminiSearch.read("三抗40的戒指", "{\"conditions\":[{\"type\":\"explicit\",\"text\":\"+#% 火焰抗性\",\"source\":\"三抗40\",\"min\":40}]}");
        GeminiSearch.applyBuiltIns(wrongRes);
        TradeFinder.Plan fixed = GeminiSearch.toPlan(wrongRes, terms);
        check(fixed.conditions.size() == 1 && fixed.conditions.get(0).id.equals("pseudo.pseudo_total_all_elemental_resistances")
            && Integer.valueOf(40).equals(fixed.conditions.get(0).min), "Gemini 對錯的三抗也改成總計全部元素抗性");

        // 11. 帶下拉選項的詞綴（逃脫不能）
        OfficialTerms.Stat ie = terms.exactStat("天賦樹中在範圍移形換影內未連結的天賦仍然可以配置", "explicit");
        check(ie != null && ie.hasOption() && ie.ids.get(0).equals("explicit.stat_2422708892|54307"), "只打第一行也對得到逃脫不能（移形換影）");
        java.util.List<OfficialTerms.Stat> fam = ie == null ? new ArrayList<>() : terms.family(ie);
        check(fam.size() >= 40 && OfficialTerms.optionLabel(ie, fam).equals("移形換影")
            && OfficialTerms.optionTemplate(ie, fam).equals("天賦樹中在範圍〔選項〕內未連結的天賦仍然可以配置"), "選項清單 " + fam.size() + " 個核心天賦，選項名稱「移形換影」");
        TradeFinder.Plan iePlan = new TradeFinder.Plan();
        if (ie != null) iePlan.conditions.add(GeminiSearch.condition(ie, "explicit", "", null, null, false, false));
        String ieQuery = TradeFinder.request(iePlan, "tw").toString();
        check(ieQuery.contains("\"id\":\"explicit.stat_2422708892\"") && ieQuery.contains("\"option\":54307"), "市集查詢拆成 id＋option");

        // 12. 檢查更新（公開倉庫）：挑出最新的查閱器 APK（含測試版，不算 PobBench）
        org.json.JSONArray rel = new org.json.JSONArray("[{\"tag_name\":\"pobbench-1\",\"assets\":[{\"name\":\"PobBench.apk\",\"id\":1}]},"
            + "{\"tag_name\":\"v1.29.5-test.abc\",\"prerelease\":true,\"assets\":[{\"name\":\"POE-Reader-Float-v1.29.5-test.apk\",\"id\":7,\"size\":10,"
            + "\"browser_download_url\":\"https://github.com/asd8534140/exile-reader/releases/download/v1.29.5-test.abc/POE-Reader-Float-v1.29.5-test.apk\"}]},"
            + "{\"tag_name\":\"v1.29.2-test.96f\",\"prerelease\":true,\"assets\":[{\"name\":\"POE-Reader-Float-v1.29.2-test.apk\",\"id\":6}]},"
            + "{\"tag_name\":\"quickprice-v2.0.0\",\"assets\":[{\"name\":\"x.apk\",\"id\":5}]}]");
        UpdateCheck.Release up = UpdateCheck.newest(rel, "1.29.4");
        check(up != null && up.assetId == 7 && up.versionText().equals("1.29.5") && up.prerelease && up.browserUrl.startsWith("https://github.com/"),
            "1.29.4 → 找到測試版 1.29.5（公開下載網址）");
        check(UpdateCheck.newest(rel, "1.29.5") == null && UpdateCheck.newest(rel, "1.30.0") == null, "已是最新／比清單新 → 沒有更新");

        // 13. 買裝規則檔（免重裝同步）
        String rulesJson = new String(java.nio.file.Files.readAllBytes(new java.io.File(assets, "remote/buy-rules.json").toPath()), "UTF-8");
        BuyRules synced = BuyRules.parse(rulesJson);
        check(synced.timeless.length == 23 && synced.fillers.contains("幫我找") && synced.allElementalWords.contains("全抗") && !synced.rules.isEmpty(),
            "內附規則檔讀得懂（將領 " + synced.timeless.length + "、口語字 " + synced.fillers.size() + "、共用寫法 " + synced.rules.size() + "）");
        boolean badRejected = false;
        try { BuyRules.parse("{\"schema\":99,\"version\":\"1\"}"); } catch (org.json.JSONException expected) { badRejected = true; }
        check(badRejected, "格式不對的規則檔不採用");
        check(BuyRules.compareVersion("2026-12-03.10", "2026-12-03.9") > 0 && BuyRules.compareVersion("2026-12-03.1", "2026-12-03.1") == 0, "規則版本比較");
        BuyRules.use(BuyRules.parse(rulesJson.replace("\"prompt\": []", "\"prompt\": [\"測試用額外規則\"]")
            .replace("\"三抗\"", "\"三抗\", \"抗性全\"")));
        check(GeminiSearch.systemPrompt().contains("測試用額外規則"), "規則檔的額外規則會交給 Gemini");
        GeminiSearch.Reading syncedRes = GeminiSearch.local("抗性全50", none, terms);
        check(syncedRes != null && syncedRes.conditions.size() == 1 && "pseudo.pseudo_total_all_elemental_resistances".equals(syncedRes.conditions.get(0).id),
            "同步來的新寫法（抗性全）不用重裝就能秒查");
        List<SearchMemory.Rule> mine = new ArrayList<>();
        mine.add(new SearchMemory.Rule("免腐血", "我的寫法", SearchMemory.Rule.STAT, ""));
        List<SearchMemory.Rule> merged = synced.withShared(mine);
        check(merged.size() == mine.size() + synced.rules.size() - 1 && merged.get(0).target.equals("我的寫法"), "個人記憶優先於共用寫法");
        BuyRules.use(BuyRules.defaults());

        if (failures > 0) { System.out.println(failures + " FAILED"); System.exit(1); }
        System.out.println("GeminiSearchCheck OK");
    }
}
