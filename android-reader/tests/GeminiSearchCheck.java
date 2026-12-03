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
        check(GeminiKey.DEFAULT_MODEL.equals("gemini-2.5-flash"), "預設模型 gemini-2.5-flash");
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

        if (failures > 0) { System.out.println(failures + " FAILED"); System.exit(1); }
        System.out.println("GeminiSearchCheck OK");
    }
}
