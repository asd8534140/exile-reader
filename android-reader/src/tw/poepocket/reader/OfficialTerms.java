package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 買裝用的「台服官方字庫表」：查價核心內附的台服繁中資料
 * （assets/appraiser/data/poe1/cmn-Hant/items.ndjson 與 stats.ndjson，ExileAppraiser v0.3.13）。
 * 只做兩件事：官方名稱一字不差 → 交易代碼；以及「更正」頁的搜尋。
 */
final class OfficialTerms {

    /** 物品名稱（傳奇、底材、寶石、命運卡、通貨…）。 */
    static final class Item {
        final String name, ref, kind, baseName, baseRef, itemClass, key, refKey;
        Item(String name, String ref, String kind, String baseName, String baseRef, String itemClass) {
            this.name = name; this.ref = ref; this.kind = kind;
            this.baseName = baseName; this.baseRef = baseRef; this.itemClass = itemClass;
            key = nameKey(name); refKey = nameKey(ref);
        }
        String kindLabel() {
            switch (kind) {
                case "unique": return "傳奇";
                case "base": return "基底";
                case "gem": return "技能寶石";
                case "card": return "命運卡";
                default: return "物品";
            }
        }
        String describe() {
            return name + "（" + kindLabel() + (baseName.isEmpty() ? "" : "・" + baseName) + "）";
        }
    }

    /** 一條詞綴：台服官方文字（數字為 #）與交易代碼。 */
    static final class Stat {
        final String text, ref, key;
        final List<String> ids;
        /** 「減少／reduced」這種反向寫法：交易站上的數值是負的。 */
        final boolean negate;
        Stat(String text, String ref, List<String> ids) { this(text, ref, ids, false); }
        Stat(String text, String ref, List<String> ids, boolean negate) {
            this.text = text.trim(); this.ref = ref; this.ids = ids; this.negate = negate;
            key = statKey(text);
        }
        /** 依類型（implicit＝瓦詞／隱性、explicit、pseudo…）挑代碼；沒有就退回一般詞綴，再退回第一個。 */
        /** 帶「下拉選項」的詞綴（逃脫不能的核心天賦、塗油的天賦…）：代碼是「詞綴代碼|選項編號」。 */
        boolean hasOption() { return ids.get(0).indexOf('|') > 0; }
        /** 同一組選項共用的詞綴代碼（「|」前面）。 */
        String baseId() { String id = ids.get(0); int bar = id.indexOf('|'); return bar < 0 ? id : id.substring(0, bar); }
        /** 第一行（有些詞綴官方文字有兩行，玩家通常只打第一行）。 */
        String firstLine() { int nl = text.indexOf('\n'); return nl < 0 ? text : text.substring(0, nl); }
        String idFor(String type) {
            for (String id : ids) if (id.startsWith(type + ".")) return id;
            for (String id : ids) if (id.startsWith("explicit.")) return id;
            return ids.get(0);
        }
    }

    final List<Item> items = new ArrayList<>();
    final List<Stat> stats = new ArrayList<>();
    private final Map<String, Item> itemByKey = new HashMap<>();
    private final Map<String, List<Stat>> statByKey = new HashMap<>();
    private final Map<String, Stat> statById = new HashMap<>();

    Stat statById(String id) { return statById.get(id); }

    /** 同一組下拉選項的所有詞綴（例如逃脫不能 48 個核心天賦），依官方文字排序；不是選項詞綴就只有自己。 */
    List<Stat> family(Stat stat) {
        List<Stat> out = new ArrayList<>();
        if (!stat.hasOption()) { out.add(stat); return out; }
        java.util.Set<String> seen = new java.util.HashSet<>();
        String base = stat.baseId();
        for (Stat s : stats) if (s.hasOption() && s.baseId().equals(base) && seen.add(s.ids.get(0))) out.add(s);
        return out;
    }

    /** 選項詞綴裡「會變的那一段」（核心天賦名稱…）：去掉整組共同的開頭與結尾。 */
    static String optionLabel(Stat stat, List<Stat> family) {
        String me = stat.firstLine();
        if (family.size() < 2) return me;
        int head = me.length(), tail = me.length();
        for (Stat other : family) {
            String o = other.firstLine();
            if (o.equals(me)) continue;
            int h = 0; while (h < Math.min(me.length(), o.length()) && me.charAt(h) == o.charAt(h)) h++;
            int t = 0; while (t < Math.min(me.length(), o.length()) - h && me.charAt(me.length() - 1 - t) == o.charAt(o.length() - 1 - t)) t++;
            head = Math.min(head, h); tail = Math.min(tail, t);
        }
        String mid = me.substring(head, Math.max(head, me.length() - tail)).trim();
        return mid.isEmpty() ? me : mid;
    }

