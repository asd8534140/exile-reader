package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 買裝用的「台服官方字庫表」：查價核心內附的台服繁中資料
 * （assets/appraiser/data/poe1/cmn-Hant/items.ndjson 與 stats.ndjson，ExileAppraiser v0.3.13）。
 * 只做兩件事：官方名稱一字不差 → 交易代碼；以及「更正」頁的搜尋。
 */
final class OfficialTerms {

    /** 物品名稱（傳奇、底材、寶石、命運卡、通貨…）。 */
    static final class Item {
        final String name, ref, kind, baseName, baseRef, itemClass, key, refKey;
        /** 變異寶石：交易站的 discriminator（例 alt_y）與原版寶石英文名；其他物品是空字串。 */
        String disc = "", normalVariant = "";
        Item(String name, String ref, String kind, String baseName, String baseRef, String itemClass) {
            this.name = name; this.ref = ref; this.kind = kind;
            this.baseName = baseName; this.baseRef = baseRef; this.itemClass = itemClass;
            key = nameKey(name); refKey = nameKey(ref);
        }
        String kindLabel() {
            switch (kind) {
                case "unique": return "傳奇";
                case "base": return "基底";
                case "gem": return "技能寶石";
                case "card": return "命運卡";
                default: return "物品";
            }
        }
        String describe() {
            return name + "（" + kindLabel() + (baseName.isEmpty() ? "" : "・" + baseName) + "）";
        }
    }

    /** 一條詞綴：台服官方文字（數字為 #）與交易代碼。 */
    static final class Stat {
        final String text, ref, key;
        final List<String> ids;
        /** 「減少／reduced」這種反向寫法：交易站上的數值是負的。 */
        final boolean negate;
        /** 數字寫死在句子裡的官方寫法（例「Avoid Fire Damage from Hits」＝100%）：固定數值；一般詞綴是 null。 */
        Double fixed;
        /** 官方交易市集標「(Local)／(部分)」的單件詞（只在武器、防具本身生效）。 */
        boolean local;
        Stat(String text, String ref, List<String> ids) { this(text, ref, ids, false); }
        Stat(String text, String ref, List<String> ids, boolean negate) {
            this.text = text.trim(); this.ref = ref; this.ids = ids; this.negate = negate;
            key = statKey(text);
        }
        /** 依類型（implicit＝瓦詞／隱性、explicit、pseudo…）挑代碼；沒有就退回一般詞綴，再退回第一個。 */
        /** 帶「下拉選項」的詞綴（逃脫不能的核心天賦、塗油的天賦…）：代碼是「詞綴代碼|選項編號」。 */
        boolean hasOption() { return ids.get(0).indexOf('|') > 0; }
        /** 同一組選項共用的詞綴代碼（「|」前面）。 */
        String baseId() { String id = ids.get(0); int bar = id.indexOf('|'); return bar < 0 ? id : id.substring(0, bar); }
        /** 第一行（有些詞綴官方文字有兩行，玩家通常只打第一行）。 */
        String firstLine() { int nl = text.indexOf('\n'); return nl < 0 ? text : text.substring(0, nl); }
        String idFor(String type) {
            for (String id : ids) if (id.startsWith(type + ".")) return id;
            for (String id : ids) if (id.startsWith("explicit.")) return id;
            return ids.get(0);
        }
    }

    final List<Item> items = new ArrayList<>();
    final List<Stat> stats = new ArrayList<>();
    private final Map<String, Item> itemByKey = new HashMap<>();
    private final Map<String, List<Stat>> statByKey = new HashMap<>();
    private final Map<String, Stat> statById = new HashMap<>();

    Stat statById(String id) {
        Stat s = statById.get(id);
        return s != null ? s : scopedById.get(id);
    }

    /** 依裝備部位而不同的詞綴（武器的「附加物理傷害」是單件、其他部位是全域…）：null＝預設，"WEAPON"、"ARMOUR"…＝只限該類。 */
    private final Map<String, List<Object[]>> scopedByKey = new HashMap<>();
    private final Map<String, Stat> scopedById = new HashMap<>();

