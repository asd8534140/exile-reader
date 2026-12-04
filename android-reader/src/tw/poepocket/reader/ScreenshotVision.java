package tw.poepocket.reader;

import android.content.Context;
import android.util.Base64;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 截圖查價第一步：整張截圖交給「AI 設定」選的那一家（Gemini／Claude／GPT）看圖，
 * 嚴格照抄原文（英文抄英文、中文抄中文），並分出物品種類、部位、勢力、物等、連線、汙染，
 * 稀有裝依顏色與分隔線把詞綴分成 附魔／基底（隱性）／破裂／一般／工藝。回傳結構化的 {@link Reading}。
 */
final class ScreenshotVision {
    /** 看圖一次最多等這麼久（圖片比文字慢），沒回應自動重試一次。 */
    static final long VISION_TIMEOUT_MS = 25000;

    static final String PROMPT = String.join("\n",
        "這是《流亡黯道》(Path of Exile 1) 的遊戲截圖（可能是繁體中文或英文客戶端，可能透過雲端串流）。",
        "找出畫面上目前選取的那一個物品說明框（有彩色標題列的黑底框）。有兩個說明框時（按 Alt 對比，另一個標示已裝備），只讀沒有標示已裝備的那一個，絕不混在一起。",
        "【嚴格保留原文，禁止翻譯】名稱、基底、每一條詞綴都照畫面上的原文逐字照抄：英文就抄英文（例：Recover 5% of Energy Shield when you Block），中文就抄中文。",
        "絕對不可以把任何一行翻譯成另一種語言，也不要改寫、補字或換成同義詞；看不清楚的字照看到的寫。數字、正負號、百分比完全照圖。",
        "只輸出一個 JSON 物件，不要任何其他文字：",
        "{\"found\":true,",
        " \"kind\":\"unique|gem|map|currency|rare|magic|normal\",   // 傳奇=橘色標題；技能／輔助寶石=青綠；地圖；通貨、碎片、聖甲蟲、命運卡、精髓、催化劑…都填 currency；稀有=黃色；魔法=藍色；普通=白色",
        " \"name\":\"標題第一行原文\", \"base\":\"基底名稱原文（傳奇、稀有的第二行；沒有就空字串）\",",
        " \"itemClass\":\"物品種類原文（例 戒指、Rings、胸甲、Body Armours；看不到就空字串）\",",
        " \"props\":[\"標題下方的物品屬性行原文，例 格擋機率: 25%、能量護盾: 120、每秒攻擊次數: 1.50（沒有就空陣列）\"],",
        " \"itemLevel\":數字或null, \"links\":最大連線數字或null, \"corrupted\":true/false,",
        " \"influences\":[\"shaper|elder|crusader|redeemer|hunter|warlord|searing|tangled\" 中有出現的],",
        " \"gemLevel\":數字或null, \"quality\":數字或null,",
        " \"mapTier\":數字或null, \"blighted\":true/false, \"blightRavaged\":true/false, \"mapModCount\":地圖詞綴條數或null, \"mapExtra\":\"地圖的其他特殊屬性原文（守衛勢力、譫妄層數…）\",",
        " \"mods\":{\"enchant\":[], \"implicit\":[], \"fractured\":[], \"explicit\":[], \"crafted\":[]}}",
        "詞綴分類依顏色與分隔線：附魔（enchant，最上面淺藍）、基底／隱性詞（implicit，第一條分隔線之後、下一條分隔線之前，含瓦爾詞）、",
        "破裂詞（fractured，偏金黃色）、工藝詞（crafted，淺藍色、通常在最下面）、其餘一般詞綴放 explicit。每條詞綴一個字串、一行一條；",
        "不要寫需求、插槽、斜體故事文字、使用說明、物品等級、品質、屬性（護甲、閃避等）。如果說明框有 { 前綴 … } 這種標題行或 (10-20) 範圍，不要抄標題行與範圍。",
        "詞綴底下灰色、用括號包起來的說明字（例 (Sapped enemies deal 20% less Damage)）不是詞綴，不要抄；只抄詞綴本體。基底詞（分隔線上方的固定詞綴）一定要放 implicit。",
        "畫面上沒有任何物品說明框時只輸出 {\"found\":false}。");

    /** AI 看圖的結果（全部是畫面原文）。 */
    static final class Reading {
        boolean found;
        String kind = "", name = "", base = "", itemClass = "", mapExtra = "";
        Integer itemLevel, links, gemLevel, quality, mapTier, mapModCount;
        boolean corrupted, blighted, blightRavaged;
        final List<String> influences = new ArrayList<>();
        /** {類型, 原文}：類型是 enchant／implicit／fractured／explicit／crafted。 */
        final List<String[]> mods = new ArrayList<>();
        /** 標題下方的物品屬性行（格擋機率、護甲…），字庫沒收錄基底時用來推部位。 */
        final List<String> props = new ArrayList<>();
        String provider = "", model = "";
        long millis;
        /** AI 回的 JSON 原文（存「上次的截圖查價」用：重開 App 時從這裡重建，不再叫看圖 AI）。 */
        String raw = "";
    }

