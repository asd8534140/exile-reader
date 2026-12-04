package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 截圖查價的「接力查詢」：AI 照抄的詞綴原文（英文就是英文、中文就是中文），用 App 內建的英文＋繁中官方字庫
 * 與永久記憶逐行秒對成交易條件。數字抽出來當搜尋值（下限降一成），比對時不分大小寫、忽略標點。
 * 對不到的少數幾條才連同字庫裡最接近的候選交給 AI，AI 只能從候選裡挑（挑不出就留在「未對應」，不編造）。純 Java。
 */
final class ScreenshotMods {
    /** 一行詞綴的對應結果。 */
    static final class Line {
        final String raw, text, type;
        final List<Double> numbers = new ArrayList<>();
        TradeFinder.Condition condition;
        /** 對不到時的候選（字庫裡最接近的）。 */
        final List<OfficialTerms.Stat> candidates = new ArrayList<>();
        Line(String raw, String text, String type) { this.raw = raw; this.text = text; this.type = type; }
    }

    private static final Pattern NUMBER = Pattern.compile("[0-9]+(?:\\.[0-9]+)?");
    /** 詞綴尾巴的類型標記：(implicit)、(crafted)、（隱性）…。 */
    private static final Pattern TAG = Pattern.compile("\\s*[(（]\\s*(implicit|crafted|fractured|enchant(?:ed)?|隱性|固定|工藝|已工藝|破裂|附魔)\\s*[)）]\\s*$",
        Pattern.CASE_INSENSITIVE);

    private ScreenshotMods() {}

    /** 去掉詳細詞綴的標題 { … }、數值範圍 (10-20)、尾巴的類型標記；回傳 {文字, 類型}。 */
    static String[] clean(String raw) {
        String s = raw.replaceAll("\\{[^}]*\\}", "").trim();
        String type = "explicit";
        Matcher tag = TAG.matcher(s);
        if (tag.find()) {
            String t = tag.group(1).toLowerCase(Locale.ROOT);
            type = t.startsWith("impl") || t.equals("隱性") || t.equals("固定") ? "implicit"
                : t.startsWith("craft") || t.contains("工藝") ? "crafted"
                : t.startsWith("fract") || t.equals("破裂") ? "fractured" : "enchant";
            s = s.substring(0, tag.start()).trim();
        }
        s = s.replaceAll("[(（]\\s*-?[0-9.]+\\s*[-–~～]\\s*-?[0-9.]+\\s*[)）]", "").replaceAll("\\s+", " ").trim();
        return new String[]{s, type};
    }

    static boolean english(String text) {
        return !text.matches("(?s).*[\\u3400-\\u9fff].*") && text.matches("(?s).*[A-Za-z]{3,}.*");
    }

    /** 比對用的鍵：不分大小寫、忽略標點，數字換成 #。 */
    static String key(String text) {
        return OfficialTerms.statKey(text).replaceAll("[:;!?：；！？]", "");
    }

    /** 逐行對應（本地，不連網）；類型看行尾標記。 */
    static List<Line> match(List<String> mods, OfficialTerms zh, OfficialTerms en, List<SearchMemory.Rule> memory) {
        List<String[]> typed = new ArrayList<>();
        for (String raw : mods) typed.add(new String[]{null, raw});
        return match(typed, zh, en, memory, null);
    }

    /**
     * 逐行對應（本地，不連網）。typed＝{類型（null＝看行尾標記）, 原文}；scope＝裝備部位（"WEAPON"、"ARMOUR"…，
     * 用來分辨單件與全域詞綴；null＝不分）。
     */
    static List<Line> match(List<String[]> typed, OfficialTerms zh, OfficialTerms en, List<SearchMemory.Rule> memory, String scope) {
        List<Line> out = new ArrayList<>();
        for (String[] t : typed) {
            String raw = t[1];
            String[] c = clean(raw);
            if (c[0].isEmpty() || c[0].matches("(?i)(未鑑定|unidentified|已腐化|corrupted|mirrored|已複製)")) continue;
            Line line = new Line(raw, c[0], t[0] != null ? t[0] : c[1]);
            for (Matcher m = NUMBER.matcher(c[0]); m.find(); ) line.numbers.add(Double.parseDouble(m.group()));
            OfficialTerms.Stat stat = fromMemory(line, zh, memory);
            boolean remembered = stat != null;
            if (stat == null) stat = exact(line.text, line.type, zh, en, scope);
            if (stat != null) line.condition = condition(line, stat, zh, remembered, false);
            out.add(line);
        }
        return out;
    }

    private static OfficialTerms.Stat fromMemory(Line line, OfficialTerms zh, List<SearchMemory.Rule> memory) {
        if (memory == null) return null;
        String k = OfficialTerms.nameKey(SearchMemory.withoutNumbers(line.text));
        for (SearchMemory.Rule r : memory)
            if (SearchMemory.Rule.STAT.equals(r.kind) && r.key().equals(k)) {
                OfficialTerms.Stat s = zh.exactStat(r.target, r.type.isEmpty() ? line.type : r.type);
                if (s != null) return s;
            }
        return null;
    }

    /** 先比對同語言的字庫，再比對另一種語言（不分大小寫、忽略標點）。 */
    static OfficialTerms.Stat exact(String text, String type, OfficialTerms zh, OfficialTerms en) { return exact(text, type, zh, en, null); }

