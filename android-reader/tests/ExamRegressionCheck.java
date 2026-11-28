package tw.poepocket.reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** 永久回歸：exam/regression/*.jsonl（考試錯題，由批改老師的正解整理成「通則式」期望，不針對單句寫死答案）。
 *  每行 {"id","sentence","realm"?,"expect":{ conditions:[{id,min,max,not}], base, category, unique, rarity, links, corrupted,
 *  leftover_empty, leftover_contains, needs_confirmation, build_options }}（未寫的欄位不檢查；conditions 要完全一致）。
 *  java ... ExamRegressionCheck items aliases knowledge build-shopping.json exam/regression  */
public final class ExamRegressionCheck {
    static int failures, total;

    static boolean same(Object a, Object b) {
        if (a == null || JSONObject.NULL.equals(a)) return b == null || JSONObject.NULL.equals(b);
        return a.toString().equals(String.valueOf(b));
    }

    public static void main(String[] a) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(a[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(a[0]));
        SearchKnowledge.install(new java.io.FileInputStream(a[2]));
        SearchKnowledge.installCatalog(new java.io.FileInputStream(new java.io.File(new java.io.File(a[2]).getParentFile(), "stat-catalog.tsv.gz")));
        BuildShopping shop = BuildShopping.load(new java.io.FileInputStream(a[3]));
        String pack = System.getenv("LEARNED_PACK");   // optional: a candidate rule pack to test against every regression case
        if (pack != null && !pack.isEmpty()) LearnedTerms.install(LearnedTerms.parse(new String(Files.readAllBytes(java.nio.file.Paths.get(pack)), StandardCharsets.UTF_8)));
        java.io.File[] files = new java.io.File(a[4]).listFiles((d, n) -> n.endsWith(".jsonl"));
        if (files == null) {System.out.println("no regression files"); return;}
        java.util.Arrays.sort(files);
        for (java.io.File f : files) for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            JSONObject c = new JSONObject(line), e = c.getJSONObject("expect");
            String s = c.getString("sentence"), id = c.optString("id", s);
            total++;
            StringBuilder why = new StringBuilder();
            BuildShopping.Match build = null;
            try {build = shop.match(s);} catch (RuntimeException ignore) {}
            if (e.has("build_options")) {
                int n = build == null ? 0 : build.options.size();
                if (n != e.getInt("build_options")) why.append(" build_options=").append(n);
                if (build != null && e.has("build_corrupted"))
                    for (BuildShopping.Option op : build.options) if (!java.util.Objects.equals(op.plan.corrupted, e.getBoolean("build_corrupted"))) why.append(" corrupted not applied to ").append(op.id);
                if (build != null && e.has("build_choices")) {
                    JSONArray w = e.getJSONArray("build_choices");
                    for (int i = 0; i < w.length(); i++) {
                        boolean found = false;
                        for (String[] ch : build.choices) if (ch[1].equals(w.getString(i))) found = true;
                        if (!found) why.append(" missing choice ").append(w.getString(i));
                    }
                }
                if (build != null && e.has("build_fallback_conditions")) {   // the plain-search fallback keeps the player's own conditions
                    String fb = null;
                    for (String[] ch : build.choices) if (!ch[1].equals("正火頭")) fb = ch[1];
                    TradeFinder.Plan fp = fb == null ? null : TradeFinder.parse(fb, items);
                    JSONArray w = e.getJSONArray("build_fallback_conditions");
                    for (int i = 0; i < w.length(); i++) {
                        boolean found = false;
                        if (fp != null) for (TradeFinder.Condition x : fp.conditions)
                            if (x.id.equals(w.getJSONObject(i).getString("id")) && (!w.getJSONObject(i).has("min") || (x.min != null && x.min == w.getJSONObject(i).getInt("min")))) found = true;
                        if (!found) why.append(" fallback lost ").append(w.getJSONObject(i).getString("id"));
                    }
                }
                if (build != null && e.optBoolean("build_blocks_plain", false) && !build.options.isEmpty()) why.append(" should not offer presets");
            } else {
                if (build != null) why.append(" routed to build-shopping");
                TradeFinder.Plan p = TradeFinder.parse(s, items);
                String realm = p.realm != null ? p.realm : c.optString("realm", "tw");
                JSONObject got = ExamRunner.plan(p, realm);
                for (String k : new String[]{"base", "category", "unique", "rarity", "links", "corrupted"})
                    if (e.has(k) && !same(e.get(k), got.get(k))) why.append(' ').append(k).append('=').append(got.get(k));
                if (e.optBoolean("leftover_empty", false) && !p.leftover.isEmpty()) why.append(" leftover=").append(p.leftover);
                if (e.has("leftover_contains") && !p.leftover.contains(e.getString("leftover_contains"))) why.append(" leftover=").append(p.leftover);
                if (e.has("conflict") && e.getBoolean("conflict") != (TradeFinder.conflict(p) != null)) why.append(" conflict=").append(TradeFinder.conflict(p));
                if (e.has("question") && e.getBoolean("question") != (p.question != null)) why.append(" question=").append(p.question != null);
                if (e.has("suggest_contains")) {
                    boolean found = false;
                    for (String[] x : TradeFinder.suggestions(p.leftover, p.source)) if (x[0].contains(e.getString("suggest_contains"))) found = true;
                    if (!found) why.append(" no suggestion ").append(e.getString("suggest_contains"));
                }
                if (e.has("needs_confirmation") && e.getBoolean("needs_confirmation") != got.getBoolean("needs_confirmation")) why.append(" needs_confirmation=").append(got.getBoolean("needs_confirmation"));
                if (e.has("conditions")) {
                    Set<String> want = new HashSet<>(), have = new HashSet<>();
                    JSONArray w = e.getJSONArray("conditions");
                    for (int i = 0; i < w.length(); i++) {JSONObject x = w.getJSONObject(i); boolean dec = x.getString("id").startsWith("weapon."); want.add(x.getString("id") + "|" + (x.has("min") ? (dec ? (Object) x.getDouble("min") : x.get("min")) : "-") + "|" + (x.has("max") ? (dec ? (Object) x.getDouble("max") : x.get("max")) : "-") + "|" + x.optBoolean("not", false) + "|" + x.optBoolean("or", false));}
                    for (TradeFinder.Condition x : p.conditions) have.add(x.id + "|" + (x.dmin != null ? x.dmin : x.min == null ? "-" : x.min) + "|" + (x.dmax != null ? x.dmax : x.max == null ? "-" : x.max) + "|" + x.not + "|" + (x.orGroup > 0));
                    if (!want.equals(have)) why.append(" conditions=").append(have);
                }
            }
            if (why.length() > 0) {failures++; System.out.println("  FAIL " + id + " 「" + s + "」" + why);}
        }
        System.out.println(failures == 0 ? "PASS: exam regression " + total + " cases" : "FAILED: exam regression " + failures + "/" + total);
        if (failures > 0) System.exit(1);
    }
}
