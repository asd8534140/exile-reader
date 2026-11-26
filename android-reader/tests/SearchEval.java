package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Strict scorer for spec-first cases (tools/train/data/cases-*.jsonl): every stat with its number (min/max/about/none),
 * every exclusion, empty prefix/suffix, rarity, category, links, corrupted and realm must match the spec exactly.
 *   java ... SearchEval items.ndjson aliases.tsv search-knowledge.tsv.gz cases.jsonl [min-exact-percent] [--show N] [--quiet]
 * Outcomes: EXACT (all equal, nothing asked) · ASKED (the app asked the player; "ask-hit" = the right stat is among the buttons)
 * · FLAGGED (wrong, but the app said it did not understand words) · WRONG (silently different — the bad kind).
 * The test split never prints its sentences (--quiet is forced when the file name contains "test").
 */
public final class SearchEval {
    private static final Map<String, String> SAME = new HashMap<>();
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
    private static Map<String, String> twins;
    /** Stats the trade site words identically (explicit vs pseudo twin, "+#%" vs "#%") are one wish: compare by wording. */
    private static String canon(String id) {
        if (twins == null) {
            twins = new HashMap<>();
            Map<String, String> first = new HashMap<>();
            java.util.TreeMap<String, String> sorted = new java.util.TreeMap<>(SearchKnowledge.catalogZh());
            for (Map.Entry<String, String> e : sorted.entrySet()) {
                String w = e.getValue().replaceAll("[#%+＋\\s]|^此物品|增加|獲得", "");
                String f = first.putIfAbsent(w, e.getKey());
                twins.put(e.getKey(), f == null ? e.getKey() : f);
            }
        }
        String base = id.split("\\|")[0];
        String c = SAME.getOrDefault(base, base);
        return twins.getOrDefault(c, c) + (id.contains("|") ? id.substring(id.indexOf('|')) : "");
    }

    private static String key(String id, Integer min, Integer max) {return canon(id) + "|" + min + "|" + max;}