    private void addScoped(JSONObject row) {
        JSONObject resolve = row.optJSONObject("resolve");
        JSONArray list = row.optJSONArray("stats");
        if (resolve == null || list == null) return;
        JSONArray test = resolve.optJSONArray("test");
        for (int i = 0; i < list.length(); i++) {
            JSONObject one = list.optJSONObject(i);
            JSONObject trade = one == null ? null : one.optJSONObject("trade");
            JSONObject idGroups = trade == null ? null : trade.optJSONObject("ids");
            if (idGroups == null) continue;
            List<String> ids = new ArrayList<>();
            for (java.util.Iterator<String> k = idGroups.keys(); k.hasNext(); ) {
                String group = k.next();
                if (group.equals("pseudo")) continue;
                JSONArray g = idGroups.optJSONArray(group);
                for (int j = 0; g != null && j < g.length(); j++) ids.add(g.optString(j));
            }
            if (ids.isEmpty()) continue;
            String scope = test == null || i >= test.length() || test.isNull(i) ? null : test.optString(i);
            JSONArray matchers = one.optJSONArray("matchers");
            for (int m = 0; matchers != null && m < matchers.length(); m++) {
                JSONObject mm = matchers.optJSONObject(m);
                if (mm == null || mm.optString("string").trim().isEmpty()) continue;
                Stat stat = new Stat(mm.optString("string"), one.optString("ref"), ids, mm.optBoolean("negate"));
                if (mm.has("value")) { stat.fixed = mm.optDouble("value"); fixedByLiteral.computeIfAbsent(nameKey(stat.text), k -> new ArrayList<>()).add(stat); }
                scopedByKey.computeIfAbsent(stat.key, k -> new ArrayList<>()).add(new Object[]{stat, scope});
                for (String id : ids) scopedById.putIfAbsent(id, stat);
            }
        }
    }

    /** 數字寫死在句子裡的官方寫法（只給截圖查價用，不放進「幫我買」的搜尋清單）。 */
    private final Map<String, List<Stat>> fixedByKey = new HashMap<>();
    /** 同上，但數字照原樣（「Gain Onslaught for 4 seconds on Kill」這種固定寫法一字不差時優先）。 */
    private final Map<String, List<Stat>> fixedByLiteral = new HashMap<>();
    /** 只對到兩行官方文字的第一行（不是整句）的鍵：截圖查價時整句相符的依部位詞優先。 */
    private final java.util.Set<String> firstLineKeys = new java.util.HashSet<>();

    /** 同一個鍵有好幾條時：類型相符、而且不是「反向寫法」（減少／Lose 借用別條詞）的優先。 */
    private static Stat prefer(List<Stat> found, String type) {
        if (found == null || found.isEmpty()) return null;
        Stat typed = null, plain = null;
        for (Stat s : found) {
            boolean hasType = false;
            for (String id : s.ids) if (id.startsWith(type + ".")) hasType = true;
            if (hasType && !s.negate) return s;
            if (hasType && typed == null) typed = s;
            if (!s.negate && plain == null) plain = s;
        }
        return typed != null ? typed : plain != null ? plain : found.get(0);
    }

    private Stat scoped(String text, String type, String scope, boolean exactScope) {
        List<Object[]> found = scopedByKey.get(statKey(text));
        if (found == null) return null;
        List<Stat> match = new ArrayList<>();
        for (Object[] f : found) if (exactScope ? scope != null && scope.equalsIgnoreCase((String) f[1]) : f[1] == null) match.add((Stat) f[0]);
        if (match.isEmpty() && !exactScope) for (Object[] f : found) match.add((Stat) f[0]);
        return prefer(match, type);
    }

