package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Dumps what the parser could not place for each training case (input of tools/train/mine_aliases.py). */
public final class KnowledgeMine {
    public static void main(String[] args) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(args[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(args[0]));
        SearchKnowledge.install(new java.io.FileInputStream(args[2]));
        java.io.File catalogFile = new java.io.File(new java.io.File(args[2]).getParentFile(), "stat-catalog.tsv.gz");
        if (catalogFile.isFile()) SearchKnowledge.installCatalog(new java.io.FileInputStream(catalogFile));
        for (String line : Files.readAllLines(Path.of(args[3]))) {
            if (line.isEmpty()) continue;
            JSONObject c = new JSONObject(line);
            String text = c.getString("text");
            if (!TradeFinder.isFindRequest(text)) text = "找 " + text;
            TradeFinder.Plan plan = TradeFinder.parse(text, items);
            Set<String> got = new HashSet<>(), want = new HashSet<>();
            for (TradeFinder.Condition k : plan.conditions) if (!k.not) got.add(k.id);
            JSONArray conds = c.getJSONArray("conditions");
            for (int i = 0; i < conds.length(); i++) if (!conds.getJSONObject(i).getString("op").equals("none")) want.add(conds.getJSONObject(i).getString("id"));
            JSONObject out = new JSONObject();
            out.put("text", TradeFinder.fold(c.getString("text")).toLowerCase());
            out.put("leftover", plan.leftover);
            out.put("got", new JSONArray(got));
            out.put("want", new JSONArray(want));
            out.put("n", conds.length());
            System.out.println(out);
        }
    }
}
