package tw.poepocket.reader;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs the bundled ExileAppraiser v0.3.13 PoE1 core (assets/appraiser/exile-core.js) in a hidden
 * WebView.  Data files are served from APK assets on a private virtual https host; trade-site
 * requests go through Java so they are limited to the two official trade hosts.
 */
final class AppraiserEngine {
    static final String APP_AGENT="exile-reader/1.29.15 ExileAppraiser-core/0.3.13";
    /** WebView UA + app token, shared by API calls and TradeVerifyActivity so a Cloudflare cookie stays valid. */
    private static volatile String userAgent=APP_AGENT;

    static String currentUserAgent() {return userAgent;}

    static String userAgent(Context context) {
        if (userAgent.equals(APP_AGENT)) {
            try {userAgent=android.webkit.WebSettings.getDefaultUserAgent(context)+" "+APP_AGENT;}
            catch (RuntimeException ignored) {}
        }
        return userAgent;
    }
    private static final String HOST="appraiser.poelocal.invalid";
    private static final String PAGE="https://"+HOST+"/index.html";
    private static final String[] TRADE_HOSTS={"www.pathofexile.com","pathofexile.tw","poe.ninja"};

    interface Done {void done(JSONObject result,String error);}

    private final ViewGroup host;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService network=Executors.newFixedThreadPool(3);
    private final Map<Integer,Done> calls=new HashMap<>();
    private final ArrayDeque<String> queued=new ArrayDeque<>();
    private WebView web;
    private boolean ready, closed;
    private int serial;
    private long createdAt;
    long readyMillis=-1;

    AppraiserEngine(ViewGroup host) {this.host=host;userAgent(host.getContext());}

    /**
     * 核心語言：看標題列（英文 Ctrl+C 有「Rarity:」、繁中有「稀有度:」），沒有標題列才看有沒有中文字。
     * 英文畫面轉成英文格式後，稀有裝備的隨機名稱可能還是中文（不影響查價），不能因此整段當繁中解析。
     */
    static String clientLanguage(String text) {
        java.util.regex.Matcher heading=java.util.regex.Pattern.compile("(?m)^\\s*(Rarity|稀有度)\\s*[:：]").matcher(text);
        if (heading.find()) return heading.group(1).equals("Rarity")?"en":"cmn-Hant";
        return text.matches("(?s).*[\\u3400-\\u9fff].*")?"cmn-Hant":"en";
    }

    /** Start loading early (first parse of the 2×~5 MB data set happens on the first call). */
    void warmUp() {if (web==null && !closed) create();}

    /** The last trade search body really sent (after the core dropped ids its realm does not know, and our rewrite). */
    private volatile String lastSearchBody;
    String lastSearchBody() {return lastSearchBody;}

    /** 這次查價的物品是穢生（Foulborn）傳奇（核心解析結果）：之後的交易搜尋補上穢生篩選，見 {@link TradeStatus#foulborn}. */
    private volatile boolean sessionFoulborn;

    void appraise(String text,String realm,String league,Done done) {
        sessionFoulborn=false;
        Done track=(result,error)->{
            JSONObject item=result==null?null:result.optJSONObject("item");
            sessionFoulborn=item!=null && result.optBoolean("ok") && item.optBoolean("foulborn")
                && "Unique".equals(item.optString("rarity"));
            done.done(result,error);
        };
        JSONArray args=new JSONArray();
        args.put(text);
        try {
            args.put(new JSONObject().put("realm",realm).put("league",league)
                .put("clientLanguage",clientLanguage(text))
                .put("searchStatRange",10));
        } catch (org.json.JSONException impossible) {throw new IllegalStateException(impossible);}
        call("appraise",args,track);
    }

    void search(String preset,JSONArray stats,JSONObject filters,boolean send,Done done) {
        if (send) lastSearchBody=null;   // a cached answer sends nothing: then what was dropped stays unknown, never a stale guess
        JSONArray args=new JSONArray();
        args.put(preset);args.put(stats);args.put(filters);args.put(send);
        call("search",args,done);
    }

    /** Load the price-check data now (no item session is created). */
    void warmData(Done done) {
        JSONArray args=new JSONArray();
        args.put("cmn-Hant");
        call("warm",args,done);
    }