    /** 兩行官方文字的固定寫法／依部位詞：截圖一行一行讀，第一行也要對得到（沒和別條重複時）。 */
    private void indexFirstLines() {
        for (Map<String, List<Stat>> map : java.util.Arrays.asList(fixedByKey, fixedByLiteral)) {
            Map<String, List<Stat>> add = new HashMap<>();
            for (List<Stat> list : map.values()) for (Stat st : list) if (st.text.indexOf('\n') > 0) {
                String k = map == fixedByKey ? statKey(st.firstLine()) : nameKey(st.firstLine());
                if (!map.containsKey(k)) add.computeIfAbsent(k, x -> new ArrayList<>()).add(st);
            }
            map.putAll(add);
        }
        Map<String, List<Object[]>> add = new HashMap<>();
        for (List<Object[]> list : scopedByKey.values()) for (Object[] f : list) {
            Stat st = (Stat) f[0];
            if (st.text.indexOf('\n') > 0 && !scopedByKey.containsKey(statKey(st.firstLine())))
                add.computeIfAbsent(statKey(st.firstLine()), x -> new ArrayList<>()).add(f);
        }
        scopedByKey.putAll(add);
    }

    /** 截圖查價用：先找一般詞綴，再找依部位而不同的（scope 例如 "WEAPON"；符合的優先，否則用預設那條），最後找固定數值寫法。 */
    Stat exactStatScoped(String text, String type, String scope) {
        if (text == null) return null;
        Stat local = scoped(text, type, scope, true);                        // 這個部位專屬的（武器本地詞…）
        if (local != null) return local;
        Stat literal = prefer(fixedByLiteral.get(nameKey(text)), type);   // 固定寫法一字不差
        if (literal != null) return literal;
        List<Stat> officialFixed;
        synchronized (officialByKey) { officialFixed = officialLiteral.get(nameKey(text)); }
        Stat officialExact = prefer(officialFixed, type);                    // 官方清單裡數字寫死的那條（例「免疫流血 4 秒」）
        if (officialExact != null) return officialExact;
        boolean onlyFirstLine = firstLineKeys.contains(statKey(text));
        Stat general = onlyFirstLine ? scoped(text, type, scope, false) : null;
        if (general != null) return general;
        Stat plain = prefer(statByKey.get(statKey(text)), type);
        if (plain != null) return plain;
        general = scoped(text, type, scope, false);
        if (general != null) return general;
        Stat fixed = prefer(fixedByKey.get(statKey(text)), type);
        if (fixed != null) return fixed;
        return official(text, type, scope);
    }

