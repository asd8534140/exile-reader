package tw.poepocket.reader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 買裝的讀取方式（取代原本的本地多層猜測）：
 *   ① 玩家的句子＋永久記憶規則 → Google Gemini → 台服官方一字不差的名稱（JSON）
 *   ② 先套用永久記憶（最高優先）→ 對照台服官方字庫表（OfficialTerms）取得交易代碼
 *   ③ 轉成原本「幫我找」畫面使用的 TradeFinder.Plan，沿用原本的條件列與交易網頁搜尋。
 * 每次呼叫只送「這一句」，沒有任何對話歷史，也不讀上一筆的結果，所以每次查詢完全獨立。
 */
final class GeminiSearch {
    private GeminiSearch() {}

    static final String FALLBACK_MODEL = "gemini-flash-latest";
    static final String[] TYPES = {"explicit", "implicit", "pseudo", "enchant", "fractured", "crafted"};

    /** 交易站物品類別（沒有指定物品名稱時使用）。 */
    static final Map<String, String> CATEGORIES = new LinkedHashMap<>();
    static {
        String[][] list = {
            {"accessory.ring", "戒指"}, {"accessory.amulet", "項鍊"}, {"accessory.belt", "腰帶"},
            {"armour.chest", "胸甲"}, {"armour.helmet", "頭盔"}, {"armour.gloves", "手套"},
            {"armour.boots", "鞋子"}, {"armour.shield", "盾"}, {"armour.quiver", "箭袋"},
            {"jewel", "珠寶"}, {"jewel.abyss", "深淵珠寶"}, {"jewel.cluster", "星團珠寶"}, {"flask", "藥劑"},
            {"weapon", "武器"}, {"weapon.bow", "弓"}, {"weapon.wand", "法杖"}, {"weapon.staff", "長杖"},
            {"weapon.warstaff", "征戰長杖"}, {"weapon.claw", "爪"}, {"weapon.dagger", "匕首"},
            {"weapon.runedagger", "符紋匕首"}, {"weapon.sceptre", "權杖"},
            {"weapon.onesword", "單手劍"}, {"weapon.twosword", "雙手劍"}, {"weapon.oneaxe", "單手斧"},
            {"weapon.twoaxe", "雙手斧"}, {"weapon.onemace", "單手錘"}, {"weapon.twomace", "雙手錘"}};
        for (String[] c : list) CATEGORIES.put(c[0], c[1]);
    }

    static String typeLabel(String type) {
        switch (type == null ? "" : type) {
            case "implicit": return "瓦詞／隱性";
            case "pseudo": return "總計";
            case "enchant": return "附魔";
            case "fractured": return "破裂";
            case "crafted": return "工藝";
            default: return "詞綴";
        }
    }

    static String number(Double v) {
        if (v == null) return "";
        return v == Math.rint(v) ? String.valueOf(v.longValue()) : String.valueOf(v);
    }

    static String currencyLabel(String currency) {
        switch (currency == null ? "" : currency) {
            case "divine": return "神聖石";
            case "chaos": return "混沌石";
            case "exalted": return "崇高石";
            default: return currency == null ? "" : currency;
        }
    }

    // ================= ① 給 Gemini 的說明 =================

    static String systemPrompt() {
        StringBuilder cats = new StringBuilder();
        for (Map.Entry<String, String> c : CATEGORIES.entrySet()) cats.append(c.getKey()).append('=').append(c.getValue()).append('、');
        return String.join("\n",
            "你是《流亡黯道》(Path of Exile 1) 台服官方交易市集的查詢翻譯員。玩家會用簡寫、錯字、口語描述想買的東西。",
            "只輸出一個 JSON 物件，不要任何其他文字：",
            "{\"item\":{\"name\":\"台服官方完整物品名稱\",\"source\":\"玩家原文中對應的字\"} 或 null,",
            " \"category\":\"物品類別代碼\" 或 null, \"rarity\":\"unique|rare|magic|normal\" 或 null,",
            " \"conditions\":[{\"type\":\"implicit|explicit|pseudo|enchant|fractured|crafted\",\"text\":\"台服官方詞綴文字，數字改成 #\",\"source\":\"玩家原文片段\",\"min\":數字或null,\"max\":數字或null}],",
            " \"corrupted\":true/false/null, \"links\":數字或null, \"maxPrice\":數字或null, \"currency\":\"divine|chaos|exalted\" 或 null}",
            "規則：",
            "1. 物品名稱與詞綴文字必須是台服官方繁體中文，一字不差。例：「風暴籠罩」、「腐化之血對你沒有影響」、「# 最大生命」、「#% 火焰抗性」、「#% 移動速度」。",
            "2. 「瓦」「瓦出」「瓦詞」「隱性」「固定詞綴」代表 type=implicit，且已腐化（corrupted=true）。一般詞綴用 explicit。",
            "3. 「總抗」「抗性總和」「總生命」等加總條件用 type=pseudo，例：「+#% 總抗性」、「+#% 元素抗性」、「+# 最大生命」。",
            "4. 數字條件放在 min／max，text 裡的數字一律改成 #。「80以上」→min=80；「最多10」→max=10。",
            "5. 「六連」「6L」→links=6。「1D」「1神聖」→maxPrice=1,currency=divine；「C」「混沌」→chaos；「E」「崇高」→exalted。「已腐化」→corrupted=true；「未腐化」→corrupted=false。",
            "6. 沒有指定物品名稱時，可用 category 指定類別（只能用這些代碼）：" + cats,
            "7. 個人記憶規則的優先順序最高：玩家原文出現規則左邊的寫法時，一定要使用右邊的官方名稱。",
            "8. 只根據這一次的句子判斷，不要沿用任何先前的查詢或條件。看不懂的部分就省略，不要自己編造。");
    }

