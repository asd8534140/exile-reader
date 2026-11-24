package tw.poepocket.reader;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads new Steam chat messages for the account the user signed into on steamcommunity.com
 * (the same web chat endpoints https://steamcommunity.com/chat uses):
 *   GET steamcommunity.com/chat/clientjstoken                 → steamid + web access token (session cookies)
 *   GET api.steampowered.com/IFriendMessagesService/GetActiveMessageSessions/v1
 *   GET api.steampowered.com/IFriendMessagesService/GetRecentMessages/v1
 * No password is handled here; only the signed-in web session's cookies are used.
 * Plain Java (cookies injected) so the parsing can be tested on a JVM.
 */
final class SteamWebChat {
    static final long STEAMID64_BASE=76561197960265728L;
    static final String API="https://api.steampowered.com/IFriendMessagesService/";
    static final String TOKEN_URL="https://steamcommunity.com/chat/clientjstoken";

    interface Cookies {String forUrl(String url);}

    interface Sink {
        void text(String text,long fromAccount);
        void status(String status);
        void account(String name);
    }

    private final Cookies cookies;
    private final Sink sink;
    private final Map<Long,Long> seen=new HashMap<>();
    private volatile boolean running;
    private String token="", steamId="";
    private long tokenAt;
    private boolean primed;

    SteamWebChat(Cookies cookies,Sink sink) {this.cookies=cookies;this.sink=sink;}

    void stop() {running=false;}

    void run() {
        running=true;
        int failures=0;
        while (running) {
            try {
                poll();
                failures=0;
                sleep(3000);
            } catch (NotSignedIn missing) {
                sink.status("未登入 Steam（主畫面「Steam 網頁聊天」登入小號）");
                token="";
                sleep(30000);
            } catch (IOException error) {
                failures++;
                if (error.getMessage()!=null && error.getMessage().contains("HTTP 401")) token="";
                sink.status("連線失敗，"+Math.min(60,5*failures)+" 秒後重試（"+error.getMessage()+"）");
                sleep(Math.min(60000L,5000L*failures));
            }
        }
        sink.status("已停止");
    }

    private void sleep(long ms) {
        try {Thread.sleep(ms);} catch (InterruptedException stop) {running=false;}
    }

    static final class NotSignedIn extends IOException {NotSignedIn() {super("not signed in");}}

    private void ensureToken() throws IOException {
        if (!token.isEmpty() && System.currentTimeMillis()-tokenAt<6*3600_000L) return;
        JSONObject json=json(get(TOKEN_URL,true));
        if (!json.optBoolean("logged_in") || json.optString("token").isEmpty()) throw new NotSignedIn();
        token=json.optString("token");
        steamId=json.optString("steamid");
        tokenAt=System.currentTimeMillis();
        sink.account(json.optString("account_name",steamId));
    }

    void poll() throws IOException {
        ensureToken();
        JSONObject sessions=json(get(API+"GetActiveMessageSessions/v1/?only_sessions_with_messages=true&access_token="+enc(token),false));
        Map<Long,Long> latest=activeSessions(sessions);
        if (!primed) {
            // First poll: remember where every conversation is; only messages after this are processed.
            seen.putAll(latest);
            primed=true;
            sink.status("已連線 · 等待新訊息");
            return;
        }
        for (Map.Entry<Long,Long> session:latest.entrySet()) {
            long friend=session.getKey(), last=session.getValue();
            long before=seen.getOrDefault(friend,0L);
            if (last<=before) continue;
            String url=API+"GetRecentMessages/v1/?access_token="+enc(token)+"&steamid1="+steamId
                +"&steamid2="+(STEAMID64_BASE+friend)+"&count=20&most_recent_conversation=false&bbcode_format=false"
                +"&rtime32_start_time="+before;
            for (String text:newMessages(json(get(url,false)),friend,before)) sink.text(text,friend);
            seen.put(friend,last);
        }
        sink.status("已連線 · "+new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.ROOT).format(new java.util.Date()));
    }

    /** accountid_friend → last_message (unix seconds). Package-private for tests. */
    static Map<Long,Long> activeSessions(JSONObject body) {
        Map<Long,Long> out=new HashMap<>();
        JSONObject response=body.optJSONObject("response");
        JSONArray list=response==null?null:response.optJSONArray("message_sessions");
        if (list==null) return out;
        for (int i=0;i<list.length();i++) {
            JSONObject s=list.optJSONObject(i);
            if (s!=null && s.has("accountid_friend")) out.put(s.optLong("accountid_friend"),s.optLong("last_message"));
        }
        return out;
    }

    /** Messages written by the friend after `after`, oldest first, with chat escapes removed. */
    static java.util.List<String> newMessages(JSONObject body,long friend,long after) {
        java.util.List<JSONObject> found=new java.util.ArrayList<>();
        JSONObject response=body.optJSONObject("response");
        JSONArray list=response==null?null:response.optJSONArray("messages");
        if (list!=null) for (int i=0;i<list.length();i++) {
            JSONObject m=list.optJSONObject(i);
            if (m!=null && m.optLong("accountid")==friend && m.optLong("timestamp")>after) found.add(m);
        }
        found.sort((a,b)->a.optLong("timestamp")!=b.optLong("timestamp")?Long.compare(a.optLong("timestamp"),b.optLong("timestamp"))
            :Integer.compare(a.optInt("ordinal"),b.optInt("ordinal")));
        java.util.List<String> out=new java.util.ArrayList<>();
        for (JSONObject m:found) out.add(unescape(m.optString("message")));
        return out;
    }

    /** Steam chat escapes BBCode brackets as \[ and \]. */
    static String unescape(String text) {
        return text.replace("\\[","[").replace("\\]","]");
    }

    private static String enc(String value) {
        try {return URLEncoder.encode(value,"UTF-8");} catch (java.io.UnsupportedEncodingException impossible) {return value;}
    }

    private static JSONObject json(String text) throws IOException {
        try {return new JSONObject(text);} catch (org.json.JSONException bad) {throw new IOException("回應格式錯誤");}
    }

    private String get(String address,boolean withCookies) throws IOException {
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent",AppraiserEngine.APP_AGENT);
        if (withCookies) {
            String cookie=cookies.forUrl(address);
            if (cookie==null || cookie.isEmpty()) throw new NotSignedIn();
            c.setRequestProperty("Cookie",cookie);
        }
        try {
            int code=c.getResponseCode();
            if (code==401 || code==403) {
                if (withCookies) throw new NotSignedIn();
                throw new IOException("HTTP "+code);
            }
            if (code!=200) throw new IOException("HTTP "+code);
            try (InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[8192];
                for (int n;(n=in.read(buffer))!=-1;) {
                    out.write(buffer,0,n);
                    if (out.size()>2_000_000) throw new IOException("回應過大");
                }
                return out.toString("UTF-8");
            }
        } finally {c.disconnect();}
    }
}