    /** 選項詞綴的樣板：會變的那段換成「〔選項〕」。 */
    static String optionTemplate(Stat stat, List<Stat> family) {
        String label = optionLabel(stat, family), line = stat.firstLine();
        int at = line.indexOf(label);
        return family.size() < 2 || at < 0 ? line : line.substring(0, at) + "〔選項〕" + line.substring(at + label.length());
    }

    private static volatile OfficialTerms shared, english;

    /** 英文官方字庫（截圖是英文畫面時用；交易代碼和台服的相同）。 */
    static OfficialTerms english(android.content.Context context) throws IOException {
        if (english == null) {
            synchronized (OfficialTerms.class) {
                if (english == null) {
                    String dir = "appraiser/data/poe1/en/";
                    english = load(context.getAssets().open(dir + "items.ndjson"), context.getAssets().open(dir + "stats.ndjson"));
                }
            }
        }
        return english;
    }

    /** App 內共用一份（第一次使用時在背景讀取）。 */
    static OfficialTerms get(android.content.Context context) throws IOException {
        if (shared == null) {
            synchronized (OfficialTerms.class) {
                if (shared == null) {
                    String dir = "appraiser/data/poe1/cmn-Hant/";
                    shared = load(context.getAssets().open(dir + "items.ndjson"), context.getAssets().open(dir + "stats.ndjson"));
                }
            }
        }
        return shared;
    }

    static OfficialTerms load(InputStream itemsNdjson, InputStream statsNdjson) throws IOException {
        OfficialTerms t = new OfficialTerms();
        List<JSONObject> rows = lines(itemsNdjson);
        Map<String, String[]> bases = new HashMap<>();   // 英文基底 → {台服名稱, 物品種類}
        for (JSONObject row : rows) {
            JSONObject craft = row.optJSONObject("craftable");
            if ("ITEM".equals(row.optString("namespace")) && craft != null)
                bases.putIfAbsent(row.optString("refName"), new String[]{row.optString("name"),
                    TradeFinder.CLASS_ZH.getOrDefault(craft.optString("category"), "")});
        }
        for (JSONObject row : rows) {
            String ns = row.optString("namespace"), kind;
            String baseRef = "", baseName = "", itemClass = "";
            if ("UNIQUE".equals(ns)) {
                kind = "unique";
                JSONObject u = row.optJSONObject("unique");
                baseRef = u == null ? "" : u.optString("base");
                String[] base = bases.get(baseRef);
                if (base != null) { baseName = base[0]; itemClass = base[1]; }
            } else if ("ITEM".equals(ns)) {
                JSONObject craft = row.optJSONObject("craftable");
                kind = craft != null ? "base" : "other";
                if (craft != null) itemClass = TradeFinder.CLASS_ZH.getOrDefault(craft.optString("category"), "");
            } else if ("GEM".equals(ns)) kind = "gem";
            else if ("DIVINATION_CARD".equals(ns)) kind = "card";
            else continue;
            String name = row.optString("name").trim();
            if (name.isEmpty()) continue;
            Item item = new Item(name, row.optString("refName").trim(), kind, baseName, baseRef, itemClass);
            t.items.add(item);
            t.itemByKey.putIfAbsent(item.key, item);
            if (!item.refKey.isEmpty()) t.itemByKey.putIfAbsent(item.refKey, item);
        }
        for (JSONObject row : lines(statsNdjson)) {
            JSONObject trade = row.optJSONObject("trade");
            JSONObject idGroups = trade == null ? null : trade.optJSONObject("ids");
            if (idGroups == null) continue;
            List<String> ids = new ArrayList<>();
            for (java.util.Iterator<String> k = idGroups.keys(); k.hasNext(); ) {
                JSONArray group = idGroups.optJSONArray(k.next());
                for (int i = 0; group != null && i < group.length(); i++) ids.add(group.optString(i));
            }
            if (ids.isEmpty()) continue;
            JSONArray matchers = row.optJSONArray("matchers");
            List<String> texts = new ArrayList<>();
            java.util.Set<String> negated = new java.util.HashSet<>();
            for (int i = 0; matchers != null && i < matchers.length(); i++) {
                JSONObject m = matchers.optJSONObject(i);
                if (m != null && !m.has("value") && !m.optString("string").trim().isEmpty()) {
                    texts.add(m.optString("string"));
                    if (m.optBoolean("negate")) negated.add(m.optString("string"));
                }
            }
            if (texts.isEmpty() && matchers != null && matchers.length() > 0) texts.add(matchers.optJSONObject(0).optString("string"));
            String ref = row.optString("ref");
            for (String text : texts) {
                Stat stat = new Stat(text, ref, ids, negated.contains(text));
                t.stats.add(stat);
                t.statByKey.computeIfAbsent(stat.key, k -> new ArrayList<>()).add(stat);
            }
            if (!texts.isEmpty()) t.statByKey.computeIfAbsent(statKey(ref), k -> new ArrayList<>()).add(new Stat(texts.get(0), ref, ids));
        }
        // 兩行的官方文字：只打第一行也要一字不差對得到（第一行沒有和別的詞綴重複時）
        Map<String, List<Stat>> firstLines = new HashMap<>();
        for (Stat stat : t.stats) if (stat.text.indexOf('\n') > 0) firstLines.computeIfAbsent(statKey(stat.firstLine()), k -> new ArrayList<>()).add(stat);
        for (Map.Entry<String, List<Stat>> e : firstLines.entrySet())
            if (!t.statByKey.containsKey(e.getKey())) t.statByKey.put(e.getKey(), e.getValue());
        for (Stat stat : t.stats) for (String id : stat.ids) t.statById.putIfAbsent(id, stat);
        return t;
    }

