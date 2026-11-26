package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Scores the local parser (TradeFinder) against validated AI cases (tools/train/out/accepted-cases.jsonl).
 * Not part of run-checks.sh (needs training output). Prints accuracy and the failures worth fixing:
 *   java ... tw.poepocket.reader.KnowledgeEval items.ndjson aliases.tsv search-knowledge.tsv accepted-cases.jsonl
 * A case passes when the parser finds exactly the gold stat ids (wanted), nothing the sentence excludes,
 * and, for single-stat cases, the stated number.
 */
public final class KnowledgeEval {
    /** The trade site's pseudo stats and the plain affixes they sum are the same wish: compare them as one. */
    private static final java.util.Map<String, String> SAME = new java.util.HashMap<>();
    static {
        SAME.put("explicit.stat_3372524247", "pseudo.pseudo_total_fire_resistance");
        SAME.put("explicit.stat_4220027924", "pseudo.pseudo_total_cold_resistance");
        SAME.put("explicit.stat_1671376347", "pseudo.pseudo_total_lightning_resistance");
        SAME.put("explicit.stat_2923486259", "pseudo.pseudo_total_chaos_resistance");
        SAME.put("explicit.stat_3299347043", "pseudo.pseudo_total_life");
        SAME.put("explicit.stat_1050105434", "pseudo.pseudo_total_mana");
        SAME.put("explicit.stat_2250533757", "pseudo.pseudo_increased_movement_speed");
        SAME.put("explicit.stat_2901986750", "pseudo.pseudo_total_elemental_resistance");
        SAME.put("pseudo.pseudo_total_all_elemental_resistances", "pseudo.pseudo_total_elemental_resistance");
        SAME.put("explicit.stat_1379411836", "pseudo.pseudo_total_all_attributes");
        SAME.put("explicit.stat_3261801346", "pseudo.pseudo_total_dexterity");
        SAME.put("explicit.stat_328541901", "pseudo.pseudo_total_intelligence");
        SAME.put("explicit.stat_4080418644", "pseudo.pseudo_total_strength");
    }
    private static String canon(String id) {return SAME.getOrDefault(id, id);}
    private static Set<String> canonAll(Set<String> ids) {Set<String> out = new HashSet<>(); for (String i : ids) out.add(canon(i)); return out;}

    public static void main(String[] args) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(args[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(args[0]));
        SearchKnowledge.install(new java.io.FileInputStream(args[2]));
        java.io.File catalogFile = new java.io.File(new java.io.File(args[2]).getParentFile(), "stat-catalog.tsv.gz");
        if (catalogFile.isFile()) SearchKnowledge.installCatalog(new java.io.FileInputStream(catalogFile));
        int total = 0, pass = 0, partial = 0, asked = 0;
        java.util.Map<String, Integer> bucketTotal = new java.util.TreeMap<>(), bucketPass = new java.util.HashMap<>();
        List<String> failures = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(args[3]))) {
            if (line.isEmpty()) continue;
            JSONObject c = new JSONObject(line);
            String text = c.getString("text");
            if (!TradeFinder.isFindRequest(text)) text = "找 " + text;
            TradeFinder.Plan plan = TradeFinder.parse(text, items);
            Set<String> want = new HashSet<>(), got = new HashSet<>();
            JSONArray conds = c.getJSONArray("conditions");
            for (int i = 0; i < conds.length(); i++) {
                JSONObject x = conds.getJSONObject(i);
                if (!x.getString("op").equals("none")) want.add(x.getString("id"));
            }
            Set<String> gotNot = new HashSet<>(), wantNot = new HashSet<>();
            JSONArray ex = c.optJSONArray("exclude");
            if (ex != null) for (int i = 0; i < ex.length(); i++) wantNot.add(canon(ex.getString(i)));
            int wantPre = c.isNull("empty_prefix") ? 0 : c.optInt("empty_prefix", 0), wantSuf = c.isNull("empty_suffix") ? 0 : c.optInt("empty_suffix", 0);
            int gotPre = 0, gotSuf = 0;
            for (TradeFinder.Condition k : plan.conditions) {
                if (k.not) {gotNot.add(canon(k.id));continue;}
                if (k.id.equals("pseudo.pseudo_number_of_empty_prefix_mods")) {gotPre = k.min == null ? 0 : k.min;continue;}
                if (k.id.equals("pseudo.pseudo_number_of_empty_suffix_mods")) {gotSuf = k.min == null ? 0 : k.min;continue;}
                got.add(canon(k.id));
            }
            want = canonAll(want);
            boolean extrasOk = gotNot.equals(wantNot) && gotPre == wantPre && gotSuf == wantSuf
                && (!c.has("rarity") || (c.optString("rarity", "").isEmpty() ? plan.rarity == null : c.optString("rarity").equals(plan.rarity)))
                && (!c.has("category") || (c.optString("category", "").isEmpty() ? plan.category == null : c.optString("category").equals(plan.category)))
                && (!c.has("links") || (c.isNull("links") ? plan.links == null : (plan.links != null && plan.links == c.optInt("links"))));
            // fields the case does not label (single-stat cases carry no rarity/category/links) are not scored
            String kind = c.optString("kind");
            bucketTotal.merge(kind + (wantNot.isEmpty() ? "" : "+not") + (wantPre + wantSuf == 0 ? "" : "+empty"), 1, Integer::sum);
            total++;
            if (plan.question != null) asked++;
            if (want.equals(got) && extrasOk) {pass++;bucketPass.merge(kind + (wantNot.isEmpty() ? "" : "+not") + (wantPre + wantSuf == 0 ? "" : "+empty"), 1, Integer::sum);}
            else {
                if (!Set.copyOf(got).isEmpty() && want.containsAll(got)) partial++;
                if (failures.size() < 4000) failures.add(text + "  → got " + got + " want " + want + (plan.leftover.isEmpty() ? "" : "  left=" + plan.leftover));
            }
        }
        System.out.printf("cases %d  exact %d (%.1f%%)  partial %d  asked-to-clarify %d%n", total, pass, total == 0 ? 0 : 100.0 * pass / total, partial, asked);
        for (java.util.Map.Entry<String, Integer> b : bucketTotal.entrySet())
            System.out.printf("  %-24s %4d  exact %4d (%.1f%%)%n", b.getKey(), b.getValue(), bucketPass.getOrDefault(b.getKey(), 0), 100.0 * bucketPass.getOrDefault(b.getKey(), 0) / b.getValue());
        if (args.length <= 4) for (String f : failures) System.out.println("  ✗ " + f);
        if (args.length > 4) {   // regression guard: KnowledgeEval ... cases.jsonl MIN_EXACT_PERCENT
            double min = Double.parseDouble(args[4]);
            if (total == 0 || 100.0 * pass / total < min) {System.out.printf("FAIL: %.1f%% < required %.1f%%%n", total == 0 ? 0 : 100.0 * pass / total, min);System.exit(1);}
        }
    }
}
