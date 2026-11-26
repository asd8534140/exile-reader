package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.json.JSONObject;

/** Writes the trade search bodies the parser builds for a sample of cases (input of tools/train/trade_verify.py).
 *  java ... TradeBodies items.ndjson aliases.tsv knowledge.tsv.gz cases.jsonl out.jsonl [every-nth] */
public final class TradeBodies {
    public static void main(String[] args) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(args[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(args[0]));
        SearchKnowledge.install(new java.io.FileInputStream(args[2]));
        java.io.File cat = new java.io.File(new java.io.File(args[2]).getParentFile(), "stat-catalog.tsv.gz");
        if (cat.isFile()) SearchKnowledge.installCatalog(new java.io.FileInputStream(cat));
        int every = args.length > 5 ? Integer.parseInt(args[5]) : 1, n = 0;
        StringBuilder out = new StringBuilder();
        for (String line : Files.readAllLines(Path.of(args[3]))) {
            if (line.isEmpty() || n++ % every != 0) continue;
            String text = new JSONObject(line).getString("text");
            TradeFinder.Plan plan = TradeFinder.parse(TradeFinder.isFindRequest(text) ? text : "找 " + text, items);
            if (plan.conditions.isEmpty()) continue;
            for (String realm : new String[]{"tw", "intl"})
                out.append(new JSONObject().put("text", text).put("realm", realm).put("body", TradeFinder.request(plan, realm)).toString()).append('\n');
        }
        Files.writeString(Path.of(args[4]), out.toString());
    }
}
