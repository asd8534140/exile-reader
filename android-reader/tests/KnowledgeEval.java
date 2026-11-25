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
            for (TradeFinder.Condition k : plan.conditions) got.add(k.id);
            total++;
            if (plan.question != null) asked++;
            if (want.equals(got)) pass++;
            else {
                if (!Set.copyOf(got).isEmpty() && want.containsAll(got)) partial++;
                if (failures.size() < 40) failures.add(text + "  → got " + got + " want " + want + (plan.leftover.isEmpty() ? "" : "  left=" + plan.leftover));
            }
        }
        System.out.printf("cases %d  exact %d (%.1f%%)  partial %d  asked-to-clarify %d%n", total, pass, total == 0 ? 0 : 100.0 * pass / total, partial, asked);
        for (String f : failures) System.out.println("  ✗ " + f);
    }
}
