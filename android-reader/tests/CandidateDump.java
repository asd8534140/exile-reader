package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** For every case: the parser's own result and its candidate stats (input of the hybrid AI second opinion).
 *  java ... CandidateDump items.ndjson aliases.tsv knowledge.tsv.gz cases.jsonl out.jsonl [max-candidates] */
public final class CandidateDump {
    public static void main(String[] args) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(args[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(args[0]));
        SearchKnowledge.install(new java.io.FileInputStream(args[2]));
        SearchKnowledge.installCatalog(new java.io.FileInputStream(new java.io.File(new java.io.File(args[2]).getParentFile(), "stat-catalog.tsv.gz")));
        int max = args.length > 5 ? Integer.parseInt(args[5]) : 30;
        StringBuilder out = new StringBuilder();
        for (String line : Files.readAllLines(Path.of(args[3]))) {
            if (line.isEmpty()) continue;
            JSONObject c = new JSONObject(line);
            String text = c.getString("text");
            String find = TradeFinder.isFindRequest(text) ? text : "找 " + text;
            TradeFinder.Plan plan = TradeFinder.parse(find, items);
            JSONArray cands = new JSONArray();
            for (String id : TradeFinder.candidateIds(find, max)) {
                String zh = SearchKnowledge.catalogZh().get(id), en = SearchKnowledge.catalogEn().get(id);
                if (zh != null) cands.put(new JSONObject().put("id", id).put("zh", zh).put("en", en == null ? "" : en));
            }
            JSONArray local = new JSONArray();
            for (TradeFinder.Condition k : plan.conditions)
                local.put(new JSONObject().put("id", k.id).put("not", k.not).put("min", k.min == null ? JSONObject.NULL : k.min).put("max", k.max == null ? JSONObject.NULL : k.max));
            c.put("candidates", cands).put("local", local);
            c.put("local_question", plan.question != null).put("local_leftover", plan.leftover);
            c.put("local_confident", plan.understood() && plan.question == null && plan.leftover.isEmpty() && !plan.unsupportedQualifier && !plan.uncertain);
            c.put("prompt", TradeFinder.aiPrompt(find, java.util.Collections.emptyList()));
            out.append(c).append('\n');
        }
        Files.writeString(Path.of(args[4]), out.toString());
    }
}
