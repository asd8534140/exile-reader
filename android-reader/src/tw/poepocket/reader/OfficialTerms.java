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
        Stat(String text, String ref, List<String> ids) {
            this.text = text.trim(); this.ref = ref; this.ids = ids;
            key = statKey(text);
        }
        /** 依類型（implicit＝瓦詞／隱性、explicit、pseudo…）挑代碼；沒有就退回一般詞綴，再退回第一個。 */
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

    private static volatile OfficialTerms shared;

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
            for (int i = 0; matchers != null && i < matchers.length(); i++) {
                JSONObject m = matchers.optJSONObject(i);
                if (m != null && !m.has("value") && !m.optString("string").trim().isEmpty()) texts.add(m.optString("string"));
            }
            if (texts.isEmpty() && matchers != null && matchers.length() > 0) texts.add(matchers.optJSONObject(0).optString("string"));
            String ref = row.optString("ref");
            for (String text : texts) {
                Stat stat = new Stat(text, ref, ids);
                t.stats.add(stat);
                t.statByKey.computeIfAbsent(stat.key, k -> new ArrayList<>()).add(stat);
            }
            if (!texts.isEmpty()) t.statByKey.computeIfAbsent(statKey(ref), k -> new ArrayList<>()).add(new Stat(texts.get(0), ref, ids));
        }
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