    // ---- 官方交易市集完整清單（assets/remote/trade-stats.tsv.gz，GitHub Actions 每週從國際服＋台服抓，App 啟動時同步）----
    /** 比對鍵 → 官方詞綴（同一句文字、同一個編號數字的各類型代碼合成一條）。只給截圖查價用。 */
    private final Map<String, List<Stat>> officialByKey = new HashMap<>();
    private final Map<String, Stat> officialById = new HashMap<>();
    /** 官方清單（國際服＋台服）所有交易代碼。 */
    private static volatile java.util.Set<String> officialIds = java.util.Collections.emptySet();
    /** 官方文字裡數字寫死（沒有 #）的詞：一字不差時優先。 */
    private final Map<String, List<Stat>> officialLiteral = new HashMap<>();
    private static final java.util.regex.Pattern LOCAL = java.util.regex.Pattern.compile("\\s*[(（]\\s*(local|部分)\\s*[)）]\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE);
    volatile String officialVersion = "";

    /** 讀官方雙語表（id TAB 類型 TAB 英文 TAB 繁中；gzip）：英文進 en、繁中進 zh。同一版本不重讀。 */
    static synchronized void addOfficial(OfficialTerms zh, OfficialTerms en, InputStream gz, String version) throws IOException {
        if (version.equals(zh.officialVersion) && version.equals(en.officialVersion)) return;
        Map<String, List<Stat>> zhKey = new HashMap<>(), enKey = new HashMap<>(), zhLit = new HashMap<>(), enLit = new HashMap<>();
        Map<String, Stat> zhId = new HashMap<>(), enId = new HashMap<>(), zhMerge = new HashMap<>(), enMerge = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new java.util.zip.GZIPInputStream(gz), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                String[] f = line.split("\t", -1);
                if (f.length < 4 || f[0].startsWith("pseudo.")) continue;
                officialRow(f[0], f[2].replace("\\n", "\n"), enMerge, enKey, enId, enLit);
                if (!f[3].isEmpty()) officialRow(f[0], f[3].replace("\\n", "\n"), zhMerge, zhKey, zhId, zhLit);
            }
        }
        if (enId.size() < 5000) throw new IOException("官方詞綴清單不完整（" + enId.size() + " 條）");
        java.util.Set<String> all = new java.util.HashSet<>(enId.keySet());
        all.addAll(zhId.keySet());
        officialIds = all;
        synchronized (zh.officialByKey) { zh.officialByKey.clear(); zh.officialByKey.putAll(zhKey); zh.officialById.clear(); zh.officialById.putAll(zhId); zh.officialLiteral.clear(); zh.officialLiteral.putAll(zhLit); }
        synchronized (en.officialByKey) { en.officialByKey.clear(); en.officialByKey.putAll(enKey); en.officialById.clear(); en.officialById.putAll(enId); en.officialLiteral.clear(); en.officialLiteral.putAll(enLit); }
        zh.officialVersion = version; en.officialVersion = version;
    }

    private static void officialRow(String id, String text, Map<String, Stat> merge, Map<String, List<Stat>> byKey, Map<String, Stat> byId,
                                    Map<String, List<Stat>> literal) {
        java.util.regex.Matcher m = LOCAL.matcher(text);
        boolean local = m.find();
        String core = local ? text.substring(0, m.start()).trim() : text.trim();
        if (core.isEmpty()) return;
        String number = id.substring(id.indexOf('.') + 1);
        String k = statKey(core);
        Stat st = merge.get(k + "\t" + number);
        if (st == null) {
            st = new Stat(core, core, new ArrayList<>());
            st.local = local;
            merge.put(k + "\t" + number, st);
            byKey.computeIfAbsent(k, x -> new ArrayList<>()).add(st);
            if (core.indexOf('#') < 0 && core.matches("(?s).*\\d.*")) literal.computeIfAbsent(nameKey(core), x -> new ArrayList<>()).add(st);
            String first = st.firstLine();
            if (core.indexOf('\n') > 0 && first.indexOf('#') < 0 && first.matches(".*\\d.*")) literal.computeIfAbsent(nameKey(first), x -> new ArrayList<>()).add(st);
            if (core.indexOf('\n') > 0) byKey.computeIfAbsent(statKey(st.firstLine()), x -> new ArrayList<>()).add(st);
        }
        st.ids.add(id);
        byId.put(id, st);
    }

    /** 官方清單比對：部位是武器／防具時「(Local)」那條優先，其他部位用一般那條。 */
    private Stat official(String text, String type, String scope) {
        List<Stat> found;
        synchronized (officialByKey) { found = officialByKey.get(statKey(text)); }
        if (found == null) return null;
        boolean gear = "WEAPON".equals(scope) || "ARMOUR".equals(scope);
        List<Stat> right = new ArrayList<>();
        for (Stat st : found) if (st.local == gear) right.add(st);
        return prefer(right.isEmpty() ? found : right, type);
    }

    /** 編號 → 詞綴：先找 App 內建字庫，再找官方清單（給截圖查價顯示台服文字用）。 */
    Stat statByIdAny(String id) {
        Stat s = statById(id);
        if (s != null) return s;
        synchronized (officialByKey) { return officialById.get(id); }
    }

    /**
     * 交易代碼：內建字庫那條沒有這個類型（例：只有 explicit、截圖上是破裂詞）時，用官方清單裡同一個編號、正確類型的代碼。
     */
    String tradeId(Stat stat, String type) {
        String id = stat.idFor(type);
        if (id.startsWith(type + ".")) return id;
        String alt = type + id.substring(id.indexOf('.'));
        return officialIds.contains(alt) ? alt : id;
    }

    int officialCount() { synchronized (officialByKey) { return officialById.size(); } }

    /** 同一組下拉選項的所有詞綴（例如逃脫不能 48 個核心天賦），依官方文字排序；不是選項詞綴就只有自己。 */
    List<Stat> family(Stat stat) {
        List<Stat> out = new ArrayList<>();
        if (!stat.hasOption()) { out.add(stat); return out; }
        java.util.Set<String> seen = new java.util.HashSet<>();
        String base = stat.baseId();
        for (Stat s : stats) if (s.hasOption() && s.baseId().equals(base) && seen.add(s.ids.get(0))) out.add(s);
        return out;
    }

    /** 選項詞綴裡「會變的那一段」（核心天賦名稱…）：去掉整組共同的開頭與結尾。 */
    static String optionLabel(Stat stat, List<Stat> family) {
        String me = stat.firstLine();
        if (family.size() < 2) return me;
        int head = me.length(), tail = me.length();
        for (Stat other : family) {
            String o = other.firstLine();
            if (o.equals(me)) continue;
            int h = 0; while (h < Math.min(me.length(), o.length()) && me.charAt(h) == o.charAt(h)) h++;
            int t = 0; while (t < Math.min(me.length(), o.length()) - h && me.charAt(me.length() - 1 - t) == o.charAt(o.length() - 1 - t)) t++;
            head = Math.min(head, h); tail = Math.min(tail, t);
        }
        String mid = me.substring(head, Math.max(head, me.length() - tail)).trim();
        return mid.isEmpty() ? me : mid;
    }

    /** 選項詞綴的樣板：會變的那段換成「〔選項〕」。 */
    static String optionTemplate(Stat stat, List<Stat> family) {
        String label = optionLabel(stat, family), line = stat.firstLine();
        int at = line.indexOf(label);
        return family.size() < 2 || at < 0 ? line : line.substring(0, at) + "〔選項〕" + line.substring(at + label.length());
    }

    private static volatile OfficialTerms shared, english;

    /** 英文官方字庫（截圖是英文畫面時用；交易代碼和台服的相同）。 */
    static OfficialTerms english(android.content.Context context) throws IOException {
        if (english == null) {
            synchronized (OfficialTerms.class) {
                if (english == null) {
                    String dir = "appraiser/data/poe1/en/";
                    english = load(context.getAssets().open(dir + "items.ndjson"), context.getAssets().open(dir + "stats.ndjson"));
                }
            }
        }
        return english;
    }

    /** App 內共用一份（第一次使用時在背景讀取）。 */
    static OfficialTerms get(android.content.Context context) throws IOException {
        if (shared == null) {
            synchronized (OfficialTerms.class) {
                if (shared == null) {
                    String dir = "appraiser/data/poe1/cmn-Hant/";
                    shared = load(context.getAssets().open(dir + "items.ndjson"), context.getAssets().open(dir + "stats.ndjson"));
                }
            }
        }
        return shared;
    }

    static OfficialTerms load(InputStream itemsNdjson, InputStream statsNdjson) throws IOException {
        OfficialTerms t = new OfficialTerms();
        List<JSONObject> rows = lines(itemsNdjson);
        Map<String, String[]> bases = new HashMap<>();   // 英文基底 → {台服名稱, 物品種類}
        for (JSONObject row : rows) {
            JSONObject craft = row.optJSONObject("craftable");
            if ("ITEM".equals(row.optString("namespace")) && craft != null)
                bases.putIfAbsent(row.optString("refName"), new String[]{row.optString("name"),
                    TradeFinder.CLASS_ZH.getOrDefault(craft.optString("category"), "")});
        }
        for (JSONObject row : rows) {
            String ns = row.optString("namespace"), kind;
            String baseRef = "", baseName = "", itemClass = "";
            if ("UNIQUE".equals(ns)) {
                kind = "unique";
                JSONObject u = row.optJSONObject("unique");
                baseRef = u == null ? "" : u.optString("base");
                String[] base = bases.get(baseRef);
                if (base != null) { baseName = base[0]; itemClass = base[1]; }
            } else if ("ITEM".equals(ns)) {
                JSONObject craft = row.optJSONObject("craftable");
                kind = craft != null ? "base" : "other";
                if (craft != null) itemClass = TradeFinder.CLASS_ZH.getOrDefault(craft.optString("category"), "");
            } else if ("GEM".equals(ns)) kind = "gem";
            else if ("DIVINATION_CARD".equals(ns)) kind = "card";
            else continue;
            String name = row.optString("name").trim();
            if (name.isEmpty()) continue;
            Item item = new Item(name, row.optString("refName").trim(), kind, baseName, baseRef, itemClass);
            if ("gem".equals(kind)) {
                JSONObject g = row.optJSONObject("gem");
                if (g != null && g.optBoolean("transfigured")) { item.disc = row.optString("tradeDisc"); item.normalVariant = g.optString("normalVariant"); }
            }
            t.items.add(item);
            t.itemByKey.putIfAbsent(item.key, item);
            if (!item.refKey.isEmpty()) t.itemByKey.putIfAbsent(item.refKey, item);
        }
        for (JSONObject row : stream(statsNdjson)) {   // 一行一行讀，不一次把整個檔案留在記憶體
            if (row.has("resolve")) { t.addScoped(row); continue; }   // 依裝備部位而不同的詞綴（只給截圖查價用）
            JSONObject trade = row.optJSONObject("trade");
            JSONObject idGroups = trade == null ? null : trade.optJSONObject("ids");
            if (idGroups == null) continue;
            List<String> ids = new ArrayList<>();
            for (java.util.Iterator<String> k = idGroups.keys(); k.hasNext(); ) {
                JSONArray group = idGroups.optJSONArray(k.next());
                for (int i = 0; group != null && i < group.length(); i++) ids.add(group.optString(i));
            }
            if (ids.isEmpty()) continue;
            JSONArray matchers = row.optJSONArray("matchers");
            List<String> texts = new ArrayList<>();
            java.util.Set<String> negated = new java.util.HashSet<>();
            for (int i = 0; matchers != null && i < matchers.length(); i++) {
                JSONObject m = matchers.optJSONObject(i);
                if (m != null && !m.has("value") && !m.optString("string").trim().isEmpty()) {
                    texts.add(m.optString("string"));
                    if (m.optBoolean("negate")) negated.add(m.optString("string"));
                } else if (m != null && m.has("value") && !m.optString("string").trim().isEmpty()) {
                    Stat fixed = new Stat(m.optString("string"), row.optString("ref"), ids, m.optBoolean("negate"));
                    fixed.fixed = m.optDouble("value");
                    t.fixedByKey.computeIfAbsent(fixed.key, k -> new ArrayList<>()).add(fixed);
                    t.fixedByLiteral.computeIfAbsent(nameKey(fixed.text), k -> new ArrayList<>()).add(fixed);
                }
            }
            if (texts.isEmpty() && matchers != null && matchers.length() > 0) texts.add(matchers.optJSONObject(0).optString("string"));
            String ref = row.optString("ref");
            for (String text : texts) {
                Stat stat = new Stat(text, ref, ids, negated.contains(text));
                t.stats.add(stat);
                t.statByKey.computeIfAbsent(stat.key, k -> new ArrayList<>()).add(stat);
            }
            if (!texts.isEmpty()) t.statByKey.computeIfAbsent(statKey(ref), k -> new ArrayList<>()).add(new Stat(texts.get(0), ref, ids));
        }
        // 兩行的官方文字：只打第一行也要一字不差對得到（第一行沒有和別的詞綴重複時）
        Map<String, List<Stat>> firstLines = new HashMap<>();
        for (Stat stat : t.stats) if (stat.text.indexOf('\n') > 0) firstLines.computeIfAbsent(statKey(stat.firstLine()), k -> new ArrayList<>()).add(stat);
        for (Map.Entry<String, List<Stat>> e : firstLines.entrySet())
            if (!t.statByKey.containsKey(e.getKey())) { t.statByKey.put(e.getKey(), e.getValue()); t.firstLineKeys.add(e.getKey()); }
        for (Stat stat : t.stats) for (String id : stat.ids) t.statById.putIfAbsent(id, stat);
        t.indexFirstLines();
        return t;
    }

    /** 逐行讀取（讀完自動關檔）；格式錯的行略過。 */
    private static Iterable<JSONObject> stream(InputStream in) {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        return () -> new java.util.Iterator<JSONObject>() {
            JSONObject next = advance();
            JSONObject advance() {
                try {
                    for (String line; (line = r.readLine()) != null; ) {
                        if (!line.startsWith("{")) continue;
                        try { return new JSONObject(line); } catch (org.json.JSONException ignored) { }
                    }
                    r.close();
                } catch (IOException error) { try { r.close(); } catch (IOException ignored) { } }
                return null;
            }
            public boolean hasNext() { return next != null; }
            public JSONObject next() { JSONObject n = next; next = advance(); return n; }
        };
    }

    private static List<JSONObject> lines(InputStream in) throws IOException {
        List<JSONObject> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (!line.startsWith("{")) continue;
                try { out.add(new JSONObject(line)); } catch (org.json.JSONException ignored) { }
            }
        }
        return out;
    }

    /** 名稱比對用：全形轉半形、去掉空白與標點。 */
    static String nameKey(String text) {
        String s = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return s.replace('污', '汙').replaceAll("[\\s'’`\"“”「」『』·・‧．.,，、()（）\\-_]+", "");
    }

    /** 詞綴比對用：數字都換成 #、去掉正負號。 */
    static String statKey(String text) {
        return nameKey(text).replaceAll("\\d+(?:\\.\\d+)?", "#").replaceAll("[+＋]", "");
    }

    Item exactItem(String name) { return name == null ? null : itemByKey.get(nameKey(name)); }

    Stat exactStat(String text, String type) {
        List<Stat> found = text == null ? null : statByKey.get(statKey(text));
        if (found == null) return null;
        for (Stat s : found) for (String id : s.ids) if (id.startsWith(type + ".")) return s;
        return found.get(0);
    }

    List<Item> searchItems(String query, int limit) {
        String q = nameKey(query);
        List<Object[]> scored = new ArrayList<>();
        for (Item item : items) {
            int s = Math.max(score(item.key, q), score(item.refKey, q));
            if (s > 0) scored.add(new Object[]{item, s});
        }
        return top(scored, limit);
    }

    List<Stat> searchStats(String query, int limit) {
        String q = statKey(query);
        List<Object[]> scored = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Stat stat : stats) {
            int s = score(stat.key, q);
            if (s > 0 && seen.add(stat.text)) scored.add(new Object[]{stat, s});
        }
        return top(scored, limit);
    }

    /** 完全相同 → 包含 → 字重疊多的排前面。 */
    static int score(String word, String query) {
        if (query.isEmpty() || word.isEmpty()) return 0;
        if (word.equals(query)) return 10000;
        if (word.contains(query)) return 5000 - word.length();
        int hit = 0, letters = 0;
        for (int i = 0; i < query.length(); i++) {
            char c = query.charAt(i);
            if (c == '#' || c == '%') continue;
            letters++;
            if (word.indexOf(c) >= 0) hit++;
        }
        if (letters == 0 || hit * 2 < letters) return 0;
        return hit * 1000 / letters - word.length();
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> top(List<Object[]> scored, int limit) {
        scored.sort((a, b) -> (Integer) b[1] - (Integer) a[1]);
        List<T> out = new ArrayList<>();
        for (int i = 0; i < scored.size() && out.size() < limit; i++) out.add((T) scored.get(i)[0]);
        return out;
    }
}