    /** poe.ninja reference price for the item from the last appraise (uniques, gems, cards, currency, maps). */
    void ninja(Done done) {call("ninja",new JSONArray(),done);}

    /** 幫我找: send a prepared trade search body; result {ok, id, total}. */
    void tradeSearch(String realm,String league,JSONObject body,Done done) {
        lastSearchBody=null;
        JSONArray args=new JSONArray();
        args.put(realm);args.put(league);args.put(body);
        call("tradeSearch",args,done);
    }

    /** 截圖查價：送出查詢並抓最便宜的前 max 筆掛單；result {ok, id, total, inexact, results:[{amount,currency,relative,status,ign,itemLevel,quality,level,corrupted,keys}]}. */
    void tradeListings(String realm,String league,JSONObject body,int max,Done done) {
        JSONArray args=new JSONArray();
        args.put(realm);args.put(league);args.put(body);args.put(max);
        call("tradeListings",args,done);
    }

    /** 倉庫估價: poe.ninja unit prices for [{ns, name}] → {ok, league, divineRate, prices:[{chaos}]}. */
    void ninjaMany(String realm,String league,JSONArray list,Done done) {
        JSONArray args=new JSONArray();
        args.put(realm);args.put(league);args.put(list);
        call("ninjaMany",args,done);
    }

    void leagues(String realm,Done done) {
        JSONArray args=new JSONArray();
        args.put(realm);
        call("leagues",args,done);
    }

    private void call(String function,JSONArray args,Done done) {
        if (closed) {done.done(null,"查價核心已關閉");return;}
        int id=++serial;
        calls.put(id,done);
        String script="window.__call("+id+","+JSONObject.quote(function)+","+JSONObject.quote(args.toString())+")";
        if (web==null) create();
        if (ready) web.evaluateJavascript(script,null); else queued.add(script);
        ui.postDelayed(()->{
            Done pending=calls.remove(id);
            if (pending!=null) pending.done(null,"查價核心逾時（60 秒）。請稍後再試。");
        },60000);
    }