    public static void main(String[] args) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(args[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(args[0]));
        SearchKnowledge.install(new java.io.FileInputStream(args[2]));
        java.io.File cat = new java.io.File(new java.io.File(args[2]).getParentFile(), "stat-catalog.tsv.gz");
        if (cat.isFile()) SearchKnowledge.installCatalog(new java.io.FileInputStream(cat));
        double minExact = args.length > 4 && !args[4].startsWith("--") ? Double.parseDouble(args[4]) : -1;
        int show = 0;
        boolean quiet = args[3].contains("test");
        java.util.Map<String, String> aiReplies = new HashMap<>();   // sentence → the AI second opinion (JSON text)
        for (int i = 4; i < args.length; i++) {
            if (args[i].equals("--show") && i + 1 < args.length) show = Integer.parseInt(args[++i]);
            if (args[i].equals("--quiet")) quiet = true;
            if (args[i].equals("--ai") && i + 1 < args.length) {
                for (String l : Files.readAllLines(Path.of(args[++i]))) {
                    if (l.isEmpty()) continue;
                    JSONObject r = new JSONObject(l);
                    if (r.has("text") && r.has("reply")) aiReplies.put(r.getString("text"), r.getString("reply"));
                }
            }
        }
        int total = 0, exact = 0, asked = 0, askHit = 0, flagged = 0, wrong = 0, aiUsed = 0, aiExact = 0;
        Map<String, int[]> byKind = new java.util.TreeMap<>();
        List<String> lines = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(args[3]))) {
            if (line.isEmpty()) continue;
            JSONObject c = new JSONObject(line);
            String text = c.getString("text");
            if (!TradeFinder.isFindRequest(text)) text = "找 " + text;
            TradeFinder.Plan plan = TradeFinder.parse(text, items);
            boolean usedAi = false;
            if (!aiReplies.isEmpty() && !(plan.understood() && plan.question == null && plan.leftover.isEmpty() && !plan.unsupportedQualifier && !plan.uncertain)) {
                String reply = aiReplies.get(c.getString("text"));
                TradeFinder.Plan ai = reply == null ? null : TradeFinder.fromAi(reply, new ArrayList<>(), items);
                if (ai != null) {plan = ai; usedAi = true;}
            }
            Set<String> want = new HashSet<>(), got = new HashSet<>(), wantNot = new HashSet<>(), gotNot = new HashSet<>();
            JSONArray conds = c.getJSONArray("conditions");
            for (int i = 0; i < conds.length(); i++) {
                JSONObject x = conds.getJSONObject(i);
                String op = x.getString("op");
                Integer v = x.isNull("value") ? null : (int) Math.round(x.getDouble("value"));
                Integer mn = null, mx = null;
                if (op.equals("min")) mn = v;
                else if (op.equals("max")) mx = v;
                else if (op.equals("about") && v != null) {mn = (int) Math.floor(v * 0.9); mx = (int) Math.ceil(v * 1.1);}
                want.add(key(x.getString("id"), mn, mx));
            }
            JSONArray ex = c.optJSONArray("exclude");
            if (ex != null) for (int i = 0; i < ex.length(); i++) wantNot.add(canon(ex.getString(i)));
            int wantPre = c.isNull("empty_prefix") ? 0 : c.optInt("empty_prefix", 0), wantSuf = c.isNull("empty_suffix") ? 0 : c.optInt("empty_suffix", 0);
            int gotPre = 0, gotSuf = 0;
            for (TradeFinder.Condition k : plan.conditions) {
                if (k.not) {gotNot.add(canon(k.id)); continue;}
                if (k.id.equals("pseudo.pseudo_number_of_empty_prefix_mods")) {gotPre = k.min == null ? 0 : k.min; continue;}
                if (k.id.equals("pseudo.pseudo_number_of_empty_suffix_mods")) {gotSuf = k.min == null ? 0 : k.min; continue;}
                got.add(key(k.id, k.min, k.max));
            }
            boolean sameRealm = c.isNull("realm") || c.optString("realm", "").isEmpty() ? plan.realm == null : c.optString("realm").equals(plan.realm);
            Boolean wantCor = c.isNull("corrupted") ? null : c.getBoolean("corrupted");
            boolean ok = want.equals(got) && wantNot.equals(gotNot) && gotPre == wantPre && gotSuf == wantSuf && sameRealm
                && (c.optString("rarity", "").isEmpty() ? plan.rarity == null : c.optString("rarity").equals(plan.rarity))
                && (c.optString("category", "").isEmpty() ? plan.category == null : c.optString("category").equals(plan.category))
                && (c.isNull("links") ? plan.links == null : (plan.links != null && plan.links == c.optInt("links")))
                && (wantCor == null ? plan.corrupted == null : wantCor.equals(plan.corrupted));
            String diff = "";
            if (!want.equals(got)) diff += "stats,";
            if (!wantNot.equals(gotNot)) diff += "not,";
            if (gotPre != wantPre || gotSuf != wantSuf) diff += "empty,";
            if (!sameRealm) diff += "realm(" + plan.realm + "),";
            if (!(c.optString("rarity", "").isEmpty() ? plan.rarity == null : c.optString("rarity").equals(plan.rarity))) diff += "rarity(" + plan.rarity + "/" + c.optString("rarity", "") + "),";
            if (!(c.optString("category", "").isEmpty() ? plan.category == null : c.optString("category").equals(plan.category))) diff += "category(" + plan.category + "/" + c.optString("category", "") + "),";
            if (!(c.isNull("links") ? plan.links == null : (plan.links != null && plan.links == c.optInt("links")))) diff += "links,";
            if (!(wantCor == null ? plan.corrupted == null : wantCor.equals(plan.corrupted))) diff += "corrupted(" + plan.corrupted + "),";
            total++;
            boolean allCommon = true;
            for (int i = 0; i < c.getJSONArray("conditions").length(); i++) allCommon &= SearchKnowledge.isCommon(c.getJSONArray("conditions").getJSONObject(i).getString("id"));
            String kind = (allCommon ? "common " : "longtail ") + c.getJSONArray("conditions").length() + "cond" + (wantNot.isEmpty() ? "" : "+not") + (wantPre + wantSuf == 0 ? "" : "+empty");
            int[] b = byKind.computeIfAbsent(kind, k -> new int[2]);
            b[0]++;
            String outcome;
            if (plan.question != null && !ok) {
                asked++;
                boolean hit = false;
                for (String[] o : plan.question.options) for (String id : want) if (o[1].contains("[[" + id.split("\\|")[0] + "]]")) hit = true;
                if (hit) askHit++;
                outcome = "ASKED";
            } else if (ok) {exact++; b[1]++; outcome = "EXACT";}
            else if (!plan.leftover.isEmpty() || plan.unsupportedQualifier || plan.uncertain) {flagged++; outcome = "FLAGGED";}
            else {wrong++; outcome = "WRONG";}
            if (!outcome.equals("EXACT") && lines.size() < 6000)
                lines.add(outcome + " [" + diff + "]  " + text + "  → got " + got + (gotNot.isEmpty() ? "" : " not" + gotNot) + (gotPre + gotSuf > 0 ? " empty " + gotPre + "/" + gotSuf : "")
                    + " want " + want + (wantNot.isEmpty() ? "" : " not" + wantNot) + (wantPre + wantSuf > 0 ? " empty " + wantPre + "/" + wantSuf : "")
                    + (plan.leftover.isEmpty() ? "" : "  left=" + plan.leftover)
                    + (plan.question == null ? "" : "  Q=" + plan.question.text + " " + labels(plan.question))
                    + "  gold=" + goldLabels(want));
        }
        System.out.printf("cases %d  EXACT %d (%.1f%%)  asked %d (%.1f%%, right stat among buttons %d)  flagged %d (%.1f%%)  WRONG-silent %d (%.1f%%)%n", total, exact, pct(exact, total),
            asked, pct(asked, total), askHit, flagged, pct(flagged, total), wrong, pct(wrong, total));
        if (aiUsed > 0) System.out.printf("  AI second opinion used on %d cases (%.1f%%), %d of them exact (%.1f%%)%n", aiUsed, pct(aiUsed, total), aiExact, pct(aiExact, aiUsed));
        for (Map.Entry<String, int[]> e : byKind.entrySet()) System.out.printf("  %-14s %5d  exact %5d (%.1f%%)%n", e.getKey(), e.getValue()[0], e.getValue()[1], pct(e.getValue()[1], e.getValue()[0]));
        if (!quiet) for (int i = 0; i < Math.min(show, lines.size()); i++) System.out.println("  ✗ " + lines.get(i));
        if (minExact >= 0 && pct(exact, total) < minExact) {System.out.printf("FAIL: %.1f%% < required %.1f%%%n", pct(exact, total), minExact); System.exit(1);}
    }

    private static String labels(TradeFinder.Question q) {
        StringBuilder sb = new StringBuilder("[");
        for (String[] o : q.options) sb.append(o[0].length() > 24 ? o[0].substring(0, 24) : o[0]).append(" | ");
        return sb.append("]").toString();
    }

    private static String goldLabels(Set<String> want) {
        StringBuilder sb = new StringBuilder();
        for (String w : want) {String z = SearchKnowledge.catalogZh().get(w.split("\\|")[0]); sb.append(z == null ? w : (z.length() > 26 ? z.substring(0, 26) : z)).append("; ");}
        return sb.toString();
    }

    private static double pct(int a, int b) {return b == 0 ? 0 : 100.0 * a / b;}
}
