package tw.poepocket.reader;

import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/**
 * Receives item text pasted into the ntfy web page (https://ntfy.sh/&lt;topic&gt;) from the Steam
 * overlay browser.  ntfy is open-source (Apache-2.0/GPL-2.0) and needs no account; the random
 * topic name is the only secret.  Plain Java so it can be tested on a JVM and in CI.
 */
final class NtfyClient {
    static final String HOST="ntfy.sh";
    private static final String ALPHABET="abcdefghijkmnpqrstuvwxyz23456789";

    interface Sink {
        void text(String text,String id);
        void status(String status);
    }

    private final String topic;
    private final Sink sink;
    private volatile boolean running;
    private volatile HttpURLConnection current;
    private String lastId="";

    NtfyClient(String topic,Sink sink) {this.topic=topic;this.sink=sink;}

    /** Short, unguessable topic such as "poe-7k3m9x2q4w8z6r5t" (about 82 bits). */
    static String newTopic() {
        SecureRandom random=new SecureRandom();
        StringBuilder out=new StringBuilder("poe-");
        for (int i=0;i<16;i++) out.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        return out.toString();
    }

    static boolean validTopic(String topic) {return topic!=null && topic.matches("[a-zA-Z0-9_-]{8,64}");}

    /** Blocking loop: keeps one JSON stream open and reconnects with back-off until stop(). */
    void run() {
        running=true;
        int failures=0;
        while (running) {
            try {
                sink.status("連線中");
                stream();
                failures=0;
            } catch (IOException error) {
                if (!running) break;
                failures++;
                sink.status("連線中斷，"+Math.min(30,2*failures)+" 秒後重試（"+error.getClass().getSimpleName()+"）");
            }
            if (!running) break;
            try {Thread.sleep(Math.min(30000L,2000L*Math.max(1,failures)));}
            catch (InterruptedException stop) {break;}
        }
        sink.status("已停止");
    }

    void stop() {
        running=false;
        HttpURLConnection open=current;
        if (open!=null) open.disconnect();
    }

    private void stream() throws IOException {
        // since=<last id> replays anything sent while the phone was reconnecting; first start: last 2 minutes.
        String since=lastId.isEmpty()?"2m":lastId;
        HttpURLConnection connection=(HttpURLConnection)new URL("https://"+HOST+"/"+topic+"/json?since="+since).openConnection();
        current=connection;
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(120000); // ntfy sends a keepalive event about every 45 s
        connection.setRequestProperty("User-Agent",AppraiserEngine.APP_AGENT);
        try (BufferedReader in=new BufferedReader(new InputStreamReader(connection.getInputStream(),StandardCharsets.UTF_8))) {
            if (connection.getResponseCode()!=200) throw new IOException("HTTP "+connection.getResponseCode());
            sink.status("已連線");
            for (String line;running && (line=in.readLine())!=null;) handle(line);
        } finally {
            connection.disconnect();
            current=null;
        }
    }

    /** One line of the ntfy JSON stream. Returns the item text delivered, or null. Package-private for tests. */
    String handle(String line) {
        JSONObject event;
        try {event=new JSONObject(line);} catch (org.json.JSONException bad) {return null;}
        if (!"message".equals(event.optString("event"))) return null;
        String id=event.optString("id");
        if (!id.isEmpty()) {
            if (id.equals(lastId)) return null;
            lastId=id;
        }
        String text=event.optString("message");
        JSONObject attachment=event.optJSONObject("attachment");
        // Messages over 4096 bytes arrive as a text attachment hosted on the same server.
        if (attachment!=null) {
            String url=attachment.optString("url");
            try {
                if (allowedAttachment(url) && attachment.optLong("size",0)<=200_000) text=download(url);
            } catch (IOException error) {
                sink.status("附件下載失敗："+error.getClass().getSimpleName());
                return null;
            }
        }
        if (text==null || text.isEmpty()) return null;
        sink.text(text,id);
        return text;
    }

    static boolean allowedAttachment(String address) {
        try {
            URL url=new URL(address);
            return "https".equals(url.getProtocol()) && HOST.equals(url.getHost()) && url.getPort()==-1;
        } catch (IOException bad) {return false;}
    }

    private static String download(String address) throws IOException {
        HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("User-Agent",AppraiserEngine.APP_AGENT);
        try (InputStream in=connection.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[8192];
            for (int n;(n=in.read(buffer))!=-1;) {
                out.write(buffer,0,n);
                if (out.size()>200_000) throw new IOException("too large");
            }
            return out.toString("UTF-8");
        } finally {connection.disconnect();}
    }
}
