package tw.poepocket.reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.json.JSONArray;
import org.json.JSONObject;

/** 智慧搜尋考試用：把每一題丟進 App 真正的本機解析核心（BuildShopping → TradeFinder.parse → TradeFinder.request），
 *  輸出解析結果、未辨識文字、待確認項目與實際交易 JSON。不呼叫網路、不呼叫付費 AI、不給答案（出題與批改由 GPT 負責）。
 *  java ... ExamRunner items.ndjson aliases.tsv search-knowledge.tsv.gz build-shopping.json questions.jsonl version commit answers.jsonl
 *  每行題目：{"id":"r1-001","sentence":"…","realm":"tw|intl（可省略）"}  */
public final class ExamRunner {
    static JSONObject plan(TradeFinder.Plan p, String realm) throws Exception {
        JSONObject o = new JSONObject();
        JSONArray conds = new JSONArray();
        for (TradeFinder.Condition c : p.conditions) {
            JSONObject j = new JSONObject().put("id", c.id).put("label", TradeFinder.scrub(c.label)).put("not", c.not).put("or_group", c.orGroup).put("describe", TradeFinder.scrub(c.describe()));
            j.put("min", c.dmin != null ? (Object) c.dmin : c.min == null ? JSONObject.NULL : c.min).put("max", c.dmax != null ? (Object) c.dmax : c.max == null ? JSONObject.NULL : c.max);
            conds.put(j);
        }
        o.put("conditions", conds);
        o.put("category", p.category == null ? JSONObject.NULL : p.category);
        o.put("base", p.baseName == null ? JSONObject.NULL : p.baseName);
        o.put("base_ref", p.baseRef == null ? JSONObject.NULL : p.baseRef);
        o.put("unique", p.unique == null ? JSONObject.NULL : p.unique.name);
        o.put("other", p.other == null ? JSONObject.NULL : p.other.slug);
        o.put("rarity", p.rarity == null ? JSONObject.NULL : p.rarity);
        o.put("links", p.links == null ? JSONObject.NULL : p.links);
        o.put("corrupted", p.corrupted == null ? JSONObject.NULL : p.corrupted);
        o.put("leftover", p.leftover);
        o.put("uncertain", p.uncertain);
        o.put("unsupported_qualifier", p.unsupportedQualifier);
        o.put("understood", p.understood());
        if (p.question != null) {
            JSONArray opts = new JSONArray();
            for (String[] op : p.question.options) opts.put(new JSONObject().put("label", TradeFinder.scrub(op[0])).put("sentence", op[1]));
            o.put("question", new JSONObject().put("text", TradeFinder.scrub(p.question.text)).put("options", opts));
        } else o.put("question", JSONObject.NULL);
        // the app does not send silently when something is unexplained or ambiguous
        String clash = TradeFinder.conflict(p);
        o.put("conflict", clash == null ? JSONObject.NULL : TradeFinder.scrub(clash));
        JSONArray sug = new JSONArray();
        for (String[] x : TradeFinder.suggestions(p.leftover, p.source)) sug.put(new JSONObject().put("label", x[0]).put("sentence", x[1]));
        o.put("suggestions", sug);
        boolean confirm = !p.understood() || !p.leftover.isEmpty() || p.question != null || p.uncertain || clash != null;
        o.put("needs_confirmation", confirm);
        o.put("send_allowed", !confirm);
        if (p.understood() && !p.priceOnly()) o.put("request", TradeFinder.request(p, realm));
        return o;
    }

    public static void main(String[] a) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(a[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(a[0]));
        SearchKnowledge.install(new java.io.FileInputStream(a[2]));
        SearchKnowledge.installCatalog(new java.io.FileInputStream(new java.io.File(new java.io.File(a[2]).getParentFile(), "stat-catalog.tsv.gz")));
        BuildShopping shop = BuildShopping.load(new java.io.FileInputStream(a[3]));
        java.util.List<String> lines = Files.readAllLines(Paths.get(a[4]), StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder();
        int n = 0;
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) continue;
            JSONObject q = new JSONObject(line);
            String sentence = q.getString("sentence");
            JSONObject r = new JSONObject().put("id", q.optString("id", "q" + (++n))).put("sentence", sentence)
                .put("core_version", a[5]).put("core_commit", a[6]);
            try {
                BuildShopping.Match build = null;
                try {build = shop.match(sentence);} catch (RuntimeException ignore) {}
                if (build != null) {
                    r.put("route", "build-shopping").put("build_question", TradeFinder.scrub(build.question));
                    JSONArray ch = new JSONArray();
                    for (String[] c : build.choices) ch.put(new JSONObject().put("label", c[0]).put("sentence", c[1]));
                    r.put("choices", ch).put("send_allowed", false);
                    if (!build.choices.isEmpty() && build.options.isEmpty()) {
                        String first = null;
                        for (String[] c : build.choices) if (!c[1].equals("正火頭")) first = c[1];
                        if (first != null) {
                            TradeFinder.Plan fp = TradeFinder.parse(first, items);
                            r.put("fallback_plan", plan(fp, fp.realm != null ? fp.realm : q.optString("realm", "tw")));
                        }
                    }
                    JSONArray opts = new JSONArray();
                    for (BuildShopping.Option op : build.options) {
                        String realm = op.plan.realm == null ? q.optString("realm", "tw") : op.plan.realm;
                        opts.put(new JSONObject().put("id", op.id).put("label", TradeFinder.scrub(op.label)).put("note", TradeFinder.scrub(op.note)).put("realm", realm).put("plan", plan(op.plan, realm)));
                    }
                    r.put("options", opts);
                } else {
                    TradeFinder.Plan p = TradeFinder.parse(sentence, items);
                    String realm = p.realm != null ? p.realm : q.optString("realm", "tw");
                    r.put("route", "smart-search").put("realm", realm).put("plan", plan(p, realm));
                    if (p.understood() && !p.priceOnly()) r.put("request_other_realm", TradeFinder.request(p, "tw".equals(realm) ? "intl" : "tw"));
                }
            } catch (RuntimeException e) {
                r.put("route", "error").put("error", e.toString());
            }
            out.append(r.toString()).append('\n');
        }
        Files.write(Paths.get(a[7]), out.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println("exam: " + (out.toString().split("\n").length) + " answers → " + a[7]);
    }
}
