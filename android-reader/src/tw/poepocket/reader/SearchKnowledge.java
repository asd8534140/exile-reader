package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The offline search lexicon (built by tools/train/export_lexicon.py):
 * <ul>
 * <li>assets/itemdb/search-knowledge.tsv(.gz): alias TAB trade stat id TAB label TAB weight. One alias may point to several
 *     stats; the parser picks only when one clearly outweighs the rest, otherwise it asks.</li>
 * <li>assets/itemdb/stat-catalog.tsv(.gz): id TAB kind TAB official Chinese text TAB common — every searchable gear stat.</li>
 * </ul>
 * Built-in words and words the player taught always win; the lexicon only adds. Free and offline at run time.
 */
final class SearchKnowledge {
    /** One stat an alias can mean. weight: 100 hand-picked, N independent AI requests, 3 official wording. */
    static final class Cand {
        final String id, label;
        final int weight;
        Cand(String id, String label, int weight) {this.id = id; this.label = label; this.weight = weight;}
    }

    private static volatile Map<String, List<Cand>> words = new LinkedHashMap<>();   // normalised alias → candidates, best first
    private static volatile Map<String, String> catalog = new HashMap<>();           // id → official Chinese text
    private static volatile Map<String, String> catalogEn = new HashMap<>();         // id → official English text
    private static volatile Map<String, Boolean> commonIds = new HashMap<>();
    private static volatile int maxLen = 0;

    private SearchKnowledge() {}

    /** Legacy view: the best candidate per alias, as {id, label}. */
    static Map<String, String[]> all() {
        Map<String, String[]> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<Cand>> e : words.entrySet()) out.put(e.getKey(), new String[]{e.getValue().get(0).id, e.getValue().get(0).label});
        return out;
    }

    static List<Cand> lookup(String normalizedAlias) {return words.get(normalizedAlias);}

    static int maxAliasLength() {return maxLen;}

    static boolean hasWords() {return !words.isEmpty();}

    /** {id, label, ""} for a stat the lexicon knows (catalog first, then any alias row), else null. */
    static String[] stat(String id) {
        String zh = catalog.get(id);
        if (zh != null) return new String[]{id, zh, ""};
        for (List<Cand> list : words.values()) for (Cand c : list) if (c.id.equals(id)) return new String[]{id, c.label, ""};
        return null;
    }

    static boolean knows(String id) {return catalog.containsKey(id);}

    static Map<String, String> catalogZh() {return catalog;}

    static Map<String, String> catalogEn() {return catalogEn;}

    static boolean isCommon(String id) {return commonIds.containsKey(id);}

    /** Every alias of every stat, for the fuzzy index: id → alias list. */
    static Map<String, List<String>> aliasesById() {
        Map<String, List<String>> out = new HashMap<>();
        for (Map.Entry<String, List<Cand>> e : words.entrySet())
            for (Cand c : e.getValue()) out.computeIfAbsent(c.id, k -> new ArrayList<>()).add(e.getKey());
        return out;
    }

    static void install(InputStream tsv) throws IOException {
        Map<String, List<Cand>> out = new LinkedHashMap<>();
        int longest = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(AssetStreams.text(tsv), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] f = line.split("\t", -1);
                if (f.length < 3 || f[0].trim().length() < 2 || !f[1].matches("(explicit|pseudo|implicit)\\.[A-Za-z0-9_|]+")) continue;
                String key = TradeFinder.fold(TradeFinder.norm(f[0]));
                if (key.length() < 2 || TradeFinder.isBuiltIn(key)) continue;   // never override what the parser already knows
                int weight = 1;
                if (f.length > 3) {
                    String w = f[3].trim();
                    if (w.matches("\\d+")) weight = Integer.parseInt(w);
                    else if (w.equals("seed") || w.startsWith("curated")) weight = 100;
                    else if (w.equals("name")) weight = 3;
                }
                List<Cand> list = out.computeIfAbsent(key, k -> new ArrayList<>(1));
                boolean dup = false;
                for (Cand c : list) if (c.id.equals(f[1].trim())) dup = true;
                if (!dup) list.add(new Cand(f[1].trim(), f[2].trim(), weight));
                longest = Math.max(longest, key.length());
            }
        }
        for (List<Cand> list : out.values()) if (list.size() > 1) list.sort((a, b) -> b.weight - a.weight);
        words = out;
        maxLen = longest;
    }

    static void installCatalog(InputStream tsv) throws IOException {
        Map<String, String> out = new HashMap<>(), en = new HashMap<>();
        Map<String, Boolean> common = new HashMap<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(AssetStreams.text(tsv), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] f = line.split("\t", -1);
                if (f.length >= 3) out.put(f[0], f[2]);
                if (f.length >= 5) en.put(f[0], f[4]);
                if (f.length >= 4 && f[3].equals("1")) common.put(f[0], Boolean.TRUE);
            }
        }
        catalog = out;
        catalogEn = en;
        commonIds = common;
    }
}