    private static List<JSONObject> lines(InputStream in) throws IOException {
        List<JSONObject> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (!line.startsWith("{")) continue;
                try { out.add(new JSONObject(line)); } catch (org.json.JSONException ignored) { }
            }
        }
        return out;
    }

    /** 名稱比對用：全形轉半形、去掉空白與標點。 */
    static String nameKey(String text) {
        String s = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return s.replace('污', '汙').replaceAll("[\\s'’`\"“”「」『』·・‧．.,，、()（）\\-_]+", "");
    }

    /** 詞綴比對用：數字都換成 #、去掉正負號。 */
    static String statKey(String text) {
        return nameKey(text).replaceAll("\\d+(?:\\.\\d+)?", "#").replaceAll("[+＋]", "");
    }

    Item exactItem(String name) { return name == null ? null : itemByKey.get(nameKey(name)); }

    Stat exactStat(String text, String type) {
        List<Stat> found = text == null ? null : statByKey.get(statKey(text));
        if (found == null) return null;
        for (Stat s : found) for (String id : s.ids) if (id.startsWith(type + ".")) return s;
        return found.get(0);
    }

    List<Item> searchItems(String query, int limit) {
        String q = nameKey(query);
        List<Object[]> scored = new ArrayList<>();
        for (Item item : items) {
            int s = Math.max(score(item.key, q), score(item.refKey, q));
            if (s > 0) scored.add(new Object[]{item, s});
        }
        return top(scored, limit);
    }

    List<Stat> searchStats(String query, int limit) {
        String q = statKey(query);
        List<Object[]> scored = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Stat stat : stats) {
            int s = score(stat.key, q);
            if (s > 0 && seen.add(stat.text)) scored.add(new Object[]{stat, s});
        }
        return top(scored, limit);
    }

    /** 完全相同 → 包含 → 字重疊多的排前面。 */
    static int score(String word, String query) {
        if (query.isEmpty() || word.isEmpty()) return 0;
        if (word.equals(query)) return 10000;
        if (word.contains(query)) return 5000 - word.length();
        int hit = 0, letters = 0;
        for (int i = 0; i < query.length(); i++) {
            char c = query.charAt(i);
            if (c == '#' || c == '%') continue;
            letters++;
            if (word.indexOf(c) >= 0) hit++;
        }
        if (letters == 0 || hit * 2 < letters) return 0;
        return hit * 1000 / letters - word.length();
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> top(List<Object[]> scored, int limit) {
        scored.sort((a, b) -> (Integer) b[1] - (Integer) a[1]);
        List<T> out = new ArrayList<>();
        for (int i = 0; i < scored.size() && out.size() < limit; i++) out.add((T) scored.get(i)[0]);
        return out;
    }
}
