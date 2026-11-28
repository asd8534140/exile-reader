package tw.poepocket.reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.json.JSONArray;
import org.json.JSONObject;

/** 教學聊天室的離線驗證工具（不連網、不付費）：用 App 真正的解析核心做三件事。
 *  java ... TeachVerify items.ndjson aliases.tsv search-knowledge.tsv.gz < request.json > response.json
 *  action=parse      {"sentence"}                     → ExamRunner.plan（含 leftover／question）
 *  action=candidates {"term","sentence"?}             → 官方詞綴候選 [{id,zh,en}]（來自 App 的詞綴目錄與相似度索引）
 *  action=check      {"rule":{t,k,v,l},"examples":[{"sentence","expect":{"stat":id|"rarity":..|"category":..}}]}
 *                    → 規則本身驗證（官方 ID／選項存在、不與內建詞衝突）＋範例句在安裝規則後的解析結果 */
public final class TeachVerify {
    public static void main(String[] a) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(a[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(a[0]));
        SearchKnowledge.install(new java.io.FileInputStream(a[2]));
        SearchKnowledge.installCatalog(new java.io.FileInputStream(new java.io.File(new java.io.File(a[2]).getParentFile(), "stat-catalog.tsv.gz")));
        JSONObject req = new JSONObject(new String(System.in.readAllBytes(), StandardCharsets.UTF_8));
        JSONObject out = new JSONObject();
        switch (req.getString("action")) {
            case "parse": {
                TradeFinder.Plan p = TradeFinder.parse(req.getString("sentence"), items);
                out.put("plan", ExamRunner.plan(p, p.realm != null ? p.realm : "tw"));
                break;
            }
            case "candidates": {
                JSONArray list = new JSONArray();
                String q = req.optString("sentence", req.getString("term"));
                for (String id : TradeFinder.candidateIds(q, 12)) {
                    String zh = SearchKnowledge.catalogZh().get(id), en = SearchKnowledge.catalogEn().get(id);
                    list.put(new JSONObject().put("id", id).put("zh", zh == null ? "" : zh).put("en", en == null ? "" : en));
                }
                out.put("stats", list);
                JSONArray rar = new JSONArray(), cat = new JSONArray();
                for (String[] r : TradeFinder.RARITIES) rar.put(new JSONObject().put("option", r[0]).put("label", r[1]));
                for (String[] c : TradeFinder.CATEGORIES) cat.put(new JSONObject().put("option", c[0]).put("label", c[1]));
                out.put("rarities", rar).put("categories", cat);
                break;
            }
            case "check": {
                JSONObject rule = req.getJSONObject("rule");
                String text = rule.optString("t"), kind = rule.optString("k"), value = rule.optString("v");
                JSONArray problems = new JSONArray();
                String why = LearnedTerms.refuse(text);
                if (why != null) problems.put("term: " + why);
                boolean known;
                switch (kind) {
                    case "stat": known = SearchKnowledge.stat(value) != null; for (String[] s : TradeFinder.STATS) if (s[0].equals(value)) known = true; break;
                    case "rarity": known = false; for (String[] r : TradeFinder.RARITIES) if (r[0].equals(value)) known = true; break;
                    case "category": known = false; for (String[] c : TradeFinder.CATEGORIES) if (c[0].equals(value)) known = true; break;
                    case "ignore": known = true; break;
                    default: known = false;
                }
                if (!known) problems.put("value: 官方清單沒有 " + kind + " 「" + value + "」");
                JSONObject one = new JSONObject().put("v", LearnedTerms.VERSION).put("terms", new JSONArray().put(
                    new JSONObject().put("t", text).put("k", kind).put("v", value).put("l", rule.optString("l"))));
                LearnedTerms.install(LearnedTerms.parse(one.toString()));
                if (LearnedTerms.all().isEmpty() && problems.length() == 0) problems.put("rule: App 的規則格式拒絕這條");
                JSONArray results = new JSONArray();
                JSONArray ex = req.optJSONArray("examples");
                for (int i = 0; ex != null && i < ex.length(); i++) {
                    JSONObject e = ex.getJSONObject(i), want = e.optJSONObject("expect");
                    TradeFinder.Plan p = TradeFinder.parse(e.getString("sentence"), items);
                    boolean ok = true;
                    StringBuilder note = new StringBuilder();
                    if (want != null && want.has("stat") && p.conditions.stream().noneMatch(c -> c.id.equals(want.getString("stat")))) {ok = false; note.append(" 沒有條件 ").append(want.getString("stat"));}
                    if (want != null && want.has("rarity") && !want.getString("rarity").equals(p.rarity)) {ok = false; note.append(" rarity=").append(p.rarity);}
                    if (want != null && want.has("category") && !want.getString("category").equals(p.category)) {ok = false; note.append(" category=").append(p.category);}
                    if (!p.leftover.isEmpty()) {ok = false; note.append(" leftover=").append(p.leftover);}
                    results.put(new JSONObject().put("sentence", e.getString("sentence")).put("ok", ok).put("note", note.toString().trim()).put("plan", ExamRunner.plan(p, "tw")));
                }
                out.put("problems", problems).put("examples", results).put("rule_ok", problems.length() == 0);
                break;
            }
            default: out.put("error", "unknown action");
        }
        System.out.write(out.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println();
    }
}