    private ScreenshotVision() {}

    /** 讀 AI 回的 JSON（容許前後有 ``` 之類的字）。 */
    static Reading parse(String reply) throws JSONException {
        String text = reply == null ? "" : reply.trim();
        int start = text.indexOf('{'), end = text.lastIndexOf('}');
        if (start < 0 || end < start) throw new JSONException("AI 沒有回傳看得懂的內容");
        JSONObject o = new JSONObject(text.substring(start, end + 1));
        Reading r = new Reading();
        r.raw = text.substring(start, end + 1);
        r.found = o.optBoolean("found", true) && (!o.optString("name").trim().isEmpty() || !o.optString("base").trim().isEmpty());
        r.kind = o.optString("kind").trim().toLowerCase(java.util.Locale.ROOT);
        r.name = o.optString("name").trim();
        r.base = o.optString("base").trim();
        r.itemClass = o.optString("itemClass").trim();
        r.mapExtra = o.optString("mapExtra").trim();
        r.itemLevel = num(o, "itemLevel"); r.links = num(o, "links"); r.gemLevel = num(o, "gemLevel");
        r.quality = num(o, "quality"); r.mapTier = num(o, "mapTier"); r.mapModCount = num(o, "mapModCount");
        r.corrupted = o.optBoolean("corrupted"); r.blighted = o.optBoolean("blighted"); r.blightRavaged = o.optBoolean("blightRavaged");
        JSONArray inf = o.optJSONArray("influences");
        for (int i = 0; inf != null && i < inf.length(); i++) {
            String v = inf.optString(i).trim().toLowerCase(java.util.Locale.ROOT);
            if (v.matches("shaper|elder|crusader|redeemer|hunter|warlord|searing|tangled") && !r.influences.contains(v)) r.influences.add(v);
        }
        JSONArray props = o.optJSONArray("props");
        for (int i = 0; props != null && i < props.length() && r.props.size() < 20; i++) {
            String line = props.optString(i).trim();
            if (!line.isEmpty() && line.length() < 120) r.props.add(line);
        }
        JSONObject mods = o.optJSONObject("mods");
        for (String type : new String[]{"enchant", "implicit", "fractured", "explicit", "crafted"}) {
            JSONArray list = mods == null ? null : mods.optJSONArray(type);
            boolean inReminder = false;   // 灰色說明字被 AI 拆成好幾行：從「(」開頭那行跳到「)」那行
            for (int i = 0; list != null && i < list.length() && r.mods.size() < 40; i++) {
                String raw = list.optString(i).trim();
                if (inReminder) { if (raw.matches("(?s).*[)）]\\s*$")) inReminder = false; continue; }
                if (raw.matches("^[(（][^)）]*$")) { inReminder = true; continue; }
                String line = stripReminder(raw);
                if (!line.isEmpty() && line.length() < 300) r.mods.add(new String[]{type, line});
            }
        }
        return r;
    }

    /**
     * 拿掉詞綴後面的灰色括號說明字（例「Sap Enemies when you Block their Damage (Sapped enemies deal 20% less Damage)」→ 只留本體）；
     * 整行都是說明字就回空字串。只拿掉含文字的括號，(10-20) 這種數值範圍不動（交給 ScreenshotMods.clean）。
     */
    private static final java.util.regex.Pattern REMINDER = java.util.regex.Pattern.compile("(?s)\\s*[(（]([^()（）]*[A-Za-z\\u3400-\\u9fff][^()（）]*)[)）]\\s*$");

    static String stripReminder(String line) {
        if (line == null) return "";
        String s = line.trim();
        for (int i = 0; i < 3; i++) {
            java.util.regex.Matcher m = REMINDER.matcher(s);
            if (!m.find() || m.group(1).trim().matches("(?i)implicit|crafted|fractured|enchant(ed)?|隱性|固定|工藝|已工藝|破裂|附魔")) break;   // 類型標記留給 ScreenshotMods
            s = s.substring(0, m.start()).trim();
        }
        return s;
    }

