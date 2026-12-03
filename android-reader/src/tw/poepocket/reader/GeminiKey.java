package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 買裝 AI 的 API 鑰匙與模型（Gemini／Claude／GPT 各一份，分開存，互不影響）：用 Android Keystore 加密存在手機，只送到各家官方。
 * Gemini 沿用原本的 "gemini_search"；Claude、GPT 是 1.29.5 新增的獨立存檔。
 */
final class GeminiKey {
    /** 買裝 Gemini 的預設模型（1.29.5 起；使用者指定，3.8 免費額度太容易塞車）。 */
    static final String DEFAULT_MODEL = "gemini-3.5-flash-lite";
    private final String alias, defaultModel;
    private final SharedPreferences prefs;

    GeminiKey(Context context) { this(context, "gemini_search", "poepocket.gemini.key", DEFAULT_MODEL); }

    GeminiKey(Context context, String prefsName, String alias, String defaultModel) {
        prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        this.alias = alias;
        this.defaultModel = defaultModel;
    }

    boolean configured() { return !prefs.getString("key", "").isEmpty(); }
    /** 存什麼就用什麼（空白＝預設）。 */
    String model() {
        String m = prefs.getString("model", "").trim();
        return m.isEmpty() ? defaultModel : m;
    }
    /** 選的或打的模型名稱原樣存下（不再自動改回別的型號）。 */
    void setModel(String model) {
        prefs.edit().putString("model", model == null ? "" : model.trim()).apply();
    }
    String masked() { String tail = prefs.getString("tail", ""); return tail.isEmpty() ? "未設定" : "已設定（…" + tail + "）"; }

    void save(String key) throws Exception {
        key = key.trim();   // 不限開頭（新鑰匙是 AQ. 開頭，舊的是 AIza），只要不是空白就收
        if (key.isEmpty()) throw new IllegalArgumentException("請先貼上鑰匙");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secret(true));
        byte[] encrypted = cipher.doFinal(key.getBytes(StandardCharsets.UTF_8));
        prefs.edit().putString("key", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
            .putString("tail", key.substring(Math.max(0, key.length() - 4))).apply();
    }

    String read() throws Exception {
        String stored = prefs.getString("key", "");
        if (stored.isEmpty()) return null;
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, secret(false), new GCMParameterSpec(128, Base64.decode(prefs.getString("iv", ""), Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(stored, Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }

    void clear() { prefs.edit().remove("key").remove("iv").remove("tail").apply(); }

    private SecretKey secret(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(alias, null);
        if (existing != null) return existing;
        if (!create) throw new java.security.KeyStoreException("Missing key");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return generator.generateKey();
    }
}
