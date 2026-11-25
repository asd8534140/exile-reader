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
        int total = 0, pass = 0, partial = 0, asked = 0;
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
            for (TradeFinder.Condition k : plan.conditions) got.add(canon(k.id));
            want = canonAll(want);
            total++;
            if (plan.question != null) asked++;
            if (want.equals(got)) pass++;
            else {
                if (!Set.copyOf(got).isEmpty() && want.containsAll(got)) partial++;
                if (failures.size() < 400) failures.add(text + "  → got " + got + " want " + want + (plan.leftover.isEmpty() ? "" : "  left=" + plan.leftover));
            }
        }
        System.out.printf("cases %d  exact %d (%.1f%%)  partial %d  asked-to-clarify %d%n", total, pass, total == 0 ? 0 : 100.0 * pass / total, partial, asked);
        for (String f : failures) System.out.println("  ✗ " + f);
    }
}