    /** @param learned 以前在「教詞」頁教過的詞（{寫法, 意思}），當作次要參考。 */
    static String userPrompt(String sentence, List<SearchMemory.Rule> rules, List<String[]> learned) {
        StringBuilder b = new StringBuilder();
        if (!rules.isEmpty()) {
            b.append("個人記憶規則（最高優先）：\n");
            for (int i = 0; i < rules.size() && i < 300; i++) {
                SearchMemory.Rule r = rules.get(i);
                b.append("- ").append(r.source).append(" ＝ ").append(r.target)
                 .append(SearchMemory.Rule.ITEM.equals(r.kind) ? "（物品名稱）" : "（詞綴，type=" + (r.type.isEmpty() ? "explicit" : r.type) + "）")
                 .append('\n');
            }
            b.append('\n');
        }
        if (learned != null && !learned.isEmpty()) {
            b.append("玩家以前教過的詞（參考）：\n");
            for (int i = 0; i < learned.size() && i < 200; i++) b.append("- ").append(learned.get(i)[0]).append(" ＝ ").append(learned.get(i)[1]).append('\n');
            b.append('\n');
        }
        return b.append("玩家這次的句子：").append(sentence).toString();
    }

    static JSONObject requestBody(String sentence, List<SearchMemory.Rule> rules, List<String[]> learned) throws JSONException {
        return new JSONObject()
            .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", systemPrompt()))))
            .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", userPrompt(sentence, rules, learned))))))
            .put("generationConfig", new JSONObject().put("temperature", 0).put("responseMimeType", "application/json"));
    }

    /** 送出並回傳 Gemini 的文字回覆（JSON）。 */
    static String ask(String apiKey, String model, String sentence, List<SearchMemory.Rule> rules, List<String[]> learned)
            throws IOException, JSONException {
        String body = requestBody(sentence, rules, learned).toString();
        String name = model == null || model.trim().isEmpty() ? GeminiKey.DEFAULT_MODEL : model.trim();
        int[] status = new int[1];
        String text = post(name, apiKey, body, status);
        if (status[0] == 404 && !name.equals(FALLBACK_MODEL)) text = post(FALLBACK_MODEL, apiKey, body, status);
        if (status[0] != 200) throw new IOException(friendlyError(status[0], text));
        JSONArray candidates = new JSONObject(text).optJSONArray("candidates");
        JSONObject content = candidates == null || candidates.length() == 0 ? null : candidates.getJSONObject(0).optJSONObject("content");
        JSONArray parts = content == null ? null : content.optJSONArray("parts");
        StringBuilder out = new StringBuilder();
        for (int i = 0; parts != null && i < parts.length(); i++) {
            JSONObject p = parts.getJSONObject(i);
            if (!p.optBoolean("thought")) out.append(p.optString("text"));
        }
        if (out.length() == 0) throw new IOException("Gemini 沒有回覆內容，請再試一次。");
        return out.toString();
    }

    /** 「測試連線」：送一句很短的話，成功就回傳實際用到的模型名稱，失敗丟出白話錯誤。 */
    static String ping(String apiKey, String model) throws IOException, JSONException {
        String body = new JSONObject()
            .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", "請只回覆 OK")))))
            .put("generationConfig", new JSONObject().put("maxOutputTokens", 16)).toString();
        String name = model == null || model.trim().isEmpty() ? GeminiKey.DEFAULT_MODEL : model.trim();
        int[] status = new int[1];
        String text = post(name, apiKey, body, status);
        if (status[0] == 404 && !name.equals(FALLBACK_MODEL)) {
            name = FALLBACK_MODEL;
            text = post(name, apiKey, body, status);
        }
        if (status[0] != 200) throw new IOException(friendlyError(status[0], text));
        return name;
    }

