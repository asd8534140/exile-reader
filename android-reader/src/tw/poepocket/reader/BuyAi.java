package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 買裝 AI 供應商：Gemini（預設）／Claude（小克）／GPT。三家的鑰匙與模型各存一份（切換不會洗掉其他家），
 * 鑰匙只送到各家官方網址。買裝每次最多等 8 秒，超過自動重試一次；「測試」最多等 5 秒。
 */
final class BuyAi {
    static final String GEMINI = "gemini", CLAUDE = "claude", GPT = "gpt";
    static final String[] IDS = {GEMINI, CLAUDE, GPT};
    static final String[] LABELS = {"Gemini", "Claude（小克）", "GPT"};
    static final long BUY_TIMEOUT_MS = GeminiSearch.ATTEMPT_MS, TEST_TIMEOUT_MS = 5000;
    /** 與 Claude 截圖查價相同的 API 版本標頭。 */
    static final String ANTHROPIC_VERSION = "2026-10-21";

    private BuyAi() {}

    static String label(String provider) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(provider)) return LABELS[i];
        return LABELS[0];
    }

    static String[] quickModels(String provider) {
        switch (provider) {
            case CLAUDE: return new String[]{"claude-sonnet-4-5", "claude-haiku-4-5"};
            case GPT: return new String[]{"gpt-4o-mini", "gpt-4.1-mini"};
            default: return new String[]{"gemini-3.5-flash-lite", "gemini-2.5-flash"};
        }
    }

    static String defaultModel(String provider) {
        switch (provider) {
            case CLAUDE: return "claude-haiku-4-5";
            case GPT: return "gpt-4o-mini";
            default: return GeminiKey.DEFAULT_MODEL;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("buy_ai", Context.MODE_PRIVATE);
    }

    static String provider(Context context) {
        String p = prefs(context).getString("provider", GEMINI);
        return CLAUDE.equals(p) || GPT.equals(p) ? p : GEMINI;
    }

    static void setProvider(Context context, String provider) {
        prefs(context).edit().putString("provider", provider).apply();
    }

    /** 這家的鑰匙＋模型存檔（Gemini 沿用原本的存檔）。 */
    static GeminiKey store(Context context, String provider) {
        switch (provider) {
            case CLAUDE: return new GeminiKey(context, "buy_claude", "poepocket.buyclaude.key", defaultModel(CLAUDE));
            case GPT: return new GeminiKey(context, "buy_gpt", "poepocket.buygpt.key", defaultModel(GPT));
            default: return new GeminiKey(context);
        }
    }

    /** 接力模式：選的那家失敗時，依 Gemini → Claude（小克）→ GPT 換下一家（只用有鑰匙的）。預設關。 */
    static boolean fallback(Context context) { return prefs(context).getBoolean("fallback", false); }

    static void setFallback(Context context, boolean on) { prefs(context).edit().putBoolean("fallback", on).apply(); }

    /** 這次要試的順序：選的那家先，接力打開時再依 Gemini → Claude → GPT 補上其他家。 */
    static java.util.List<String> order(String chosen, boolean fallback) {
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add(chosen);
        if (fallback) for (String p : IDS) if (!out.contains(p)) out.add(p);
        return out;
    }

    /** 買裝實際問 AI：依順序試有鑰匙的那幾家，回傳 {用到的供應商, 回覆}；全部失敗丟出各家原因。 */
    static String[] askChain(Context context, String sentence, List<SearchMemory.Rule> rules, List<String[]> learned,
                             java.util.function.Consumer<String> trying) throws Exception {
        StringBuilder why = new StringBuilder();
        int tried = 0;
        for (String p : order(provider(context), fallback(context))) {
            if (!configured(context, p)) continue;
            String key = readKey(context, p);
            if (key == null) continue;
            tried++;
            if (trying != null) trying.accept(p);
            try {
                return new String[]{p, ask(p, key, store(context, p).model(), sentence, rules, learned)};
            } catch (IOException | JSONException error) {
                if (why.length() > 0) why.append('\n');
                why.append(label(p)).append("：").append(error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
            }
        }
        if (tried == 0) throw new IOException("讀不到 " + label(provider(context)) + " 鑰匙，請到「設定 → AI 設定」重新貼上。");
        throw new IOException(tried > 1 ? "接力的每一家都失敗了：\n" + why : why.toString());
    }

    /**
     * 一般的 JSON 問答（截圖查價補救漏網詞綴用）：用目前設定的供應商（接力打開時依序換下一家），
     * 8 秒沒回應自動重試一次。回傳 {用到的供應商, 回覆}。
     */
    static String[] completeChain(Context context, String system, String user) throws Exception {
        StringBuilder why = new StringBuilder();
        int tried = 0;
        for (String p : order(provider(context), fallback(context))) {
            if (!configured(context, p)) continue;
            String key = readKey(context, p);
            if (key == null) continue;
            tried++;
            String model = store(context, p).model();
            try {
                try { return new String[]{p, completeOnce(p, key, model, system, user)}; }
                catch (AiHttp.Timeout first) { return new String[]{p, completeOnce(p, key, model, system, user)}; }
            } catch (IOException | JSONException error) {
                if (why.length() > 0) why.append('\n');
                why.append(label(p)).append("：").append(error instanceof AiHttp.Timeout ? "超過 8 秒沒有回應（已重試一次）"
                    : error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
            }
        }
        if (tried == 0) throw new IOException("沒有買裝 AI 鑰匙（設定 → AI 設定）");
        throw new IOException(why.toString());
    }

    /** 長文翻譯（PoB 筆記）：一段最多等這麼久，不自動重試（避免重複計費）。 */
    static final long TRANSLATE_TIMEOUT_MS = 90000;

    /**
     * 純文字長回覆（PoB 筆記翻譯用）：照「AI 設定」選的那家（接力打開時依序換下一家）。回傳 {用到的供應商, 回覆文字}。
     * 和買裝、截圖查價的呼叫分開，不影響它們的設定與逾時。
     */
    static String[] translateChain(Context context, String system, String user) throws Exception {
        StringBuilder why = new StringBuilder();
        int tried = 0;
        for (String p : order(provider(context), fallback(context))) {
            if (!configured(context, p)) continue;
            String key = readKey(context, p);
            if (key == null) continue;
            tried++;
            String model = store(context, p).model();
            try {
                String text;
                if (GEMINI.equals(p)) {
                    JSONObject body = new JSONObject()
                        .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", system))))
                        .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                            .put("parts", new JSONArray().put(new JSONObject().put("text", user)))))
                        .put("generationConfig", new JSONObject().put("temperature", 0).put("maxOutputTokens", 8192));
                    text = GeminiSearch.askBody(key, model, body, TRANSLATE_TIMEOUT_MS);
                } else {
                    int[] status = new int[1];
                    String raw = send(p, key, model, system, user, 8192, false, TRANSLATE_TIMEOUT_MS, status);
                    if (status[0] != 200) throw new IOException(friendlyError(p, status[0], raw));
                    text = replyText(p, raw);
                }
                if (text == null || text.trim().isEmpty()) throw new IOException(label(p) + " 沒有回覆內容");
                return new String[]{p, text};
            } catch (IOException | JSONException error) {
                if (why.length() > 0) why.append('\n');
                why.append(label(p)).append("：").append(error instanceof AiHttp.Timeout ? "超過 " + (TRANSLATE_TIMEOUT_MS / 1000) + " 秒沒有回應"
                    : error instanceof java.net.UnknownHostException || error instanceof java.net.ConnectException || error instanceof java.net.SocketException
                    ? "網路斷線或連不上" : error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
            }
        }
        if (tried == 0) throw new IOException("沒有 AI 鑰匙（設定 → AI 設定）");
        throw new IOException(why.toString());
    }

    private static String completeOnce(String provider, String key, String model, String system, String user) throws IOException, JSONException {
        if (GEMINI.equals(provider)) {
            JSONObject body = new JSONObject()
                .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", system))))
                .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", user)))))
                .put("generationConfig", new JSONObject().put("temperature", 0).put("responseMimeType", "application/json"));
            return GeminiSearch.askBody(key, model, body);
        }
        int[] status = new int[1];
        String text = send(provider, key, model, system, user, 1024, true, BUY_TIMEOUT_MS, status);
        if (status[0] != 200) throw new IOException(friendlyError(provider, status[0], text));
        return replyText(provider, text);
    }

    /** 有任何一家可以用（選的那家，或接力打開時的其他家）。 */
    static boolean anyConfigured(Context context) {
        for (String p : order(provider(context), fallback(context))) if (configured(context, p)) return true;
        return false;
    }

    /** Claude 沒另外存買裝鑰匙時，借用「截圖 AI 查價」的 Claude 鑰匙。 */
    static boolean configured(Context context, String provider) {
        if (store(context, provider).configured()) return true;
        return CLAUDE.equals(provider) && new ClaudeKey(context).configured();
    }

    static String readKey(Context context, String provider) throws Exception {
        GeminiKey store = store(context, provider);
        String key = store.configured() ? store.read() : null;
        if ((key == null || key.trim().isEmpty()) && CLAUDE.equals(provider)) {
            ClaudeKey claude = new ClaudeKey(context);
            if (claude.configured()) key = claude.read();
        }
        return key == null || key.trim().isEmpty() ? null : key.trim();
    }

    /** 買裝解析：回傳 AI 的 JSON 文字。8 秒沒回應自動中斷並重試一次。 */
    static String ask(String provider, String apiKey, String model, String sentence, List<SearchMemory.Rule> rules,
                      List<String[]> learned) throws IOException, JSONException {
        try {
            return askOnce(provider, apiKey, model, sentence, rules, learned);
        } catch (AiHttp.Timeout first) {
            try {
                return askOnce(provider, apiKey, model, sentence, rules, learned);
            } catch (AiHttp.Timeout again) {
                throw new IOException(label(provider) + " 超過 " + (BUY_TIMEOUT_MS / 1000) + " 秒沒有回應（已自動重試一次），請稍後再試或換模型。");
            }
        }
    }

    private static String askOnce(String provider, String apiKey, String model, String sentence, List<SearchMemory.Rule> rules,
                                  List<String[]> learned) throws IOException, JSONException {
        if (GEMINI.equals(provider)) return GeminiSearch.ask(apiKey, model, sentence, rules, learned);
        String system = GeminiSearch.systemPrompt(), user = GeminiSearch.userPrompt(sentence, rules, learned);
        int[] status = new int[1];
        String text = send(provider, apiKey, model, system, user, 2048, true, BUY_TIMEOUT_MS, status);
        if (status[0] != 200) throw new IOException(friendlyError(provider, status[0], text));
        String out = replyText(provider, text);
        if (out.isEmpty()) throw new IOException(label(provider) + " 沒有回覆內容，請再試一次。");
        return out;
    }

    /** 「測試」：用目前選的供應商與模型送一句很短的話；5 秒沒回應就中斷。成功回傳模型名稱。 */
    static String ping(String provider, String apiKey, String model) throws IOException, JSONException {
        String name = model == null || model.trim().isEmpty() ? defaultModel(provider) : model.trim();
        if (GEMINI.equals(provider)) return GeminiSearch.ping(apiKey, name, TEST_TIMEOUT_MS);
        int[] status = new int[1];
        String text = send(provider, apiKey, name, null, "請只回覆 OK", 16, false, TEST_TIMEOUT_MS, status);
        if (status[0] != 200) throw new IOException(friendlyError(provider, status[0], text));
        return name;
    }

    static String send(String provider, String apiKey, String model, String system, String user, int maxTokens, boolean json,
                       long timeoutMs, int[] status) throws IOException, JSONException {
        Map<String, String> headers = new HashMap<>();
        JSONObject body = new JSONObject().put("model", model);
        String url;
        if (CLAUDE.equals(provider)) {
            url = "https://api.anthropic.com/v1/messages";
            headers.put("x-api-key", apiKey.trim());
            headers.put("anthropic-version", ANTHROPIC_VERSION);
            body.put("max_tokens", maxTokens);
            if (system != null) body.put("system", system);
            body.put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", user)));
        } else {
            url = "https://api.openai.com/v1/chat/completions";
            headers.put("Authorization", "Bearer " + apiKey.trim());
            JSONArray messages = new JSONArray();
            if (system != null) messages.put(new JSONObject().put("role", "system").put("content", system));
            messages.put(new JSONObject().put("role", "user").put("content", user));
            body.put("messages", messages);
            if (json) body.put("response_format", new JSONObject().put("type", "json_object"));
            if (model.startsWith("gpt-4") || model.startsWith("gpt-3")) body.put("temperature", 0);   // 新型號不收 temperature
        }
        return AiHttp.post(url, headers, body.toString(), timeoutMs, status);
    }

    /** 取出回覆文字（Claude：content[].text；GPT：choices[0].message.content）。 */
    static String replyText(String provider, String response) throws JSONException {
        JSONObject o = new JSONObject(response);
        StringBuilder out = new StringBuilder();
        if (CLAUDE.equals(provider)) {
            JSONArray content = o.optJSONArray("content");
            for (int i = 0; content != null && i < content.length(); i++) {
                JSONObject c = content.getJSONObject(i);
                if ("text".equals(c.optString("type"))) out.append(c.optString("text"));
            }
        } else {
            JSONArray choices = o.optJSONArray("choices");
            JSONObject message = choices == null || choices.length() == 0 ? null : choices.getJSONObject(0).optJSONObject("message");
            if (message != null) out.append(message.optString("content"));
        }
        return out.toString().trim();
    }

    static String friendlyError(String provider, int status, String text) {
        if (GEMINI.equals(provider)) return GeminiSearch.friendlyError(status, text);
        String name = label(provider);
        switch (status) {
            case 400: return text != null && text.contains("model") ? "找不到或不支援這個 " + name + " 模型名稱，請改模型。"
                : name + " 不接受這次的請求（400）。";
            case 401: return name + " 鑰匙無效，請到「設定 → AI 設定」重新貼上。";
            case 403: return name + " 鑰匙沒有權限使用這個模型。";
            case 404: return "找不到這個 " + name + " 模型名稱，請改模型。";
            case 402: case 429: return name + " 額度不足或查太快，請稍等一下或檢查帳戶餘額。";
            case 500: case 502: case 503: case 529: return name + " 伺服器正在塞車，請過一下再試。";
            default: return name + " 暫時無法使用（" + status + "），請稍後再試。";
        }
    }
}