    private static Integer num(JSONObject o, String key) {
        if (o.isNull(key) || !o.has(key)) return null;
        double d = o.optDouble(key, Double.NaN);
        if (Double.isNaN(d)) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d+").matcher(o.optString(key));
            return m.find() ? Integer.valueOf(m.group()) : null;
        }
        return (int) Math.round(d);
    }

    /** 看圖：用設定的供應商（接力打開時失敗就換下一家），每家逾時重試一次。 */
    static Reading read(Context context, byte[] jpeg) throws Exception { return read(context, jpeg, null); }

    /** 圖片上限（AI 官方的單張限制都在 5MB 左右；浮窗截圖壓縮後通常 0.3～1MB）。 */
    static final int MAX_IMAGE_BYTES = 4 * 1024 * 1024;

    /**
     * 看圖。only＝指定只用這一家（「換別家 AI 看這張」）；null＝用「AI 設定」選的那家（接力打開時失敗換下一家）。
     * 每家逾時只重試一次，不會無限重試。
     */
    static Reading read(Context context, byte[] jpeg, String only) throws Exception {
        if (jpeg == null || jpeg.length == 0) throw new IOException("截圖是空的，請再截一次。");
        if (jpeg.length > MAX_IMAGE_BYTES) throw new IOException("截圖太大（" + (jpeg.length / 1024) + " KB），AI 不收。請用「框選說明框再送」只送說明框。");
        StringBuilder why = new StringBuilder();
        int tried = 0;
        List<String> order = only != null ? java.util.Collections.singletonList(only) : BuyAi.order(BuyAi.provider(context), BuyAi.fallback(context));
        for (String p : order) {
            if (!BuyAi.configured(context, p)) continue;
            String key = BuyAi.readKey(context, p);
            if (key == null) continue;
            tried++;
            String model = BuyAi.store(context, p).model();
            long start = System.currentTimeMillis();
            try {
                String reply;
                try { reply = askOnce(p, key, model, jpeg); }
                catch (AiHttp.Timeout slow) { reply = askOnce(p, key, model, jpeg); }
                Reading r = parse(reply);
                r.provider = p; r.model = model; r.millis = System.currentTimeMillis() - start;
                return r;
            } catch (IOException | JSONException error) {
                if (why.length() > 0) why.append('\n');
                why.append(BuyAi.label(p)).append("：").append(describe(error));
            }
        }
        if (tried == 0 && only != null) throw new IOException(BuyAi.label(only) + " 還沒有鑰匙：請到「設定 → AI 設定」貼上。");
        if (tried == 0) throw new IOException("還沒有 AI 鑰匙：請到「設定 → AI 設定」貼上 Gemini（免費）、Claude 或 GPT 的鑰匙。");
        throw new IOException("AI 看圖失敗：\n" + why);
    }

    /** 看圖失敗的白話原因。 */
    static String describe(Exception error) {
        if (error instanceof AiHttp.Timeout) return "超過 " + (VISION_TIMEOUT_MS / 1000) + " 秒沒有回應（已重試一次）";
        if (error instanceof java.net.UnknownHostException || error instanceof java.net.ConnectException
            || error instanceof java.net.NoRouteToHostException || error instanceof javax.net.ssl.SSLException
            || error instanceof java.net.SocketException) return "網路斷線或連不上（" + error.getClass().getSimpleName() + "），請確認手機網路後再試";
        if (error instanceof JSONException) return "回覆的內容看不懂（不是 JSON）";
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    static String askOnce(String provider, String apiKey, String model, byte[] jpeg) throws IOException, JSONException {
        String b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP);
        if (BuyAi.GEMINI.equals(provider)) {
            JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray()
                    .put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
                    .put(new JSONObject().put("text", PROMPT)))))
                .put("generationConfig", new JSONObject().put("temperature", 0).put("responseMimeType", "application/json"));
            return GeminiSearch.askBody(apiKey, model, body, VISION_TIMEOUT_MS);
        }
        Map<String, String> headers = new HashMap<>();
        JSONObject body = new JSONObject().put("model", model);
        String url;
        if (BuyAi.CLAUDE.equals(provider)) {
            url = "https://api.anthropic.com/v1/messages";
            headers.put("x-api-key", apiKey.trim());
            headers.put("anthropic-version", BuyAi.ANTHROPIC_VERSION);
            body.put("max_tokens", 2048).put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", new JSONArray()
                .put(new JSONObject().put("type", "image").put("source", new JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", b64)))
                .put(new JSONObject().put("type", "text").put("text", PROMPT)))));
        } else {
            url = "https://api.openai.com/v1/chat/completions";
            headers.put("Authorization", "Bearer " + apiKey.trim());
            body.put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", new JSONArray()
                .put(new JSONObject().put("type", "text").put("text", PROMPT))
                .put(new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", "data:image/jpeg;base64," + b64))))))
                .put("response_format", new JSONObject().put("type", "json_object"));
            if (model.startsWith("gpt-4") || model.startsWith("gpt-3")) body.put("temperature", 0);
        }
        int[] status = new int[1];
        String text = AiHttp.post(url, headers, body.toString(), VISION_TIMEOUT_MS, status);
        if (status[0] == 413) throw new IOException(BuyAi.label(provider) + " 說圖片太大（413）：請用「框選說明框再送」只送說明框。");
        if (status[0] != 200) throw new IOException(BuyAi.friendlyError(provider, status[0], text));
        String out = BuyAi.replyText(provider, text);
        if (out.isEmpty()) throw new IOException(BuyAi.label(provider) + " 沒有回覆內容");
        return out;
    }
}
