package tw.poepocket.quickprice;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 呼叫 Google Gemini（免費版 API 鑰匙）把玩家的口語句子翻成台服官方名稱。
 * 每次呼叫只送「這一句」＋「永久記憶規則」，沒有任何對話歷史，所以每次查詢都互相獨立。
 */
final class Gemini {
    static final String DEFAULT_MODEL = "gemini-3.5-flash-lite";
    /** 設定的模型名稱不存在（404）時改用的備援模型。 */
    static final String FALLBACK_MODEL = "gemini-flash-latest";

    static String systemPrompt() {
        StringBuilder cats = new StringBuilder();
        for (Map.Entry<String, String> c : Plan.CATEGORIES.entrySet())
            cats.append(c.getKey()).append("=").append(c.getValue()).append("、");
        return String.join("\n",
            "你是《流亡黯道》(Path of Exile 1) 台服官方交易市集的查詢翻譯員。玩家會用簡寫、錯字、口語描述想買的東西。",
            "只輸出一個 JSON 物件，不要任何其他文字，格式如下：",
            "{\"item\":{\"name\":\"台服官方完整物品名稱\",\"source\":\"玩家原文中對應的字\"} 或 null,",
            " \"category\":\"物品類別代碼\" 或 null,",
            " \"conditions\":[{\"type\":\"implicit|explicit|pseudo|enchant|fractured|crafted\",\"text\":\"台服官方詞綴文字，數字改成 #\",\"source\":\"玩家原文片段\",\"min\":數字或null,\"max\":數字或null}],",
            " \"corrupted\":true/false/null, \"links\":數字或null, \"maxPrice\":數字或null, \"currency\":\"divine|chaos|exalted\" 或 null}",
            "規則：",
            "1. 物品名稱與詞綴文字必須是台服官方繁體中文，一字不差。例：「風暴籠罩」、「腐化之血對你沒有影響」、「# 最大生命」、「#% 火焰抗性」、「#% 移動速度」。",
            "2. 「瓦」「瓦出」「瓦詞」「隱性」「固定詞綴」代表 type=implicit，且通常已腐化（corrupted=true）。一般詞綴用 explicit。",
            "3. 「總抗」「抗性總和」「總生命」等加總條件用 type=pseudo，例：「+#% 總抗性」、「+#% 元素抗性」、「+# 最大生命」。",
            "4. 數字條件放在 min／max，text 裡的數字一律改成 #。「80以上」→min=80；「最多10」→max=10。",
            "5. 「六連」「6L」→links=6。「1D」「1神聖」→maxPrice=1,currency=divine；「C」「混沌」→chaos；「E」「崇高」→exalted。「已腐化」→corrupted=true；「未腐化」→corrupted=false。",
            "6. 沒有指定物品名稱時，可用 category 指定類別（只能用這些代碼）：" + cats,
            "7. 個人記憶規則的優先順序最高：玩家原文出現規則左邊的寫法時，一定要使用右邊的官方名稱。",
            "8. 只根據這一次的句子判斷，不要沿用任何先前的查詢或條件。看不懂的部分就省略，不要自己編造。");
    }

    static String userPrompt(String sentence, List<Rule> rules) {
        StringBuilder b = new StringBuilder();
        if (!rules.isEmpty()) {
            b.append("個人記憶規則（最高優先）：\n");
            for (int i = 0; i < rules.size() && i < 300; i++) {
                Rule r = rules.get(i);
                b.append("- ").append(r.source).append(" ＝ ").append(r.target)
                 .append(Rule.ITEM.equals(r.kind) ? "（物品名稱）" : "（詞綴，type=" + (r.type.isEmpty() ? "explicit" : r.type) + "）")
                 .append('\n');
            }
            b.append('\n');
        }
        return b.append("玩家這次的句子：").append(sentence).toString();
    }

    static JSONObject requestBody(String sentence, List<Rule> rules) throws JSONException {
        return new JSONObject()
            .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", systemPrompt()))))
            .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", userPrompt(sentence, rules))))))
            .put("generationConfig", new JSONObject().put("temperature", 0).put("responseMimeType", "application/json"));
    }

    /** 送出並回傳 Gemini 的文字回覆（JSON 字串）。 */
    static String ask(String apiKey, String model, String sentence, List<Rule> rules) throws IOException, JSONException {
        String body = requestBody(sentence, rules).toString();
        String name = model == null || model.trim().isEmpty() ? DEFAULT_MODEL : model.trim();
        Response r = post(name, apiKey, body);
        if (r.status == 404 && !name.equals(FALLBACK_MODEL)) r = post(FALLBACK_MODEL, apiKey, body);
        if (r.status != 200) throw new IOException(friendlyError(r.status, r.text));
        JSONObject data = new JSONObject(r.text);
        JSONArray candidates = data.optJSONArray("candidates");
        JSONObject content = candidates == null || candidates.length() == 0 ? null : candidates.getJSONObject(0).optJSONObject("content");
        JSONArray parts = content == null ? null : content.optJSONArray("parts");
        StringBuilder text = new StringBuilder();
        for (int i = 0; parts != null && i < parts.length(); i++) {
            JSONObject p = parts.getJSONObject(i);
            if (!p.optBoolean("thought")) text.append(p.optString("text"));
        }
        if (text.length() == 0) throw new IOException("Gemini 沒有回覆內容，請再試一次。");
        return text.toString();
    }

    static String friendlyError(int status, String text) {
        switch (status) {
            case 400: return text.contains("API_KEY") || text.contains("API key")
                ? "Gemini 鑰匙無效，請到設定頁重新貼上。" : "Gemini 不接受這次的請求（400）。";
            case 401: case 403: return "Gemini 鑰匙沒有權限，請確認鑰匙是否正確。";
            case 404: return "找不到設定的 Gemini 模型，請到設定頁改模型名稱。";
            case 429: return "Gemini 免費額度暫時用完或查太快，請稍等一下再試。";
            default: return "Gemini 暫時無法使用（" + status + "），請稍後再試。";
        }
    }

    private static final class Response {
        final int status; final String text;
        Response(int status, String text) { this.status = status; this.text = text; }
    }

    private static Response post(String model, String apiKey, String body) throws IOException {
        URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent");
        HttpURLConnection http = (HttpURLConnection) url.openConnection();
        try {
            http.setConnectTimeout(15000);
            http.setReadTimeout(60000);
            http.setRequestMethod("POST");
            http.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            http.setRequestProperty("x-goog-api-key", apiKey.trim());
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            http.setDoOutput(true);
            http.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = http.getOutputStream()) { out.write(bytes); }
            int status = http.getResponseCode();
            try (InputStream in = status >= 400 ? http.getErrorStream() : http.getInputStream()) {
                return new Response(status, in == null ? "" : read(in));
            }
        } finally { http.disconnect(); }
    }

    static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) != -1; ) {
            out.write(buf, 0, n);
            if (out.size() > 4_000_000) throw new IOException("回應過大");
        }
        return out.toString("UTF-8");
    }
}