    private void create() {
        Context context=host.getContext();
        createdAt=android.os.SystemClock.elapsedRealtime();
        WebView view=new WebView(context);
        web=view;
        view.setAlpha(0f);
        view.setFocusable(false);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView client,WebResourceRequest request) {return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView client,WebResourceRequest request) {
                Uri url=request.getUrl();
                String path=url.getPath();
                if (!"https".equals(url.getScheme())||!HOST.equals(url.getHost())||url.getPort()!=-1
                    ||path==null||!path.matches("(/[a-zA-Z0-9_-][a-zA-Z0-9_.-]*)+")||path.contains("..")) return blocked();
                String type=path.endsWith(".html")?"text/html":path.endsWith(".js")?"text/javascript":
                    path.endsWith(".json")||path.endsWith(".ndjson")?"application/json":"application/octet-stream";
                try {
                    return new WebResourceResponse(type,type.startsWith("application/octet")?null:"UTF-8",
                        context.getAssets().open("appraiser"+path));
                } catch (IOException ignored) {return blocked();}
            }
            @Override public boolean onRenderProcessGone(WebView client,RenderProcessGoneDetail detail) {
                if (web==client) reset("WebView 查價程序已中止，請再試一次。");
                return true;
            }
        });
        view.addJavascriptInterface(new Bridge(),"AndroidAppraiser");
        host.addView(view,new ViewGroup.LayoutParams(1,1));
        view.loadUrl(PAGE);
    }

    private void reset(String error) {
        if (web!=null) {
            host.removeView(web);
            web.destroy();
        }
        web=null;ready=false;queued.clear();
        for (Done done:calls.values()) done.done(null,error);
        calls.clear();
    }

    void close() {
        closed=true;
        reset("查價核心已關閉");
        network.shutdownNow();
    }

    private static WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",
            java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
    }

    static boolean allowedTradeUrl(String address) {
        try {
            URL url=new URL(address);
            if (!"https".equals(url.getProtocol()) || url.getPort()!=-1) return false;
            for (String allowed:TRADE_HOSTS) if (allowed.equals(url.getHost())) return true;
        } catch (IOException ignored) {}
        return false;
    }

    public final class Bridge {
        @JavascriptInterface public void ready() {
            ui.post(()->{
                if (web==null) return;
                ready=true;
                readyMillis=android.os.SystemClock.elapsedRealtime()-createdAt;
                while (!queued.isEmpty()) web.evaluateJavascript(queued.poll(),null);
            });
        }

        @JavascriptInterface public void deliver(int id,String json,String error) {
            ui.post(()->{
                Done done=calls.remove(id);
                if (done==null) return;
                if (error!=null && !error.isEmpty()) {done.done(null,error);return;}
                try {done.done(json==null||json.equals("null")?new JSONObject():new JSONObject(json),null);}
                catch (org.json.JSONException bad) {done.done(null,"查價核心回傳格式錯誤");}
            });
        }

        @JavascriptInterface public void request(int id,String address,String method,String headers,String body,int timeout) {
            if (!allowedTradeUrl(address)) {
                reply(id,"window.__httpFail("+id+","+JSONObject.quote("只允許官方交易站與 poe.ninja")+")");
                return;
            }
            final String sent=address.contains("/api/trade/search/") && "POST".equalsIgnoreCase(method)?TradeStatus.rewrite(body,sessionFoulborn):body;
            if (address.contains("/api/trade/search/") && "POST".equalsIgnoreCase(method)) lastSearchBody=sent;
            network.execute(()->{
                String script;
                try {script=fetch(id,address,method,headers,sent,timeout);}
                catch (Exception error) {
                    String message=error instanceof java.net.SocketTimeoutException?"交易站連線逾時":
                        error instanceof java.net.UnknownHostException?"無法連線交易站（請確認網路）":
                        "交易站連線失敗："+error.getClass().getSimpleName();
                    script="window.__httpFail("+id+","+JSONObject.quote(message)+")";
                }
                reply(id,script);
            });
        }

        private void reply(int id,String script) {
            ui.post(()->{if (web!=null && ready) web.evaluateJavascript(script,null);});
        }
    }

    static String fetch(int id,String address,String method,String headersJson,String body,int timeout) throws Exception {
        HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
        int limit=Math.max(1000,Math.min(timeout<=0?30000:timeout,120000));
        connection.setConnectTimeout(Math.min(limit,15000));
        connection.setReadTimeout(limit);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod("POST".equals(method)?"POST":"GET");
        connection.setRequestProperty("User-Agent",userAgent);
        connection.setRequestProperty("Accept","application/json");
        JSONObject headers=new JSONObject(headersJson==null||headersJson.isEmpty()?"{}":headersJson);
        for (java.util.Iterator<String> keys=headers.keys();keys.hasNext();) {
            String key=keys.next();
            if (!key.equalsIgnoreCase("cookie") && !key.equalsIgnoreCase("user-agent")) connection.setRequestProperty(key,headers.getString(key));
        }
        CookieManager cookies=CookieManager.getInstance();
        String cookie=cookies.getCookie(address);
        if (cookie!=null && !cookie.isEmpty()) connection.setRequestProperty("Cookie",cookie);
        if ("POST".equals(method) && body!=null) {
            byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out=connection.getOutputStream()) {out.write(bytes);}
        }
        int status=connection.getResponseCode();
        JSONObject responseHeaders=new JSONObject();
        for (Map.Entry<String,List<String>> header:connection.getHeaderFields().entrySet()) {
            if (header.getKey()==null) continue;
            String name=header.getKey().toLowerCase(java.util.Locale.ROOT);
            if (name.equals("set-cookie")) {
                for (String value:header.getValue()) cookies.setCookie(address,value);
                continue;
            }
            responseHeaders.put(name,String.join(", ",header.getValue()));
        }
        cookies.flush();
        String text;
        try (InputStream in=status>=400?connection.getErrorStream():connection.getInputStream()) {
            text=in==null?"":read(in);
        } finally {connection.disconnect();}
        return "window.__httpDone("+id+","+status+","+JSONObject.quote(responseHeaders.toString())+","+JSONObject.quote(text)+")";
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[16384];
        for (int n;(n=in.read(buffer))!=-1;) {
            out.write(buffer,0,n);
            if (out.size()>8_000_000) throw new IOException("回應過大");
        }
        return out.toString("UTF-8");
    }
}
