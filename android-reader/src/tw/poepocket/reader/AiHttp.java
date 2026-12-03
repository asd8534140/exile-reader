package tw.poepocket.reader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 買裝 AI（Gemini／Claude／GPT）共用的送出：整次請求有硬性時限（連線＋等回覆合計），時間到就直接切斷連線，
 * 不會卡在「測試中」或「解析中」。純 Java。
 */
final class AiHttp {
    /** 超過時限：呼叫端可以決定要不要重試。 */
    static final class Timeout extends IOException {
        final long millis;
        Timeout(long millis) { super("超過 " + (millis / 1000) + " 秒沒有回應"); this.millis = millis; }
    }

    private static final ScheduledExecutorService WATCHDOG = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ai-timeout");
        t.setDaemon(true);
        return t;
    });

    private AiHttp() {}

    /** POST JSON；回傳回覆文字（錯誤時是錯誤內容），HTTP 狀態碼放 status[0]。只接受官方 https 網址。 */
    static String post(String url, Map<String, String> headers, String body, long timeoutMs, int[] status) throws IOException {
        if (!url.startsWith("https://generativelanguage.googleapis.com/") && !url.startsWith("https://api.anthropic.com/")
            && !url.startsWith("https://api.openai.com/")) throw new IOException("不是官方網址");
        HttpURLConnection http = (HttpURLConnection) new URL(url).openConnection();
        AtomicBoolean fired = new AtomicBoolean();
        ScheduledFuture<?> guard = WATCHDOG.schedule(() -> { fired.set(true); http.disconnect(); }, timeoutMs, TimeUnit.MILLISECONDS);
        try {
            int limit = (int) Math.max(1000, timeoutMs);
            http.setConnectTimeout(limit);
            http.setReadTimeout(limit);
            http.setInstanceFollowRedirects(false);
            http.setRequestMethod("POST");
            http.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            for (Map.Entry<String, String> h : headers.entrySet()) http.setRequestProperty(h.getKey(), h.getValue());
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
        } catch (IOException error) {
            if (fired.get() || error instanceof java.net.SocketTimeoutException) throw new Timeout(timeoutMs);
            throw error;
        } finally {
            guard.cancel(false);
            http.disconnect();
        }
    }
}
