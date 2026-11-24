package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;

/** 「網頁傳送」: listens on the user's private ntfy topic while the floating reader runs. */
final class WebRelay {
    private static final String PREFS="web_relay";
    private static NtfyClient client;
    private static Thread thread;
    private static volatile String status="未啟動";

    private WebRelay() {}

    static SharedPreferences prefs(Context context) {return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}

    static boolean enabled(Context context) {return prefs(context).getBoolean("enabled",false);}

    static String topic(Context context) {
        String topic=prefs(context).getString("topic","");
        if (!NtfyClient.validTopic(topic)) {
            topic=NtfyClient.newTopic();
            prefs(context).edit().putString("topic",topic).apply();
        }
        return topic;
    }

    static String address(Context context) {return NtfyClient.HOST+"/"+topic(context);}

    static String status() {return status;}

    /**
     * One-time setup link for the Steam overlay browser: a tiny self-contained page (data: URL, no
     * hosting) with a multi-line box that posts whatever is pasted to the user's ntfy topic.
     * The ntfy web UI's own message bar is single-line and would strip the item's line breaks.
     */
    static String senderLink(Context context) {return senderLink(topic(context));}

    static String senderLink(String topic) {
        String page="<meta charset=utf-8><title>POE</title><body style='background:#111;color:#eee;font:18px sans-serif'>"
            +"<p id=s>Ctrl+V</p><textarea id=t autofocus style='width:96%;height:70vh'></textarea><script>"
            +"t.onpaste=e=>{let v=e.clipboardData.getData('text');e.preventDefault();t.value='';s.textContent='...';"
            +"fetch('https://"+NtfyClient.HOST+"/"+topic+"',{method:'POST',body:v}).then(r=>s.textContent=(r.ok?'OK ':'ERR ')+v.length)"
            +".catch(x=>s.textContent='ERR '+x)}</script>";
        StringBuilder out=new StringBuilder("data:text/html,");
        for (byte b:page.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            int c=b&0xff;
            if (c>32 && c<127 && "%#\"<>`{}|^[]".indexOf(c)<0) out.append((char)c);
            else out.append('%').append(String.format(java.util.Locale.ROOT,"%02X",c));
        }
        return out.toString();
    }

    static synchronized void start(Context context) {
        if (thread!=null || !enabled(context)) return;
        String topic=topic(context);
        client=new NtfyClient(topic,new NtfyClient.Sink() {
            public void text(String text,String id) {
                if (ItemText.looksLikeItem(text)) ItemText.offer(text,"網頁傳送");
                else status="已連線 · 收到的文字不是 POE 物品（"+text.length()+" 字）";
            }
            public void status(String value) {status=value;}
        });
        thread=new Thread(client::run,"poe-web-relay");
        thread.setDaemon(true);
        thread.start();
    }

    static synchronized void stop() {
        if (client!=null) client.stop();
        if (thread!=null) thread.interrupt();
        client=null;thread=null;
        status="未啟動";
    }

    static synchronized void restart(Context context) {
        stop();
        start(context);
    }
}
