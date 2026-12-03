package tw.poepocket.quickprice;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 台服官方字庫表（assets/dict/items.tsv、stats.tsv）。
 * 只做兩件事：用官方名稱「一字不差」查代碼，以及給「更正」畫面搜尋候選。
 */
final class Dictionary {

    /** 一個裝備／物品名稱。 */
    static final class Item {
        final String name, english, kind, baseName, baseEnglish;
        final String key, englishKey;   // 預先算好的比對用字串
        Item(String name, String english, String kind, String baseName, String baseEnglish) {
            this.name = name; this.english = english; this.kind = kind;
            this.baseName = baseName; this.baseEnglish = baseEnglish;
            key = nameKey(name); englishKey = nameKey(english);
        }
        String kindLabel() {
            switch (kind) {
                case "unique": return "傳奇";
                case "base": return "底材";
                case "gem": return "技能寶石";
                case "card": return "命運卡";
                default: return "物品";
            }
        }
    }

    /** 一條詞綴（官方文字，數字以 # 表示）與它在交易市集的代碼。 */
    static final class Stat {
        final String text, english;
        final List<String> ids;
        final String key;   // 預先算好的比對用字串
        Stat(String text, String english, List<String> ids) {
            this.text = text; this.english = english; this.ids = ids;
            key = statKey(text);
        }
        /** 依指定類型（implicit、explicit…）挑代碼；沒有就退回一般詞綴，再退回第一個。 */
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

    static Dictionary load(InputStream itemsTsv, InputStream statsTsv) throws IOException {
        Dictionary d = new Dictionary();
        for (String[] f : rows(itemsTsv)) {
            if (f.length < 5) continue;
            Item item = new Item(f[0], f[1], f[2], f[3], f[4]);
            d.items.add(item);
            d.itemByKey.putIfAbsent(item.key, item);
            d.itemByKey.putIfAbsent(item.englishKey, item);
        }
        for (String[] f : rows(statsTsv)) {
            if (f.length < 3) continue;
            List<String> ids = new ArrayList<>();
            for (String id : f[2].split(",")) if (!id.isEmpty()) ids.add(id);
            if (ids.isEmpty()) continue;
            Stat stat = new Stat(f[0], f[1], ids);
            d.stats.add(stat);
            d.statByKey.computeIfAbsent(stat.key, k -> new ArrayList<>()).add(stat);
            d.statByKey.computeIfAbsent(statKey(stat.english), k -> new ArrayList<>()).add(stat);
        }
        return d;
    }

    private static List<String[]> rows(InputStream in) throws IOException {
        List<String[]> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) if (!line.isEmpty()) out.add(line.split("\t", -1));
        }
        return out;
    }

    /** 名稱比對用：全形轉半形、去掉空白與標點。 */
    static String nameKey(String text) {
        String s = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return s.replace('污', '汙').replaceAll("[\\s'’`\"“”「」『』·・‧．.,，、()（）\\-_]+", "");
    }

    /** 詞綴比對用：另外把數字都換成 #、去掉正負號。 */
    static String statKey(String text) {
        String s = nameKey(text).replaceAll("\\d+(?:\\.\\d+)?", "#");
        return s.replaceAll("[+＋](?=#)", "").replaceAll("[+＋]", "");
    }

    /** 官方名稱一字不差（忽略空白標點）才算找到。 */
    Item exactItem(String name) {
        return name == null ? null : itemByKey.get(nameKey(name));
    }

    /** 官方詞綴文字一字不差才算找到；有指定類型時優先挑有該類型代碼的那一條。 */
    Stat exactStat(String text, String type) {
        if (text == null) return null;
        List<Stat> found = statByKey.get(statKey(text));
        if (found == null) return null;
        for (Stat s : found) for (String id : s.ids) if (id.startsWith(type + ".")) return s;
        return found.get(0);
    }

    /** 給「更正」畫面用的搜尋：完全相同 → 包含 → 字元重疊多的排前面。 */
    List<Item> searchItems(String query, int limit) {
        String q = nameKey(query);
        Map<Item, Integer> scored = new LinkedHashMap<>();
        for (Item item : items) {
            int s = Math.max(score(item.key, q), score(item.englishKey, q));
            if (s > 0) scored.put(item, s);
        }
        return top(scored, limit);
    }

    List<Stat> searchStats(String query, int limit) {
        String q = statKey(query);
        Map<Stat, Integer> scored = new LinkedHashMap<>();
        for (Stat stat : stats) {
            int s = score(stat.key, q);
            if (s > 0) scored.put(stat, s);
        }
        return top(scored, limit);
    }

    static int score(String word, String query) {
        if (query.isEmpty() || word.isEmpty()) return 0;
        if (word.equals(query)) return 10000;
        if (word.contains(query)) return 5000 - word.length();
        int hit = 0;
        for (int i = 0; i < query.length(); i++) {
            char c = query.charAt(i);
            if (c != '#' && c != '%' && word.indexOf(c) >= 0) hit++;
        }
        int letters = query.replaceAll("[#%]", "").length();
        if (letters == 0 || hit * 2 < letters) return 0;
        return hit * 100 / letters * 10 - word.length();
    }

    private static <T> List<T> top(Map<T, Integer> scored, int limit) {
        List<Map.Entry<T, Integer>> list = new ArrayList<>(scored.entrySet());
        list.sort((a, b) -> b.getValue() - a.getValue());
        List<T> out = new ArrayList<>();
        for (int i = 0; i < list.size() && out.size() < limit; i++) out.add(list.get(i).getKey());
        return out;
    }
}