    static String friendlyError(int status, String text) {
        switch (status) {
            case 400: return text != null && (text.contains("API_KEY") || text.contains("API key") || text.contains("api key"))
                ? "Gemini 鑰匙無效，請到「設定 → AI 設定」重新貼上。" : "Gemini 不接受這次的請求（400）。";
            case 401: case 403: return "Gemini 鑰匙沒有權限，請確認鑰匙是否正確。";
            case 404: return "找不到設定的 Gemini 模型，請到「設定 → AI 設定」改模型名稱。";
            case 429: return "Gemini 免費額度暫時用完或查太快，請稍等一下再試。";
            default: return "Gemini 暫時無法使用（" + status + "），請稍後再試。";
        }
    }

    private static String post(String model, String apiKey, String body, int[] status) throws IOException {
        HttpURLConnection http = (HttpURLConnection) new URL(
            "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent").openConnection();
        try {
            http.setConnectTimeout(15000);
            http.setReadTimeout(60000);
            http.setInstanceFollowRedirects(false);
            http.setRequestMethod("POST");
            http.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            http.setRequestProperty("x-goog-api-key", apiKey.trim());
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            http.setDoOutput(true);
            http.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = http.getOutputStream()) { out.write(bytes); }
            status[0] = http.getResponseCode();
            try (InputStream in = status[0] >= 400 ? http.getErrorStream() : http.getInputStream()) {
                if (in == null) return "";
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[16384];
                for (int n; (n = in.read(chunk)) != -1; ) {
                    buf.write(chunk, 0, n);
                    if (buf.size() > 4_000_000) throw new IOException("回應過大");
                }
                return buf.toString("UTF-8");
            }
        } finally { http.disconnect(); }
    }

    // ================= ② 讀回覆、套記憶、對照字庫表 =================

    /** Gemini 讀出的一條詞綴（還沒對照字庫表）。 */
    static final class Wanted {
        String type = "explicit", text = "", source = "";
        Double min, max;
        boolean fromMemory;
    }

    /** Gemini 的回覆內容。每次查詢都是全新的一份。 */
    static final class Reading {
        final String sentence;
        String itemName, itemSource = "", category, rarity, currency;
        boolean itemFromMemory;
        final List<Wanted> conditions = new ArrayList<>();
        Boolean corrupted;
        Integer links;
        Double maxPrice;
        Reading(String sentence) { this.sentence = sentence; }
    }

    static Reading read(String sentence, String reply) throws JSONException {
        String text = reply.trim();
        int start = text.indexOf('{'), end = text.lastIndexOf('}');
        if (start < 0 || end < start) throw new JSONException("Gemini 沒有回傳 JSON");
        JSONObject o = new JSONObject(text.substring(start, end + 1));
        Reading r = new Reading(sentence);
        JSONObject item = o.optJSONObject("item");
        if (item != null && !item.optString("name").trim().isEmpty()) {
            r.itemName = item.optString("name").trim();
            r.itemSource = item.optString("source").trim();
        }
        if (CATEGORIES.containsKey(o.optString("category"))) r.category = o.optString("category");
        String rarity = o.optString("rarity", "").toLowerCase(Locale.ROOT);
        if (rarity.matches("unique|rare|magic|normal")) r.rarity = rarity;
        JSONArray list = o.optJSONArray("conditions");
        for (int i = 0; list != null && i < list.length() && i < 12; i++) {
            JSONObject c = list.optJSONObject(i);
            if (c == null || c.optString("text").trim().isEmpty()) continue;
            Wanted w = new Wanted();
            w.text = c.optString("text").trim();
            w.source = c.optString("source").trim();
            w.type = java.util.Arrays.asList(TYPES).contains(c.optString("type")) ? c.optString("type") : "explicit";
            w.min = number(c, "min");
            w.max = number(c, "max");
            r.conditions.add(w);
        }
        if (o.has("corrupted") && !o.isNull("corrupted")) r.corrupted = o.optBoolean("corrupted");
        Double links = number(o, "links");
        if (links != null && links >= 1 && links <= 6) r.links = links.intValue();
        r.maxPrice = number(o, "maxPrice");
        if (r.maxPrice != null && r.maxPrice <= 0) r.maxPrice = null;
        String cur = o.optString("currency", "").toLowerCase(Locale.ROOT);
        r.currency = cur.matches("divine|chaos|exalted") ? cur : (r.maxPrice == null ? null : "chaos");
        return r;
    }

    private static Double number(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) return null;
        double v = o.optDouble(key, Double.NaN);
        return Double.isNaN(v) ? null : v;
    }

    /** 永久記憶優先：句子裡出現記住的寫法，就用記住的官方名稱（Gemini 漏掉的也補上）。 */
    static void applyMemory(Reading r, List<SearchMemory.Rule> rules) {
        String said = OfficialTerms.nameKey(r.sentence);
        for (SearchMemory.Rule rule : rules) {
            String key = rule.key();
            if (key.isEmpty() || !said.contains(key)) continue;
            if (SearchMemory.Rule.ITEM.equals(rule.kind)) {
                r.itemName = rule.target;
                r.itemSource = rule.source;
                r.itemFromMemory = true;
                continue;
            }
            Wanted hit = null;
            for (Wanted w : r.conditions) {
                String src = OfficialTerms.nameKey(w.source);
                if (!src.isEmpty() && (src.contains(key) || key.contains(src))) { hit = w; break; }
            }
            if (hit == null) for (Wanted w : r.conditions)
                if (OfficialTerms.statKey(w.text).equals(OfficialTerms.statKey(rule.target))) { hit = w; break; }
            if (hit == null) { hit = new Wanted(); r.conditions.add(hit); }
            hit.text = rule.target;
            hit.source = rule.source;
            if (!rule.type.isEmpty()) hit.type = rule.type;
            hit.fromMemory = true;
        }
    }

    /** 對照台服官方字庫表，轉成原本「幫我找」用的 Plan。對不到一字不差的會標「近似」。 */
    static TradeFinder.Plan toPlan(Reading r, OfficialTerms terms) {
        TradeFinder.Plan plan = new TradeFinder.Plan();
        plan.source = r.sentence;
        plan.gemini = true;
        if (r.itemName != null) {
            OfficialTerms.Item item = terms.exactItem(r.itemName);
            boolean exact = item != null;
            if (item == null) {
                List<OfficialTerms.Item> near = terms.searchItems(r.itemName, 1);
                item = near.isEmpty() ? null : near.get(0);
            }
            if (item != null) setItem(plan, item, r.itemSource, !exact, r.itemFromMemory);
        }
        if (plan.official == null && r.category != null) {
            plan.category = r.category;
            plan.categoryLabel = CATEGORIES.get(r.category);
        }
        if (r.rarity != null && plan.unique == null) {
            plan.rarity = r.rarity;
            for (String[] row : TradeFinder.RARITIES) if (row[0].equals(r.rarity)) plan.rarityLabel = row[1];
        }
        for (Wanted w : r.conditions) {
            OfficialTerms.Stat stat = terms.exactStat(w.text, w.type);
            boolean exact = stat != null;
            if (stat == null) {
                List<OfficialTerms.Stat> near = terms.searchStats(w.text, 1);
                stat = near.isEmpty() ? null : near.get(0);
            }
            if (stat == null) continue;
            plan.conditions.add(condition(stat, w.type, w.source, w.min, w.max, !exact, w.fromMemory));
        }
        plan.corrupted = r.corrupted;
        plan.links = r.links;
        plan.priceMax = r.maxPrice;
        plan.priceCurrency = r.currency;
        return plan;
    }

    /** 把物品放進 Plan（傳奇用名稱＋基底，其他用 type）。更正時也用這個。 */
    static void setItem(TradeFinder.Plan plan, OfficialTerms.Item item, String source, boolean approximate, boolean fromMemory) {
        plan.unique = null;
        plan.baseName = null;
        plan.baseRef = null;
        if ("unique".equals(item.kind)) plan.unique = new TradeFinder.Item(item.name, item.ref, item.baseName, item.baseRef, item.itemClass);
        else { plan.baseName = item.name; plan.baseRef = item.ref; }
        plan.official = item;
        plan.itemSource = source == null ? "" : source;
        plan.itemApproximate = approximate;
        plan.itemFromMemory = fromMemory;
        plan.category = null;
        plan.categoryLabel = null;
    }

    static void clearItem(TradeFinder.Plan plan) {
        plan.unique = null;
        plan.baseName = null;
        plan.baseRef = null;
        plan.official = null;
        plan.itemSource = "";
        plan.itemApproximate = false;
        plan.itemFromMemory = false;
    }

    /** 一條交易條件（官方文字＋代碼＋原文）。 */
    static TradeFinder.Condition condition(OfficialTerms.Stat stat, String type, String source, Double min, Double max,
                                           boolean approximate, boolean fromMemory) {
        String id = stat.idFor(type);
        TradeFinder.Condition c = new TradeFinder.Condition(id, stat.text);
        c.min = min == null ? null : (int) Math.floor(min);
        c.max = max == null ? null : (int) Math.ceil(max);
        c.source = source == null ? "" : source;
        c.statType = id.substring(0, id.indexOf('.'));
        c.approximate = approximate;
        c.fromMemory = fromMemory;
        return c;
    }
}
