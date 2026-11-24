package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.CookieManager;

/** 「Steam 網頁聊天」: polls the signed-in Steam web chat while the floating reader runs. */
final class SteamChatReceiver {
    private static final String PREFS="steam_web_chat";
    private static SteamWebChat client;
    private static Thread thread;
    private static volatile String status="未啟動（浮窗開著時才會接收）";

    private SteamChatReceiver() {}

    static SharedPreferences prefs(Context context) {return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}

    static boolean enabled(Context context) {return prefs(context).getBoolean("enabled",true);}

    static String account(Context context) {return prefs(context).getString("account","");}

    static String status() {return status;}

    static boolean hasSession() {
        String cookie=CookieManager.getInstance().getCookie("https://steamcommunity.com/");
        return cookie!=null && cookie.contains("steamLoginSecure");
    }

    static synchronized void start(Context context) {
        if (thread!=null || !enabled(context)) return;
        Context app=context.getApplicationContext();
        client=new SteamWebChat(url->CookieManager.getInstance().getCookie(url),new SteamWebChat.Sink() {
            public void text(String text,long from) {
                if (ItemText.looksLikeItem(text)) ItemText.offer(text,"Steam 聊天");
            }
            public void status(String value) {status=value;}
            public void account(String name) {prefs(app).edit().putString("account",name).apply();}
        });
        thread=new Thread(client::run,"poe-steam-chat");
        thread.setDaemon(true);
        thread.start();
    }

    static synchronized void stop() {
        if (client!=null) client.stop();
        if (thread!=null) thread.interrupt();
        client=null;thread=null;
        status="未啟動（浮窗開著時才會接收）";
    }

    static synchronized void restart(Context context) {stop();start(context);}

    /** Forget the Steam web session (cookies for Steam hosts only). */
    static void signOut(Context context) {
        CookieManager cookies=CookieManager.getInstance();
        for (String host:new String[]{"https://steamcommunity.com","https://store.steampowered.com",
                "https://login.steampowered.com","https://help.steampowered.com","https://api.steampowered.com"}) {
            String all=cookies.getCookie(host);
            if (all==null) continue;
            for (String part:all.split(";")) {
                String name=part.split("=",2)[0].trim();
                if (name.isEmpty()) continue;
                cookies.setCookie(host,name+"=; Max-Age=0; Path=/");
                cookies.setCookie(host,name+"=; Max-Age=0; Path=/; Domain="+android.net.Uri.parse(host).getHost());
            }
        }
        cookies.flush();
        prefs(context).edit().remove("account").apply();
    }
}
