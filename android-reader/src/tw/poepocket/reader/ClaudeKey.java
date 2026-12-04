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

/** The user's own Anthropic API key, encrypted with an Android Keystore key; sent only to api.anthropic.com. */
final class ClaudeKey {
    private static final String ALIAS="poepocket.anthropic.key";
    static final String HAIKU="claude-haiku-5-5", SONNET="claude-sonnet-5-5";
    private final SharedPreferences prefs;
    private final Context context;

    ClaudeKey(Context context) {this.context=context;prefs=context.getSharedPreferences("claude_vision",Context.MODE_PRIVATE);}

    /** Old separate key (kept for people who saved one before 1.29.8). */
    private boolean own() {return !prefs.getString("key","").isEmpty();}
    /** The Claude key saved in the unified「AI 設定」page. */
    private GeminiKey unified() {return BuyAi.store(context,BuyAi.CLAUDE);}
    boolean configured() {return own() || unified().configured();}
    boolean enabled() {return configured() && prefs.getBoolean("enabled",true);}
    void setEnabled(boolean on) {prefs.edit().putBoolean("enabled",on).apply();}
    String model() {return prefs.getString("model",HAIKU);}
    void setModel(String model) {prefs.edit().putString("model",model).apply();}
    /** When true and the cheap model fails to produce item text, retry once with Sonnet. */
    boolean fallback() {return prefs.getBoolean("fallback",false);}
    void setFallback(boolean on) {prefs.edit().putBoolean("fallback",on).apply();}
    String masked() {String tail=prefs.getString("tail","");return tail.isEmpty()?(unified().configured()?"AI 設定裡的 Claude 鑰匙":"未設定"):"sk-ant-…"+tail;}

    void save(String key) throws Exception {
        key=key.trim();
        if (!key.matches("sk-ant-[A-Za-z0-9_-]{20,300}")) throw new IllegalArgumentException("金鑰格式不對，應該是 sk-ant- 開頭的一長串");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,secret(true));
        byte[] encrypted=cipher.doFinal(key.getBytes(StandardCharsets.UTF_8));
        prefs.edit().putString("key",Base64.encodeToString(encrypted,Base64.NO_WRAP))
            .putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
            .putString("tail",key.substring(key.length()-4)).putBoolean("enabled",true).apply();
    }

    String read() throws Exception {
        String stored=prefs.getString("key","");
        if (stored.isEmpty()) {
            GeminiKey shared=unified();
            String key=shared.configured()?shared.read():null;
            return key==null || key.trim().isEmpty()?null:key.trim();
        }
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,secret(false),new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(stored,Base64.NO_WRAP)),StandardCharsets.UTF_8);
    }

    void clear() {prefs.edit().remove("key").remove("iv").remove("tail").apply();}

    private static SecretKey secret(boolean create) throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing=(SecretKey)store.getKey(ALIAS,null);
        if (existing!=null) return existing;
        if (!create) throw new java.security.KeyStoreException("Missing key");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return generator.generateKey();
    }
}
