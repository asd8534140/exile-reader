package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

final class FrameOcr implements AutoCloseable {
    interface Result {void done(ItemEvidence.Result item,String failure);}

    private static final String HOST="ocr.poelocal.invalid";
    private static final String PAGE="https://"+HOST+"/index.html";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final LinearLayout host;
    private WebView web;
    private PaddleOcr paddle;
    private boolean rareModelLoaded,rareModelUnavailable;
    private boolean paddleUnavailable;
    private volatile ItemEvidence catalog;
    private boolean closed,ready;
    private int serial;
    private String script;
    private volatile String dimensions;
    private volatile long started, encodedAt;
    private Result pending;

    FrameOcr(LinearLayout host) {this.host=host;}

    /** The shared PP-OCR session (loaded on first use) for callers that need line boxes, e.g. the stash grid. Background thread only. */
    synchronized PaddleOcr paddleSession() throws Exception {
        if (paddle==null) {
            android.content.res.AssetManager assets=host.getContext().getAssets();
            paddle=new PaddleOcr(asset(assets,"ppocr/ch_PP-OCRv4_det_infer.onnx"),
                asset(assets,"ppocr/ch_PP-OCRv4_rec_infer.onnx"),alphabet(assets,"ppocr/characters.txt"));
        }
        return paddle;
    }

