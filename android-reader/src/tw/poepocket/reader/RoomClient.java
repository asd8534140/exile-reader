package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

/**
 * 教學聊天室（使用者自己的 Cloudflare Worker）的用戶端：網址＋密碼存在這支手機（密碼用 Android Keystore 加密），
 * 只連到使用者設定的那一個 https 網址。做兩件事：同步已驗證的規則包、把查不懂的句子丟進聊天室。
 * 不會自動送任何資料：每次都由使用者按按鈕。
 */
final class RoomClient {
    private static final String ALIAS="poepocket.room.token";
    private static final int MAX_RESPONSE=256*1024;
    private final SharedPreferences prefs;

    RoomClient(Context context) {prefs=context.getApplicationContext().getSharedPreferences("teach_room",Context.MODE_PRIVATE);}

    boolean configured() {return !prefs.getString("url","").isEmpty() && !prefs.getString("token","").isEmpty();}
    String url() {return prefs.getString("url","");}
    String host() {String u=url();return u.isEmpty()?"未設定":u.replaceFirst("^https://","");}

    /** Only a plain https origin: no path, no credentials, no http. Returns the origin without a trailing slash. */
    static String normalizeUrl(String typed) {
        String u=typed==null?"":typed.trim();
        while (u.endsWith("/")) u=u.substring(0,u.length()-1);
        if (!u.matches("https://[A-Za-z0-9]([A-Za-z0-9.-]{0,120}[A-Za-z0-9])?(:\\d{2,5})?"))
            throw new IllegalArgumentException("網址要像 https://名稱.xxx.workers.dev（只能 https，不要有後面的路徑）");
        return u;
    }

    /** Pure: the headers every request carries (the password is sent only as a Bearer token over https). */
    static Map<String,String> headers(String token,String nonce,long nowSeconds) {
        Map<String,String> h=new LinkedHashMap<>();
        h.put("Authorization","Bearer "+token);
        h.put("X-Nonce",nonce);
        h.put("X-Time",String.valueOf(nowSeconds));
        h.put("User-Agent","PoeReader-room/1.0");   // Cloudflare blocks the default Java user agent
        return h;
    }

    /**
     * 密碼只屬於當初輸入它時的那個網址：換了網址卻沒重填密碼，舊密碼可能被送到新主機（GPT #7248227732-4）。
     * Pure: true when saving {@code newOrigin} must come with a newly typed password.
     */
    static boolean needsNewToken(String savedOrigin,boolean hasToken,String newOrigin,String typedToken) {
        boolean typed=typedToken!=null && !typedToken.trim().isEmpty();
        return !typed && hasToken && savedOrigin!=null && !savedOrigin.isEmpty() && !savedOrigin.equals(newOrigin);
    }

    void save(String url,String token) throws Exception {
        String origin=normalizeUrl(url);
        if (needsNewToken(prefs.getString("token_origin",prefs.getString("url","")),!prefs.getString("token","").isEmpty(),origin,token))
            throw new IllegalArgumentException("換了聊天室網址，請重新輸入這個網址的密碼（舊密碼不會送到新網址）");
        SharedPreferences.Editor edit=prefs.edit().putString("url",origin);
        if (token!=null && !token.trim().isEmpty()) {
            edit.putString("token_origin",origin);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,secret(true));
            byte[] encrypted=cipher.doFinal(token.trim().getBytes(StandardCharsets.UTF_8));
            edit.putString("token",Base64.encodeToString(encrypted,Base64.NO_WRAP)).putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP));
        }
        edit.apply();
    }

    void clear() {prefs.edit().clear().apply();}

    private String readToken() throws Exception {
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,secret(false),new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(prefs.getString("token",""),Base64.NO_WRAP)),StandardCharsets.UTF_8);
    }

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

    /** Blocking (call off the main thread). Returns the response body; throws IOException with a readable message. */
    private String call(String method,String path,String body) throws Exception {
        if (!configured()) throw new IOException("還沒設定聊天室（網址＋密碼）");
        String bound=prefs.getString("token_origin","");
        if (bound.isEmpty()) prefs.edit().putString("token_origin",url()).apply();   // older installs: bind to the address in use
        else if (!bound.equals(url())) throw new IOException("密碼屬於另一個聊天室網址，請到設定重新輸入密碼");
        HttpURLConnection c=(HttpURLConnection)new URL(url()+path).openConnection();
        try {
            c.setInstanceFollowRedirects(false);   // never carry the password to wherever a redirect points
            c.setRequestMethod(method);
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            for (Map.Entry<String,String> h:headers(readToken(),UUID.randomUUID().toString().replace("-",""),System.currentTimeMillis()/1000).entrySet()) c.setRequestProperty(h.getKey(),h.getValue());
            if (body!=null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/json");
                c.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code=c.getResponseCode();
            InputStream in=code>=400?c.getErrorStream():c.getInputStream();
            String text=in==null?"":read(in);
            if (code>=300 && code<400) throw new IOException("聊天室要求轉到別的網址（"+code+"），為了保護密碼已停止；請確認設定裡的網址");
            if (code==401) throw new IOException("密碼不對或已過期（請到設定重新輸入）");
            if (code>=400) throw new IOException("聊天室回應 "+code+(text.length()<120?"："+text:""));
            return text;
        } finally {c.disconnect();}
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buf=new byte[8192];
        for (int n;(n=in.read(buf))>0;) {
            out.write(buf,0,n);
            if (out.size()>MAX_RESPONSE) throw new IOException("回應太大");
        }
        return out.toString("UTF-8");
    }

    /** Downloads the verified rule pack and merges it (only words the app recognises; the player's own words win). */
    String sync(Context context) throws Exception {
        return LearnedTerms.importPack(context,call("GET","/api/rulepack",null));
    }

    /** 教學進度: the room's latest cases with their rules (read only); the raw JSON for {@link TeachStatus#read}. */
    String cases() throws Exception {return call("GET","/api/cases",null);}

    /** Sends one sentence the app could not read into the chat room; returns a short confirmation. */
    String submit(String sentence) throws Exception {
        String text=call("POST","/api/ask",new JSONObject().put("sentence",sentence).toString());
        long id=new JSONObject(text).getJSONObject("case").optLong("id");
        return "已送進聊天室（#"+id+"），小克驗證後再按「同步規則包」";
    }
}