    static OfficialTerms.Stat exact(String text, String type, OfficialTerms zh, OfficialTerms en, String scope) {
        OfficialTerms first = english(text) && en != null ? en : zh, second = first == zh ? en : zh;
        OfficialTerms.Stat s = first.exactStatScoped(text, type, scope);
        if (s == null) s = first.exactStatScoped(text.replaceAll("[:;!?：；！？]", ""), type, scope);
        if (s == null && second != null) s = second.exactStatScoped(text, type, scope);
        return s;
    }

    /** 轉成交易條件：顯示用台服官方文字（英文字庫對到的換成同代碼的台服文字），數值下限降一成。 */
    static TradeFinder.Condition condition(Line line, OfficialTerms.Stat stat, OfficialTerms zh, boolean memory, boolean ai) {
        String id = zh.tradeId(stat, line.type);
        OfficialTerms.Stat shown = zh.statByIdAny(id);
        String label = shown != null ? shown.text : stat.text;
        Double value = value(line);
        TradeFinder.Condition c = new TradeFinder.Condition(id, label);
        c.statType = id.substring(0, id.indexOf('.'));
        c.source = line.text;
        c.fromMemory = memory;
        c.approximate = ai;
        if (line.numbers.isEmpty() && !stat.hasOption()) {
            // 原文裡沒寫數字的固定效果（例如 Sap Enemies when you Block their Damage）：只查有沒有這條，不硬塞數值
        } else if (stat.fixed != null && !stat.hasOption()) {   // 官方固定寫法：用官方固定數值
            int v = (int) Math.round(stat.fixed);
            if (stat.negate) c.max = -v; else c.min = v;
        } else if (value != null && !stat.hasOption()) {
            int lower = (int) Math.floor(value * 0.9);
            if (stat.negate) c.max = -lower; else c.min = lower;
        }
        return c;
    }

    /** 截圖上的數值：「x to y」兩個數字取平均，其他取第一個數字；沒有數字回 null。 */
    static Double value(Line line) {
        if (line.numbers.isEmpty()) return null;
        double sum = 0;
        for (Double d : line.numbers) sum += d;
        return line.numbers.size() == 2 && line.text.matches("(?i).*\\d+\\s*(to|-|至)\\s*\\d+.*") ? sum / 2 : line.numbers.get(0);
    }

    /** 原文第一個數字的九成（無條件捨去）；沒有數字回 null。 */
    static Integer lowerBound(String source) {
        Matcher m = NUMBER.matcher(source == null ? "" : source);
        return m.find() ? (int) Math.floor(Double.parseDouble(m.group()) * 0.9) : null;
    }

    /** 對不到的行：從兩份字庫各找最接近的候選（最多 limit 條，不重複代碼）。 */
    static void fillCandidates(Line line, OfficialTerms zh, OfficialTerms en, int limit) {
        line.candidates.clear();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (OfficialTerms terms : english(line.text) && en != null ? new OfficialTerms[]{en, zh} : new OfficialTerms[]{zh, en}) {
            if (terms == null) continue;
            for (OfficialTerms.Stat s : terms.searchStats(line.text, limit))
                if (line.candidates.size() < limit && seen.add(s.ids.get(0))) line.candidates.add(s);
        }
    }

    /** 給 AI 的題目：每條未對應的原文＋編號候選，只能挑候選的編號。 */
    static String prompt(List<Line> missing) {
        StringBuilder b = new StringBuilder("以下是《流亡黯道》物品截圖讀到、但字庫對不到的詞綴（可能有認錯的字）。"
            + "每條後面是官方字庫裡最接近的候選。請替每條挑出意思相同的那一個候選編號；都不像就填 -1。"
            + "只能從候選挑，不可以自己編造詞綴。只輸出 JSON：{\"picks\":[{\"line\":0,\"choice\":2}]}\n");
        for (int i = 0; i < missing.size(); i++) {
            Line l = missing.get(i);
            b.append("\n第 ").append(i).append(" 條：").append(l.text).append('\n');
            for (int k = 0; k < l.candidates.size(); k++)
                b.append("  ").append(k).append(". ").append(l.candidates.get(k).text.replace('\n', ' ')).append('\n');
        }
        return b.toString();
    }

    /** 套用 AI 的挑選；超出候選範圍的一律不收。回傳補上的條數。 */
    static int applyPicks(List<Line> missing, String reply, OfficialTerms zh) {
        int filled = 0;
        try {
            String text = reply.trim();
            int start = text.indexOf('{'), end = text.lastIndexOf('}');
            JSONArray picks = new JSONObject(text.substring(start, end + 1)).optJSONArray("picks");
            for (int i = 0; picks != null && i < picks.length(); i++) {
                JSONObject p = picks.optJSONObject(i);
                if (p == null) continue;
                int at = p.optInt("line", -1), choice = p.optInt("choice", -1);
                if (at < 0 || at >= missing.size()) continue;
                Line l = missing.get(at);
                if (l.condition != null || choice < 0 || choice >= l.candidates.size()) continue;
                l.condition = condition(l, l.candidates.get(choice), zh, false, true);
                filled++;
            }
        } catch (Exception bad) { /* 讀不懂就當沒補 */ }
        return filled;
    }
}
