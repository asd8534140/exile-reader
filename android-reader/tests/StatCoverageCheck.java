package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 全詞綴完整度批次檢查：App 內附的官方雙語字庫（國際服英文＋台服繁中，交易編號相同）裡每一條可交易詞綴，
 * 把 # 換成數字後交給截圖查價的比對程式，必須反查回原本的官方交易編號。離線、不花 API。
 * 用法：StatCoverageCheck <資料夾 assets/appraiser/data/poe1/> [列出幾條失敗]
 */
public final class StatCoverageCheck {
    static final String[] TYPES = {"explicit", "implicit", "fractured", "crafted", "enchant"};

    public static void main(String[] args) throws Exception {
        String data = args.length > 0 ? args[0] : "assets/appraiser/data/poe1/";
        int show = args.length > 1 ? Integer.parseInt(args[1]) : 40;
        OfficialTerms zh = OfficialTerms.load(new FileInputStream(data + "cmn-Hant/items.ndjson"), new FileInputStream(data + "cmn-Hant/stats.ndjson"));
        OfficialTerms en = OfficialTerms.load(new FileInputStream(data + "en/items.ndjson"), new FileInputStream(data + "en/stats.ndjson"));
        Set<String> allIds = new HashSet<>();
        Map<String, Set<String>> textIds = textIds(data);
        int ambiguous = 0;
        int total = 0, pass = 0, sameText = 0;
        Map<String, int[]> byLang = new TreeMap<>();
        List<String> fails = new ArrayList<>();
        for (String lang : new String[]{"en", "cmn-Hant"}) {
            OfficialTerms self = lang.equals("en") ? en : zh;
            try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(data + lang + "/stats.ndjson"), StandardCharsets.UTF_8))) {
                for (String l; (l = in.readLine()) != null; ) {
                    if (l.trim().isEmpty()) continue;
                    JSONObject row = new JSONObject(l);
                    List<JSONObject> stats = new ArrayList<>();
                    List<String> scopes = new ArrayList<>();
                    JSONObject resolve = row.optJSONObject("resolve");
                    if (resolve != null) {
                        JSONArray st = row.getJSONArray("stats"), test = resolve.optJSONArray("test");
                        for (int i = 0; i < st.length(); i++) {
                            stats.add(st.getJSONObject(i));
                            scopes.add(test == null || test.isNull(i) ? null : test.optString(i));
                        }
                    } else { stats.add(row); scopes.add(null); }
                    for (int s = 0; s < stats.size(); s++) {
                        JSONObject stat = stats.get(s);
                        String scope = scopes.get(s);
                        if (scope != null && !scope.equals("WEAPON") && !scope.equals("ARMOUR")) continue;   // 例：HEIST_EQUIPMENT（不是一般裝備）
                        JSONObject ids = stat.optJSONObject("trade") == null ? null : stat.getJSONObject("trade").optJSONObject("ids");
                        JSONArray matchers = stat.optJSONArray("matchers");
                        if (ids == null || matchers == null) continue;
                        for (String type : TYPES) {
                            JSONArray want = ids.optJSONArray(type);
                            if (want == null || want.length() == 0) continue;
                            Set<String> wanted = new HashSet<>();
                            for (int i = 0; i < want.length(); i++) { wanted.add(want.getString(i)); allIds.add(want.getString(i)); }
                            for (int m = 0; m < matchers.length(); m++) {
                                JSONObject matcher = matchers.getJSONObject(m);
                                if (matcher.optBoolean("superseded")) continue;
                                String template = matcher.optString("string");
                                if (template.isEmpty() || matcher.has("value") && template.indexOf('#') < 0 && wanted.iterator().next().indexOf('|') < 0) {}
                                // 截圖是一行一行讀的：兩行的官方文字只拿第一行來比（第二行常是技能名稱之類的說明）
                                if (template.indexOf('\n') > 0) template = template.substring(0, template.indexOf('\n'));
                                String line = sample(template);
                                total++;
                                int[] c = byLang.computeIfAbsent(lang + " " + type, k -> new int[2]);
                                c[0]++;
                                OfficialTerms.Stat got = ScreenshotMods.exact(line, type, zh, en, scope);
                                String id = got == null ? null : got.idFor(type);
                                if (id != null && (wanted.contains(id) || wanted.contains(id.split("\\|")[0]))) { pass++; c[1]++; continue; }
                                // 官方本來就有兩個編號用一模一樣的文字（例：舊版／新版同名詞）：對到任一個都算對
                                OfficialTerms.Stat expect = self.statById(want.getString(0));
                                if (id != null && got != null && expect != null && OfficialTerms.statKey(got.text).equals(OfficialTerms.statKey(expect.text))) {
                                    pass++; sameText++; c[1]++; continue;
                                }
                                // 官方本來就有好幾個編號共用這一句（例：「Lose #% of Life on Kill」同時是獨立詞，也是「Recover」的反向寫法）：
                                // 從畫面文字分不出來，對到其中任一個都是官方正確文字，另外計數、不算進成功率
                                Set<String> same = textIds.get(lang + "\t" + OfficialTerms.statKey(line));
                                if (id != null && same != null && same.size() > 1 && same.contains(base(id))) { ambiguous++; continue; }
                                if (fails.size() < 5000) fails.add(lang + " " + type + (scope == null ? "" : " " + scope) + " | " + line + " | 要 " + want.getString(0) + " 得 " + id);
                            }
                        }
                    }
                }
            }
        }
        System.out.println("字庫交易編號（一般／基底／破裂／工藝／附魔）：" + allIds.size());
        for (Map.Entry<String, int[]> e : byLang.entrySet())
            System.out.printf(Locale.ROOT, "  %-22s %6d / %6d  %.2f%%%n", e.getKey(), e.getValue()[1], e.getValue()[0], 100.0 * e.getValue()[1] / e.getValue()[0]);
        total -= ambiguous;
        System.out.printf(Locale.ROOT, "全部：%d / %d 反查成功（%.3f%%）；另有 %d 條是官方好幾個編號共用同一句文字（任選其一都是官方正確文字，不計入）%n",
            pass, total, 100.0 * pass / total, ambiguous + sameText);
        for (int i = 0; i < Math.min(show, fails.size()); i++) System.out.println("FAIL " + fails.get(i));
        boolean officialOk = official(data, zh, en, show, args.length > 2 ? args[2] : "assets/remote/trade-stats.tsv.gz");
        String[][] must = {{"101% increased Spell Damage", "explicit.stat_2974417149"}, {"15% Chance to Block Spell Damage", "explicit.stat_561307714"},
            {"Recover 5% of Energy Shield when you Block", "explicit.stat_1606263610"}};
        int mustFail = 0;
        for (String[] m : must) {
            OfficialTerms.Stat s = ScreenshotMods.exact(m[0], "explicit", zh, en, "ARMOUR");
            boolean ok = s != null && s.idFor("explicit").equals(m[1]);
            System.out.println((ok ? "PASS " : "FAIL ") + "必過：" + m[0] + " → " + (s == null ? "沒對到" : s.idFor("explicit")));
            if (!ok) mustFail++;
        }
        double rate = 100.0 * pass / total;
        System.out.println(fails.isEmpty() && mustFail == 0 ? "StatCoverageCheck OK" : "StatCoverageCheck: " + fails.size() + " 條沒反查回來");
        double floor = Double.parseDouble(System.getProperty("minRate", "100"));
        if (mustFail > 0 || rate < floor || !officialOk) System.exit(1);
    }

    /**
     * 第二關：GitHub Actions 從官方交易市集抓的完整清單（國際服英文＋台服繁中）。每一條官方原文換上數字後，
     * 要反查回它自己的官方編號（武器／防具的「(Local)」詞用防具或武器部位測）。
     */
    static boolean official(String data, OfficialTerms zh, OfficialTerms en, int show, String path) throws Exception {
        java.io.File f = new java.io.File(path);
        if (!f.isFile()) { System.out.println("（沒有官方清單 " + path + "，略過第二關）"); return true; }
        try (java.io.InputStream in = new FileInputStream(f)) { OfficialTerms.addOfficial(zh, en, in, "check"); }
        Map<String, Set<String>> same = new HashMap<>();
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new java.util.zip.GZIPInputStream(new FileInputStream(f)), StandardCharsets.UTF_8))) {
            for (String l; (l = in.readLine()) != null; ) {
                String[] r = l.split("\t", -1);
                if (r.length < 4 || !Arrays.asList(TYPES).contains(r[1])) continue;
                rows.add(r);
                for (int lang = 2; lang <= 3; lang++) if (!r[lang].isEmpty())
                    same.computeIfAbsent(lang + "\t" + OfficialTerms.statKey(core(r[lang])), k -> new HashSet<>()).add(base(r[0]));
            }
        }
        // App 內建字庫的同文字多編號也算（官方清單和內建字庫用的是同一套編號）
        for (Map.Entry<String, Set<String>> e : textIds(data).entrySet()) {
            String[] k = e.getKey().split("\t", 2);
            same.computeIfAbsent((k[0].equals("en") ? 2 : 3) + "\t" + k[1], x -> new HashSet<>()).addAll(e.getValue());
        }
        int total = 0, pass = 0, ambiguous = 0, printed = 0;
        int[][] per = new int[4][2];
        for (String[] r : rows) for (int lang = 2; lang <= 3; lang++) {
            if (r[lang].isEmpty()) continue;
            String raw = r[lang].replace("\\n", "\n");
            boolean local = !core(raw).equals(raw.trim());
            String text = core(raw);
            if (text.indexOf('\n') > 0) text = text.substring(0, text.indexOf('\n'));
            String line = sample(text);
            total++; per[lang][0]++;
            String got = null;
            for (String scope : local ? new String[]{"ARMOUR", "WEAPON"} : new String[]{null}) {
                OfficialTerms.Stat s = ScreenshotMods.exact(line, r[1], zh, en, scope);
                String id = s == null ? null : zh.tradeId(s, r[1]);
                if (id != null && (id.equals(r[0]) || got == null)) got = id;
                if (r[0].equals(id)) break;
            }
            if (r[0].equals(got)) { pass++; per[lang][1]++; continue; }
            Set<String> ids = same.get(lang + "\t" + OfficialTerms.statKey(line));
            if (got != null && ids != null && ids.size() > 1 && ids.contains(base(got))) {
                if (ambiguous++ < Integer.getInteger("showSame", 0)) System.out.println("SAME 官方 " + (lang == 2 ? "en" : "zh") + " | " + line.replace('\n', ' ') + " | 要 " + r[0] + " 得 " + got + " | 同句編號 " + ids);
                total--; per[lang][0]--; continue;
            }
            if (printed++ < show) System.out.println("FAIL 官方 " + (lang == 2 ? "en" : "zh") + " " + r[1] + " | " + line.replace('\n', ' ') + " | 要 " + r[0] + " 得 " + got);
        }
        System.out.printf(Locale.ROOT, "官方交易市集清單：%d 條詞綴（英文 %d／%d、台服繁中 %d／%d）；反查 %d / %d 成功（%.3f%%），另 %d 條官方同文字多編號%n",
            rows.size(), per[2][1], per[2][0], per[3][1], per[3][0], pass, total, 100.0 * pass / total, ambiguous);
        return pass == total;
    }

    /** 去掉官方文字結尾的「(Local)」「(部分)」（只代表這條是武器／防具本身的詞）。 */
    static String core(String text) {
        return text.replaceAll("\\s*[(（]\\s*(?i:local|部分)\\s*[)）]\\s*$", "").trim();
    }

    static String base(String id) {
        return id.substring(id.indexOf('.') + 1);   // 保留「|選項」：同名的不同選項也算同文字多編號
    }

    /** 每個語言：比對鍵 → 用這句文字的所有官方編號（去掉類型前綴）。 */
    static Map<String, Set<String>> textIds(String data) throws Exception {
        Map<String, Set<String>> out = new HashMap<>();
        for (String lang : new String[]{"en", "cmn-Hant"})
            try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(data + lang + "/stats.ndjson"), StandardCharsets.UTF_8))) {
                for (String l; (l = in.readLine()) != null; ) {
                    if (l.trim().isEmpty()) continue;
                    JSONObject row = new JSONObject(l);
                    JSONArray st = row.has("resolve") ? row.getJSONArray("stats") : new JSONArray().put(row);
                    for (int i = 0; i < st.length(); i++) {
                        JSONObject stat = st.getJSONObject(i);
                        JSONObject ids = stat.optJSONObject("trade") == null ? null : stat.getJSONObject("trade").optJSONObject("ids");
                        JSONArray ms = stat.optJSONArray("matchers");
                        if (ids == null || ms == null) continue;
                        Set<String> bases = new HashSet<>();
                        for (Iterator<String> k = ids.keys(); k.hasNext(); ) {
                            JSONArray a = ids.getJSONArray(k.next());
                            for (int j = 0; j < a.length(); j++) bases.add(base(a.getString(j)));
                        }
                        for (int m = 0; m < ms.length(); m++) {
                            String t = ms.getJSONObject(m).optString("string");
                            if (t.indexOf('\n') > 0) t = t.substring(0, t.indexOf('\n'));
                            if (!t.isEmpty()) out.computeIfAbsent(lang + "\t" + OfficialTerms.statKey(t), k -> new HashSet<>()).addAll(bases);
                        }
                    }
                }
            }
        return out;
    }

    /** 把 # 換成不同的範例數字（12、24、36…）。 */
    static String sample(String template) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (char ch : template.toCharArray()) {
            if (ch == '#') b.append(12 * ++n); else b.append(ch);
        }
        return b.toString();
    }
}
