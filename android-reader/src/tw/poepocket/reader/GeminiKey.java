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

/** 使用者自己的 Google Gemini（免費版）API 鑰匙：用 Android Keystore 加密存在手機，只送到 Google 官方。 */
final class GeminiKey {
    private static final String ALIAS = "poepocket.gemini.key";
    /** 預設模型（Gemini 免費額度可用）；找不到時 GeminiSearch 會自動改用 gemini-flash-latest。 */
    /** 買裝解析與「測試連線」共用的預設模型（1.29.2 起；穩定版）。 */
    static final String DEFAULT_MODEL = "gemini-2.5-flash";
    /** 舊版預設：存著這個的視為「用預設」，自動換成新的預設。 */
    static final String OLD_DEFAULT = "gemini-3.5-flash-lite";
    private final SharedPreferences prefs;

    GeminiKey(Context context) { prefs = context.getSharedPreferences("gemini_search", Context.MODE_PRIVATE); }

    boolean configured() { return !prefs.getString("key", "").isEmpty(); }
    String model() {
        String m = prefs.getString("model", "").trim();
        return m.isEmpty() || m.equals(OLD_DEFAULT) ? DEFAULT_MODEL : m;
    }
    /** 填的是預設（或空白）就存空字串，之後預設更新會自動跟上。 */
    void setModel(String model) {
        String m = model == null ? "" : model.trim();
        prefs.edit().putString("model", m.equals(DEFAULT_MODEL) || m.equals(OLD_DEFAULT) ? "" : m).apply();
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

    private static SecretKey secret(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
        if (existing != null) return existing;
        if (!create) throw new java.security.KeyStoreException("Missing key");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return generator.generateKey();
    }
}
