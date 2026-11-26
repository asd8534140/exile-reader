package tw.poepocket.reader;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** Dedicated offline WebView for the port. The caller supplies a real crop and OCR button boxes. */
final class StashLocalScanner implements AutoCloseable {
    interface Done {void finish(JSONObject result,String status);}
    private static final String PAGE="file:///android_asset/stash/scan.html";
    private static final int CHUNK=24_000;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService encode=Executors.newSingleThreadExecutor();
    private final ViewGroup host;
    private final WebView view;
    private boolean ready,closed;
    private int serial;
    private Runnable onReady;
    private Done completion;

    StashLocalScanner(ViewGroup host) {
        this.host=host;
        view=new WebView(host.getContext());
        view.setAlpha(0);
        view.setFocusable(false);
        view.setClickable(false);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        view.getSettings().setBlockNetworkLoads(true);
        view.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView web,String url) {
                if (!PAGE.equals(url) || closed) return;
                ready=true;
                Runnable pending=onReady;
                onReady=null;
                if (pending!=null) pending.run();
            }
        });
        host.addView(view,new ViewGroup.LayoutParams(1,1));
        view.loadUrl(PAGE);
    }

    /** The bitmap remains caller-owned and must be valid until the callback. */
    void scan(Bitmap crop,JSONObject options,Done done) {
        if (closed || completion!=null) {done.finish(null,"busy");return;}
        String request=options.toString();
        if (crop.isRecycled() || (long)crop.getWidth()*crop.getHeight()>8_500_000L || request.length()>2_000_000) {
            done.finish(null,"invalid-capture");
            return;
        }
        int token=++serial;
        completion=done;
        main.postDelayed(()->complete(token,null,"timeout"),12_000);
        encode.execute(()->{
            final String image;
            try (ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
                if (!crop.compress(Bitmap.CompressFormat.PNG,100,bytes) || bytes.size()>16*1024*1024) {
                    main.post(()->complete(token,null,"invalid-capture"));
                    return;
                }
                image=android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP);
            } catch (Exception failure) {
                main.post(()->complete(token,null,"invalid-capture"));
                return;
            }
            main.post(()->{
                if (!active(token)) return;
                Runnable start=()->{
                    if (active(token)) view.evaluateJavascript("ExileCapture.begin()",ignored->append(token,image,0,request));
                };
                if (ready) start.run(); else onReady=start;
            });
        });
    }

    private void append(int token,String image,int offset,String options) {
        if (!active(token)) return;
        if (offset==image.length()) {
            view.evaluateJavascript("ExileCapture.options="+JSONObject.quote(options),ignored->{
                if (active(token)) view.evaluateJavascript("ExileCapture.run(ExileCapture.options)",unused->poll(token));
            });
            return;
        }
        int end=Math.min(offset+CHUNK,image.length());
        view.evaluateJavascript("ExileCapture.add("+JSONObject.quote(image.substring(offset,end))+")",
            ignored->append(token,image,end,options));
    }

    private void poll(int token) {
        if (!active(token)) return;
        view.evaluateJavascript("ExileCapture.get()",value->{
            if (!active(token)) return;
            if (value==null || "null".equals(value)) {main.postDelayed(()->poll(token),75);return;}
            try {
                JSONObject result=new JSONObject(value);
                complete(token,result,result.optString("status","invalid-response"));
            } catch (org.json.JSONException invalid) {complete(token,null,"invalid-response");}
        });
    }

    private boolean active(int token) {return !closed && token==serial && completion!=null;}

    private void complete(int token,JSONObject result,String status) {
        if (!active(token)) return;
        Done callback=completion;
        completion=null;
        onReady=null;
        callback.finish(result,status);
    }

    @Override public void close() {
        if (closed) return;
        closed=true;
        Done callback=completion;
        completion=null;
        onReady=null;
        main.removeCallbacksAndMessages(null);
        encode.shutdownNow();
        host.removeView(view);
        view.destroy();
        if (callback!=null) callback.finish(null,"cancelled");
    }
}