    void read(Bitmap crop,Result result) {
        if (closed || pending!=null) {
            crop.recycle();
            result.done(null,"文字辨識器目前無法使用。");
            return;
        }
        int id=++serial;
        pending=result;
        dimensions=crop.getWidth()+" × "+crop.getHeight();
        started=android.os.SystemClock.elapsedRealtime();
        String language=CaptureOptions.language(host.getContext());
        boolean preferPaddle=CaptureOptions.paddle(host.getContext());
        worker.execute(()->{
            try {
                if (catalog==null) {
                    android.content.res.AssetManager assets=host.getContext().getAssets();
                    EquipmentHints hints=new EquipmentHints(assets.open("itemdb/base-categories.tsv"),
                        assets.open("itemdb/unique-fingerprints.tsv")).loadRare(assets.open("itemdb/rare-roll-bands.tsv")).loadGems(assets.open("itemdb/gem-catalog.tsv"));
                    catalog=new ItemEvidence(AssetStreams.open(assets,"itemdb/poe1-330.tsv.gz"),hints,ReaderTerms::foldHan);
                }
                if (preferPaddle && !paddleUnavailable) {
                    try {
                        if (paddle==null) {
                            android.content.res.AssetManager assets=host.getContext().getAssets();
                            paddle=new PaddleOcr(asset(assets,"ppocr/ch_PP-OCRv4_det_infer.onnx"),
                                asset(assets,"ppocr/ch_PP-OCRv4_rec_infer.onnx"),alphabet(assets,"ppocr/characters.txt"));
                        }
                        int width=crop.getWidth(),height=crop.getHeight();
                        if ((long)width*height<=4_000_000) {
                            int[] pixels=new int[width*height];
                            crop.getPixels(pixels,0,width,0,0,width,height);
                            String color=headingColor(pixels,width,height);
                            boolean useV6=(color.equals("rare") || color.equals("gem")) && !rareModelUnavailable;
                            if (useV6 && !rareModelLoaded) {
                                try {
                                    android.content.res.AssetManager assets=host.getContext().getAssets();
                                    paddle.loadAlternate(asset(assets,"ppocr/PP-OCRv6_rec_small.onnx"),alphabet(assets,"ppocr/v6-characters.txt"));
                                    rareModelLoaded=true;
                                } catch (Exception | LinkageError ignored) {rareModelUnavailable=true;}
                            }
                            useV6=useV6 && rareModelLoaded;
                            long begin=android.os.SystemClock.elapsedRealtime();
                            List<PaddleOcr.Line> rows=paddle.read(pixels,width,height,useV6);
                            long matched=android.os.SystemClock.elapsedRealtime();
                            ItemEvidence.Result candidate=PaddleEvidence.inspect(catalog,rows,color);
                            if (PaddleEvidence.usable(candidate)) {
                                long end=android.os.SystemClock.elapsedRealtime();
                                int[] size=PaddleOcr.detectorSize(width,height);
                                candidate.diagnostics=(useV6?"PP-OCRv6":"PP-OCRv4")+" 本機 · 裁圖 "+dimensions+
                                    " px · 偵測 "+size[0]+" × "+size[1]+" px · 準備 "+(begin-started)
                                    +" ms · OCR "+(matched-begin)+" ms · 資料比對 "+(end-matched)+" ms";
                                ui.post(()->finish(id,candidate,null));
                                return;
                            }
                        }
                    } catch (Exception | LinkageError error) {
                        paddleUnavailable=true;
                        android.util.Log.w("ReaderOCR","PP-OCRv4 unavailable; trying Tesseract",error);
                    }
                }
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                if (!crop.compress(Bitmap.CompressFormat.PNG,100,bytes)) throw new IOException("Image encoding failed");
                String png="data:image/png;base64,"+Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP);
                encodedAt=android.os.SystemClock.elapsedRealtime();
                String call="window.readPoeScreenshot("+id+","+JSONObject.quote(png)+","+JSONObject.quote(language)+")";
                ui.post(()->{
                    if (closed||serial!=id||pending==null) return;
                    try {
                        if (web==null) createBrowser();
                        script=call;
                        sendIfReady();
                    } catch (RuntimeException error) {
                        finish(id,null,"無法啟動 Tesseract 備援。");
                    }
                });
            } catch (Exception error) {
                ui.post(()->finish(id,null,"無法處理截圖或載入本機校正資料。"));
            } finally {crop.recycle();}
        });
        ui.postDelayed(()->{
            if (closed||serial!=id||pending==null) return;
            removeBrowser();
            finish(id,null,"本機辨識逾時。請縮小框選範圍再試。");
        },55000);
    }

    private static List<String> alphabet(android.content.res.AssetManager assets,String path) throws IOException {
        List<String> keys=new ArrayList<>();
        try (java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(
            assets.open(path),java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line;(line=reader.readLine())!=null;) keys.add(line);
        }
        return keys;
    }

    private static byte[] asset(android.content.res.AssetManager assets,String path) throws IOException {
        try (java.io.InputStream in=assets.open(path); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[65536];
            for (int n;(n=in.read(buffer))!=-1;) out.write(buffer,0,n);
            return out.toByteArray();
        }
    }

    static String headingColor(int[] pixels,int width,int height) {
        int orange=0,yellow=0,cyan=0,count=0;
        for (int y=0;y<Math.min(height,Math.round(width*0.24f));y++) {
            for (int x=width/5;x<width*4/5;x++) {
                int pixel=pixels[y*width+x], r=(pixel>>>16)&255,g=(pixel>>>8)&255,b=pixel&255;
                count++;
                if (g>=65 && g>r+20 && b>r+14) cyan++;
                if (r<115||r-b<42||g-b<20) continue;
                if (g>r*0.81f) yellow++;
                else if (g>r*0.43f) orange++;
            }
        }
        int min=Math.max(12,Math.round(count*0.008f));
        if (orange>=min && orange>yellow*2.4f) return "unique";
        if (yellow>=min && yellow>orange*2.4f) return "rare";
        if (cyan>=min && cyan>(orange+yellow)*3) return "gem";
        return "";
    }

    private void createBrowser() {
        Context context=host.getContext();
        WebView view=new WebView(context);
        web=view;
        view.setAlpha(0f);
        view.setFocusable(false);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView client,WebResourceRequest request) {
                return !PAGE.equals(request.getUrl().toString());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView client,WebResourceRequest request) {
                Uri url=request.getUrl();
                String path=url.getPath();
                if (!"https".equals(url.getScheme())||!HOST.equals(url.getHost())||url.getPort()!=-1
                    ||path==null||!path.matches("/[a-zA-Z0-9_.-]+")||path.contains("..")) return blocked();
                String type=path.endsWith(".html")?"text/html":path.endsWith(".js")?"text/javascript":"application/octet-stream";
                try {
                    return new WebResourceResponse(type,path.endsWith(".gz")?null:"UTF-8",AssetStreams.open(context.getAssets(),"ocr"+path));
                } catch (IOException ignored) {return blocked();}
            }
            @Override public void onPageFinished(WebView client,String address) {
                if (closed||web!=client||!PAGE.equals(address)) return;
                ready=true;
                sendIfReady();
            }
            @Override public boolean onRenderProcessGone(WebView client,RenderProcessGoneDetail detail) {
                if (web==client) {
                    removeBrowser();
                    finish(serial,null,"Android WebView 的辨識程序已中止。請重新辨識。");
                }
                return true;
            }
        });
        view.addJavascriptInterface(new EngineReply(),"AndroidOCR");
        host.addView(view,new LinearLayout.LayoutParams(1,1));
        view.loadUrl(PAGE);
    }

    private static WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",
            java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
    }

    private void sendIfReady() {
        if (!ready || web==null || script==null) return;
        String call=script;
        script=null;
        web.evaluateJavascript(call,null);
    }

    public final class EngineReply {
        @JavascriptInterface public boolean fast(int id,String data,String rarityColor,long ocrMs) {
            return evaluate(id,data,rarityColor,ocrMs,true);
        }

        @JavascriptInterface public void complete(int id,String data,String rarityColor,long ocrMs) {
            evaluate(id,data,rarityColor,ocrMs,false);
        }

        private boolean evaluate(int id,String data,String rarityColor,long ocrMs,boolean fast) {
            if (data==null||data.length()>120000) {if (!fast) failed(id);return false;}
            long matchStart=android.os.SystemClock.elapsedRealtime();
            try {
                JSONArray variants=new JSONArray(data);
                ItemEvidence.Result best=null;
                double bestScore=-1;
                for (int v=0;v<variants.length();v++) {
                    JSONArray variant=variants.getJSONArray(v);
                    double confidence=variant.optDouble(0,0);
                    List<String> lines=new ArrayList<>();
                    for (int i=1;i<Math.min(121,variant.length());i++) {
                        String line=variant.optString(i).trim();
                        if (!line.isEmpty()) lines.add(line);
                    }
                    if (lines.isEmpty()) continue;
                    ItemEvidence.Result candidate=catalog.inspect(lines,rarityColor);
                    double score=candidate.score+confidence/100;
                    if (score>bestScore) {best=candidate;bestScore=score;}
                }
                if (fast && !ItemEvidence.sufficientForFirstPass(best)) return false;
                ItemEvidence.Result item=best;
                long matched=android.os.SystemClock.elapsedRealtime()-matchStart;
                if (item==null) {unclear(id);return false;}
                item.diagnostics="Tesseract 本機 · 裁圖 "+dimensions+" px · 準備 "+(encodedAt-started)+" ms · OCR "
                    +ocrMs+" ms · 本輪資料比對 "+matched+" ms"+(fast?" · 快速結果":"");
                ui.post(()->finish(id,item,null));
                return true;
            } catch (Exception ignored) {if (!fast) failed(id);return false;}
        }
        @JavascriptInterface public void failed(int id) {
            ui.post(()->finish(id,null,"本機辨識器處理失敗。請重新辨識或縮小框選範圍。"));
        }
        @JavascriptInterface public void unclear(int id) {
            ui.post(()->finish(id,null,"畫面已擷取，但文字太小、模糊或範圍內只有圖示。請框住清楚的裝備提示。"));
        }
    }

    private void finish(int id,ItemEvidence.Result item,String error) {
        if (closed||serial!=id||pending==null) return;
        Result result=pending;
        pending=null;
        script=null;
        result.done(item,error);
    }

    private void removeBrowser() {
        ready=false;
        if (web!=null) {
            ViewGroup parent=(ViewGroup)web.getParent();
            if (parent!=null) parent.removeView(web);
            web.removeJavascriptInterface("AndroidOCR");
            web.destroy();
            web=null;
        }
    }

    @Override public void close() {
        if (closed) return;
        closed=true;
        pending=null;
        script=null;
        ui.removeCallbacksAndMessages(null);
        worker.execute(()->{
            if (paddle!=null) try {paddle.close();} catch (Exception ignored) {}
        });
        worker.shutdown();
        removeBrowser();
    }
}
