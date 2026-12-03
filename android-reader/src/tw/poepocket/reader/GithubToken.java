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

/** 檢查更新用的 GitHub 唯讀權杖（私人倉庫要有它才讀得到發布版）：用 Android Keystore 加密存在手機，只送到 api.github.com。 */
final class GithubToken {
    private static final String ALIAS = "poepocket.github.token";
    private final SharedPreferences prefs;

    GithubToken(Context context) { prefs = context.getSharedPreferences("github_update", Context.MODE_PRIVATE); }

    boolean configured() { return !prefs.getString("key", "").isEmpty(); }
    String masked() { String tail = prefs.getString("tail", ""); return tail.isEmpty() ? "未設定" : "已設定（…" + tail + "）"; }

    void save(String key) throws Exception {
        key = key.trim();   // 只要不是空白就收
        if (key.isEmpty()) throw new IllegalArgumentException("請先貼上權杖");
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
