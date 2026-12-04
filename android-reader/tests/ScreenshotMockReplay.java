package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 截圖查價的免費回歸測試：用「模擬的 AI 看圖回覆」（tests/fixtures/screenshot-mock/*.json）走完 App 的同一套核心
 * （分流 → 字庫比對 → AI 候選補救（也是模擬的）→ 交易查詢內容），不連網、不花 API。
 * 每個期望的交易代碼都再拿官方交易市集清單（assets/remote/trade-stats.tsv.gz）核對：代碼存在，而且官方文字和畫面原文是同一句。
 * 用法：ScreenshotMockReplay <題目資料夾> <assets/appraiser/data/poe1/> <assets/remote/trade-stats.tsv.gz>
 */
public final class ScreenshotMockReplay {
    private static int failed, passed;

    private static void check(boolean ok, String name) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) throws Exception {
        String dir = args[0], data = args[1], tsv = args[2];
        OfficialTerms zh = OfficialTerms.load(new FileInputStream(data + "cmn-Hant/items.ndjson"), new FileInputStream(data + "cmn-Hant/stats.ndjson"));
        OfficialTerms en = OfficialTerms.load(new FileInputStream(data + "en/items.ndjson"), new FileInputStream(data + "en/stats.ndjson"));
        try (FileInputStream in = new FileInputStream(tsv)) { OfficialTerms.addOfficial(zh, en, in, "replay"); }
        ShotTiers tiers = null;
        if (args.length > 3) try (FileInputStream in = new FileInputStream(args[3])) { tiers = new ShotTiers(in); }
        Map<String, String[]> official = new HashMap<>();   // id → {英文, 繁中}
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new java.util.zip.GZIPInputStream(new FileInputStream(tsv)), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                String[] f = l.split("\t", -1);
                if (f.length >= 4) official.put(f[0], new String[]{f[2], f[3]});
            }
        }
        File[] files = new File(dir).listFiles((d, n) -> n.endsWith(".json"));
        Arrays.sort(files);
        for (File file : files) {
            int before = failed;
            JSONObject t = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            String name = file.getName() + "「" + t.optString("name") + "」";
            ScreenshotVision.Reading reading = ScreenshotVision.parse(t.getJSONObject("reply").toString());
            ScreenshotPrice.Result r = ScreenshotPrice.build(reading, zh, en, new ArrayList<>(), tiers);   // 截圖查價不用學習記憶
            int aiCalls = 0;
            if (!r.missing.isEmpty()) {
                aiCalls++;
                String prompt = ScreenshotMods.prompt(r.missing);
                check(prompt.length() < 6000, name + "：給 AI 的題目只有候選（" + prompt.length() + " 字），沒有整本字庫");
                for (ScreenshotMods.Line l : r.missing) check(l.candidates.size() >= 1 && l.candidates.size() <= 5, name + "：候選 1～5 個（" + l.candidates.size() + "）");
                String answer = t.optString("aiReply", "");
                if (t.has("aiPickId")) {
                    int pick = -1;
                    for (int i = 0; i < r.missing.get(0).candidates.size(); i++)
                        if (r.missing.get(0).candidates.get(i).ids.contains(t.getString("aiPickId"))) pick = i;
                    check(pick >= 0, name + "：正確答案在 5 個候選裡");
                    answer = "{\"picks\":[{\"line\":0,\"choice\":" + pick + "}]}";
                }
                ScreenshotMods.applyPicks(r.missing, answer, zh);
            }
            ScreenshotPrice.settle(r);
            JSONObject e = t.getJSONObject("expect");
            check(r.kind.equals(e.getString("kind")), name + "：種類 " + r.kind + " 應為 " + e.getString("kind"));
            check(aiCalls == e.optInt("aiCalls", 0), name + "：呼叫 AI " + aiCalls + " 次，應為 " + e.optInt("aiCalls", 0));
            for (String[] f : new String[][]{{"category", r.category}, {"nameEn", r.nameEn}, {"nameZh", r.nameZh}, {"typeEn", r.typeEn}, {"typeZh", r.typeZh}, {"disc", r.typeDisc}}) {
                if (!e.has(f[0])) continue;
                String want = e.getString(f[0]);
                check(want.equals("*") ? f[1] != null && f[1].matches(".*[\\u3400-\\u9fff].*") : want.equals(f[1]), name + "：" + f[0] + "＝" + f[1] + "，應為 " + want);
            }
            if (e.has("itemLevel")) check(Integer.valueOf(e.getInt("itemLevel")).equals(r.itemLevel), name + "：物等 " + r.itemLevel);
            if (e.has("links")) check(Integer.valueOf(e.getInt("links")).equals(r.links) && r.linksOn, name + "：連線 " + r.links);
            if (e.has("influences")) {
                List<String> want = new ArrayList<>();
                for (int i = 0; i < e.getJSONArray("influences").length(); i++) want.add(e.getJSONArray("influences").getString(i));
                check(want.equals(r.influences) && r.influencesOn, name + "：勢力 " + r.influences);
            }
            if (e.has("unmatched")) check(r.unmatched.size() == e.getInt("unmatched"), name + "：對不到 " + r.unmatched.size() + " 條，應為 " + e.getInt("unmatched")
                + (r.unmatched.isEmpty() ? "" : "（" + r.unmatched.get(0).text + "）"));
            JSONArray rows = e.optJSONArray("rows");
            if (rows != null) {
                check(rows.length() == r.rows.size() || e.optString("kind").equals("unique"), name + "：詞綴 " + r.rows.size() + " 條，應為 " + rows.length());
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject w = rows.getJSONObject(i);
                    String id = w.getString("id");
                    ScreenshotPrice.Row got = null;
                    for (ScreenshotPrice.Row row : r.rows) if (row.condition.id.equals(id)) got = row;
                    check(got != null, name + "：要有 " + id + "（實際：" + ids(r) + "）");
                    if (got == null) continue;
                    if (w.has("on")) check(got.on == w.getBoolean("on"), name + "：" + id + " 勾選應為 " + w.getBoolean("on"));
                    if (w.has("min")) check(Integer.valueOf(w.getInt("min")).equals(got.condition.min), name + "：" + id + " 下限 " + got.condition.min + " 應為 " + w.getInt("min"));
                    if (w.has("max")) check(Integer.valueOf(w.getInt("max")).equals(got.condition.max), name + "：" + id + " 上限 " + got.condition.max + " 應為 " + w.getInt("max"));
                    if (w.has("original")) check(Integer.valueOf(w.getInt("original")).equals(got.original), name + "：" + id + " 原值 " + got.original);
                    if (w.has("noValue")) check(got.condition.min == null && got.condition.max == null && got.original == null, name + "：" + id + " 不填數值（原文沒寫數字）");
                    if (w.has("fixedText")) check(got.fixedText == w.getBoolean("fixedText"), name + "：" + id + " 固定詞＝" + got.fixedText);
                    if (w.has("group")) check(w.getString("group").equals(got.group), name + "：" + id + " 分類 " + got.group + "（" + ScreenshotPrice.typeLabel(got.group) + "）應為 " + w.getString("group"));
                    if (w.has("tiers")) check(got.tiers.size() == w.getInt("tiers"), name + "：" + id + " T 階 " + got.tiers.size() + " 階，應為 " + w.getInt("tiers"));
                    if (w.has("tier")) check(got.currentTier != null && got.currentTier.tier == w.getInt("tier"), name + "：" + id + " 目前 T" + (got.currentTier == null ? "?" : got.currentTier.tier) + "，應為 T" + w.getInt("tier"));
                    if (w.has("tierInfluence")) check(got.currentTier != null && w.getString("tierInfluence").equals(got.currentTier.influence), name + "：" + id + " 用勢力詞的 T 階");
                    if (w.has("choice")) check(w.getString("choice").equals(got.choiceLabel()), name + "：" + id + " 下拉鈕顯示「" + got.choiceLabel() + "」，應為「" + w.getString("choice") + "」");
                    if (w.has("pickTier")) {
                        Integer keepMin = got.condition.min, keepMax = got.condition.max;
                        ShotTiers.Tier chosen = null;
                        for (ShotTiers.Tier tt : got.tiers) if (tt.tier == w.getInt("pickTier")) chosen = tt;
                        check(chosen != null, name + "：" + id + " 有 T" + w.getInt("pickTier"));
                        if (chosen != null) {
                            got.pick(chosen);
                            check(Integer.valueOf(chosen.min).equals(got.condition.min) && w.getString("afterPick").equals(got.choiceLabel()), name + "：" + id + " 選 T" + chosen.tier + " → 下限 " + got.condition.min + "、顯示「" + got.choiceLabel() + "」");
                            got.lower(); check(got.choiceLabel().startsWith("≥ ") || got.choiceLabel().startsWith("T"), name + "：降一成後顯示跟著變");
                            got.any(); check(got.condition.min == null && "不限數值".equals(got.choiceLabel()), name + "：" + id + " 不限數值");
                            got.restore(); check(Integer.valueOf(got.original).equals(got.condition.min), name + "：" + id + " 還原原值");
                        }
                        got.condition.min = keepMin; got.condition.max = keepMax;
                    }
                    if (w.has("approximate")) check(got.condition.approximate == w.getBoolean("approximate"), name + "：" + id + " 標示 AI 挑的");
                    // 官方交易市集清單核對：代碼存在、文字和畫面原文同一句
                    String[] off = official.get(id);
                    check(off != null, name + "：" + id + " 在官方交易市集清單裡");
                    if (off != null && got.condition.source != null && !id.contains("pseudo")) {
                        boolean local = off[0].endsWith("(Local)");
                        check(!w.has("local") || local == w.getBoolean("local"), name + "：" + id + " 官方標示 (Local)＝" + local);
                        String screen = OfficialTerms.statKey(got.condition.source);
                        boolean same = screen.equals(OfficialTerms.statKey(StatCoverageCheck.core(off[0]))) || screen.equals(OfficialTerms.statKey(StatCoverageCheck.core(off[1])))
                            || got.negative || got.condition.approximate
                            || got.fixedText && OfficialTerms.statKey(StatCoverageCheck.core(off[0])).endsWith(screen);   // 官方寫「#% chance to …」、畫面省略 100%
                        check(same, name + "：" + id + " 官方文字「" + off[0] + "」和原文「" + got.condition.source + "」同一句");
                    }
                }
            }
            if (e.has("rowsOn")) {
                int on = 0;
                for (ScreenshotPrice.Row row : r.rows) if (row.on) on++;
                check(on == e.getInt("rowsOn"), name + "：預設勾 " + on + " 條，應為 " + e.getInt("rowsOn"));
            }
            if (e.optBoolean("optionRow")) {
                boolean option = false;
                for (ScreenshotPrice.Row row : r.rows) if (row.on && row.condition.id.indexOf('|') > 0) option = true;
                check(option, name + "：下拉選項詞綴（id|選項）有勾");
            }
            JSONObject body = ScreenshotPrice.body(r, t.optString("realm", "tw"), "online").getJSONObject("query");
            if (e.optBoolean("noStats")) check(body.getJSONArray("stats").getJSONObject(0).getJSONArray("filters").length() == 0, name + "：不帶詞綴");
            JSONArray q = e.optJSONArray("query");
            for (int i = 0; q != null && i < q.length(); i++) {
                JSONArray p = q.getJSONArray(i);
                Object want = p.get(1);
                if ("@nameZh".equals(want)) want = r.nameZh;
                Object got = path(body, p.getString(0));
                check(got != null && String.valueOf(got).equals(String.valueOf(want)), name + "：查詢 " + p.getString(0) + "＝" + got + "，應為 " + want);
            }
            // 同一份結果重新搜尋：查詢內容不變（快取的結果不會被改掉）
            check(ScreenshotPrice.body(r, t.optString("realm", "tw"), "online").getJSONObject("query").toString().equals(body.toString()), name + "：重組查詢結果相同");
            System.out.println((failed == before ? "PASS " : "     ") + name);
        }
        System.out.println(failed == 0 ? "ScreenshotMockReplay OK（" + files.length + " 題、" + passed + " 項檢查）" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }

    private static String ids(ScreenshotPrice.Result r) {
        StringBuilder b = new StringBuilder();
        for (ScreenshotPrice.Row row : r.rows) b.append(row.condition.id).append(row.on ? "✓" : "").append("(").append(row.condition.source).append(") ");
        return b.toString();
    }

    private static Object path(JSONObject o, String p) {
        Object cur = o;
        for (String k : p.split("\\.")) {
            if (!(cur instanceof JSONObject) || !((JSONObject) cur).has(k)) return null;
            cur = ((JSONObject) cur).opt(k);
        }
        return cur;
    }
}
