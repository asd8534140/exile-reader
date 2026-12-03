package tw.poepocket.quickprice;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/** 電腦上就能跑的核心檢查：字庫表對照、Gemini 回覆解析、永久記憶、市集查詢、查詢互相獨立。 */
public final class PlanCheck {
    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "通過 " : "失敗 ") + what);
        if (!ok) failures++;
    }

    public static void main(String[] args) throws Exception {
        Dictionary d = Dictionary.load(new FileInputStream("assets/dict/items.tsv"), new FileInputStream("assets/dict/stats.tsv"));
        check(d.items.size() > 4000 && d.stats.size() > 10000, "字庫表載入（" + d.items.size() + " 名稱、" + d.stats.size() + " 詞綴）");

        // 1. Gemini 回覆 → 官方代碼（瓦免腐血的風暴壟罩）
        String reply = "```json\n{\"item\":{\"name\":\"風暴籠罩\",\"source\":\"風暴壟罩\"},\"category\":null,"
            + "\"conditions\":[{\"type\":\"implicit\",\"text\":\"腐化之血對你沒有影響\",\"source\":\"瓦免腐血\",\"min\":null,\"max\":null}],"
            + "\"corrupted\":true,\"links\":null,\"maxPrice\":null,\"currency\":null}\n```";
        Plan p = Plan.fromGemini("瓦免腐血的風暴壟罩", reply);
        p.applyRules(new ArrayList<>());
        p.resolve(d);
        check(p.item.exact && p.item.found.name.equals("風暴籠罩") && p.item.found.baseName.equals("翠綠珠寶"), "裝備對到 風暴籠罩（翠綠珠寶）");
        check("implicit.stat_1658498488".equals(p.conditions.get(0).id()), "瓦詞對到 implicit.stat_1658498488");
        JSONObject q = p.tradeQuery(true, "securable").getJSONObject("query");
        check(q.getString("name").equals("風暴籠罩") && q.getString("type").equals("翠綠珠寶"), "台服查詢用中文名稱與底材");
        check(q.getJSONObject("filters").getJSONObject("misc_filters").getJSONObject("filters").getJSONObject("corrupted").getString("option").equals("true"), "已腐化條件");
        check(q.getJSONObject("status").getString("option").equals("securable"), "只看直購");
        JSONObject en = p.tradeQuery(false, "available").getJSONObject("query");
        check(en.getString("name").equals("Stormshroud") && en.getString("type").equals("Viridian Jewel"), "國際服查詢用英文名稱");

        // 2. 數字、總計、連線、預算
        Plan life = Plan.fromGemini("80血 總抗100 六連 胸甲 1D內",
            "{\"item\":null,\"category\":\"armour.chest\",\"conditions\":["
            + "{\"type\":\"explicit\",\"text\":\"+# 最大生命\",\"source\":\"80血\",\"min\":80,\"max\":null},"
            + "{\"type\":\"pseudo\",\"text\":\"+#% 總抗性\",\"source\":\"總抗100\",\"min\":100}],"
            + "\"corrupted\":null,\"links\":6,\"maxPrice\":1,\"currency\":\"divine\"}");
        life.resolve(d);
        check("explicit.stat_3299347043".equals(life.conditions.get(0).id()), "「+# 最大生命」→ explicit.stat_3299347043");
        check("pseudo.pseudo_total_resistance".equals(life.conditions.get(1).id()), "「+#% 總抗性」→ pseudo.pseudo_total_resistance");
        JSONObject lq = life.tradeQuery(true, "securable").getJSONObject("query");
        String s = lq.toString();
        check(s.contains("\"links\":{\"min\":6}") && s.contains("armour.chest") && s.contains("\"option\":\"divine\""), "六連、胸甲類別、預算 1 神聖石");
        check(lq.getJSONArray("stats").getJSONObject(0).getJSONArray("filters").getJSONObject(0).getJSONObject("value").getDouble("min") == 80, "最大生命至少 80");

        // 3. 永久記憶優先於 Gemini
        List<Rule> rules = new ArrayList<>();
        rules.add(new Rule("免腐血", "腐化之血對你沒有影響", Rule.STAT, "implicit"));
        rules.add(new Rule("風暴壟罩", "風暴籠罩", Rule.ITEM, ""));
        Plan wrong = Plan.fromGemini("瓦免腐血的風暴壟罩",
            "{\"item\":{\"name\":\"風暴之贈\",\"source\":\"風暴壟罩\"},\"conditions\":[{\"type\":\"explicit\",\"text\":\"免疫流血\",\"source\":\"瓦免腐血\"}]}");
        wrong.applyRules(rules);
        wrong.resolve(d);
        check(wrong.item.fromMemory && wrong.item.found.name.equals("風暴籠罩"), "記憶覆蓋 Gemini 的錯誤裝備");
        check(wrong.conditions.size() == 1 && "implicit.stat_1658498488".equals(wrong.conditions.get(0).id()), "記憶覆蓋 Gemini 的錯誤詞綴（不重複新增）");
        Plan missing = Plan.fromGemini("免腐血", "{\"item\":null,\"conditions\":[]}");
        missing.applyRules(rules);
        missing.resolve(d);
        check(missing.conditions.size() == 1 && missing.item == null, "Gemini 漏掉時由記憶補上");
        String prompt = Gemini.userPrompt("瓦免腐血的風暴壟罩", rules);
        check(prompt.contains("免腐血 ＝ 腐化之血對你沒有影響") && prompt.contains("最高優先"), "記憶規則有一起送給 Gemini");

        // 4. 每次查詢獨立：第二筆不會帶到第一筆的條件
        Plan second = Plan.fromGemini("混沌石", "{\"item\":{\"name\":\"混沌石\",\"source\":\"混沌石\"},\"conditions\":[]}");
        second.applyRules(rules);
        second.resolve(d);
        check(second.conditions.isEmpty() && second.corrupted == null && second.links == null, "第二筆查詢沒有殘留條件");
        check(!Gemini.requestBody("混沌石", rules).toString().contains("風暴籠罩\\\""), "送給 Gemini 的內容不含上一筆的結果");

        // 5. 近似比對（Gemini 給的字不完全一樣）會標示需要確認
        Plan near = Plan.fromGemini("x", "{\"item\":{\"name\":\"風暴壟罩\"},\"conditions\":[]}");
        near.resolve(d);
        check(!near.item.exact && near.item.found != null, "找不到一字不差時標示「近似」：" + near.item.found.name);

        // 6. 更正畫面的搜尋
        check(d.searchItems("風暴籠", 5).get(0).name.equals("風暴籠罩"), "更正搜尋：風暴籠 → 風暴籠罩");
        check(d.searchStats("腐化之血", 10).stream().anyMatch(st -> st.text.equals("腐化之血對你沒有影響")), "更正搜尋：腐化之血");
        long t = System.nanoTime();
        for (int i = 0; i < 20; i++) d.searchStats("火焰抗性", 40);
        long ms = (System.nanoTime() - t) / 20_000_000;
        check(ms < 200, "詞綴搜尋速度 " + ms + " 毫秒");

        if (failures > 0) { System.out.println(failures + " 項失敗"); System.exit(1); }
        System.out.println("全部通過");
    }
}
