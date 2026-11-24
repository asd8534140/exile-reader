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

final class AiConfig {
    private static final String KEY_ALIAS="poepocket.ai.gateway";
    private final SharedPreferences storage;

    AiConfig(Context context) {
        storage=context.getSharedPreferences("ai_connection",Context.MODE_PRIVATE);
    }

    String endpoint() {return storage.getString("endpoint","");}
    int budget() {return storage.getInt("monthly_usd",3);}
    boolean enabled() {return storage.getBoolean("paid_enabled",false) && budget()>0 && !endpoint().isEmpty();}

    void savePolicy(int budget,boolean enabled) {
        storage.edit().putInt("monthly_usd",budget).putBoolean("paid_enabled",enabled && budget>0).apply();
    }

    AiLookup.Connection read() throws Exception {
        String endpoint=endpoint();
        if (endpoint.isEmpty()) return null;
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        byte[] iv=Base64.decode(storage.getString("iv",""),Base64.NO_WRAP);
        byte[] encrypted=Base64.decode(storage.getString("token",""),Base64.NO_WRAP);
        cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,iv));
        cipher.updateAAD(endpoint.getBytes(StandardCharsets.UTF_8));
        byte[] clear=cipher.doFinal(encrypted);
        try {
            return new AiLookup.Connection(endpoint,new String(clear,StandardCharsets.UTF_8));
        } finally {
            java.util.Arrays.fill(clear,(byte)0);
        }
    }

    void save(AiLookup.Connection connection) throws Exception {
        String endpoint=connection.endpoint.toString();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(true));
        cipher.updateAAD(endpoint.getBytes(StandardCharsets.UTF_8));
        byte[] clear=connection.token.getBytes(StandardCharsets.UTF_8);
        byte[] encrypted;
        try {
            encrypted=cipher.doFinal(clear);
        } finally {
            java.util.Arrays.fill(clear,(byte)0);
        }
        if (!storage.edit().putString("endpoint",endpoint)
            .putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
            .putString("token",Base64.encodeToString(encrypted,Base64.NO_WRAP)).commit()) {
            throw new java.io.IOException("Could not save AI connection");
        }
    }

    void clear() {storage.edit().remove("endpoint").remove("iv").remove("token")
        .putBoolean("paid_enabled",false).apply();}

    private SecretKey key(boolean create) throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing=(SecretKey)store.getKey(KEY_ALIAS,null);
        if (existing!=null) return existing;
        if (!create) throw new java.security.KeyStoreException("Missing gateway encryption key");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return generator.generateKey();
    }
}
