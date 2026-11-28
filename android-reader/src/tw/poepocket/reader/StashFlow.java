package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Handler;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 倉庫逐格價格: one user-requested screenshot → local OCR line boxes → StashLocalScanner
 * → market quotes → a click-through label window plus a correction page. Everything runs on this device; the
 * only network use is the price core's own trade/poe.ninja requests. Main thread unless stated.
 * A screenshot without fragment tabs can be used for explicitly confirmed currency calibration.
 */
final class StashFlow implements StashGridPanel.Actions {
    interface Host {
        /** Show the correction page (expands the reader window). */
        void show(View panel);
        /** Nothing to show: say why. */
        void failed(String message);
        /** Take a fresh screenshot (collapses the reader window first). */
        void rescan();
    }

    private final Context context;
    private final LinearLayout root;
    private final WindowManager manager;
    private final WindowManager.LayoutParams overlayWindow;
    private final Handler ui;
    private final FrameOcr ocr;
    private final Host host;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private StashLocalScanner scanner;
    private AppraiserEngine engine;
    private StashMarketAdapter adapter;
    private StashGridOverlay overlay;
    private StashGridPanel panel;
    private boolean overlayAttached,disposed;
    private int generation;
    private int width,height;
    private List<StashGridPrices.Cell> cells=new ArrayList<>();
    private final Map<String,StashGridPrices.Quote> quotes=new HashMap<>();
    private Map<String,String> zh=new HashMap<>();
    private StashGridPrices.Market market;
    private String marketNote="";
    private boolean currencyMode;
    private Map<String,String> currencyNames=new HashMap<>();
    private static final String ITEMS="appraiser/data/poe1/cmn-Hant/items.ndjson";

    private static volatile Map<String,String> zhNames;

    StashFlow(Context context,LinearLayout root,WindowManager manager,WindowManager.LayoutParams fullscreen,Handler ui,FrameOcr ocr,Host host) {
        this.context=context;
        this.root=root;
        this.manager=manager;
        this.overlayWindow=fullscreen;
        this.ui=ui;
        this.ocr=ocr;
        this.host=host;
        overlayWindow.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
    }

    /** Called before the screenshot so our own labels are not in the picture. */
    void hideForCapture() {
        if (overlay!=null) overlay.setVisibility(View.INVISIBLE);
    }

    /** Takes ownership of frame (recycled before done runs). done runs on the main thread when the scan is over. */
    void run(Bitmap frame,Runnable done) {
        if (disposed) {frame.recycle();done.run();return;}
        int token=++generation;
        if (adapter!=null) adapter.cancel();
        width=frame.getWidth();
        height=frame.getHeight();
        final int frameWidth=width,frameHeight=height;
        worker.execute(()->{
            JSONObject options=null;
            String failure=null;
            Map<String,String> foundCurrency=currencyNames;
            try {
                double scale=StashFlowRules.ocrScale(frameWidth,frameHeight);
                Bitmap small=scale<1?Bitmap.createScaledBitmap(frame,Math.max(16,(int)Math.round(frameWidth*scale)),
                    Math.max(16,(int)Math.round(frameHeight*scale)),true):frame;
                int w=small.getWidth(),h=small.getHeight();
                int[] pixels=new int[w*h];
                small.getPixels(pixels,0,w,0,0,w,h);
                if (small!=frame) small.recycle();
                List<PaddleOcr.Line> rows=ocr.paddleSession().read(pixels,w,h);
                List<String> texts=new ArrayList<>();
                List<int[]> boxes=new ArrayList<>();
                for (PaddleOcr.Line row:rows) {texts.add(row.text);boxes.add(new int[]{row.x,row.y,row.w,row.h});}
                options=StashFlowRules.fragmentOptions(frameWidth,frameHeight,StashFlowRules.lines(texts,boxes,scale));
                zh=names();
                if (foundCurrency.isEmpty()) try {
                    foundCurrency=StashFlowRules.currencyNames(context.getAssets().open(ITEMS));
                } catch (java.io.IOException ignored) {}
            } catch (Throwable error) {
                failure="本機文字辨識無法使用（"+error.getClass().getSimpleName()+"）。";
            }
            JSONObject request=options;
            Map<String,String> catalog=foundCurrency;
            String message=failure;
            ui.post(()->{
                if (disposed || token!=generation) {frame.recycle();done.run();return;}
                if (message!=null) {frame.recycle();host.failed(message);done.run();return;}
                currencyNames=catalog;
                scanner().scan(frame,request,(result,status)->{
                    try {
                        if (disposed || token!=generation) {frame.recycle();return;}
                        if ("not-fragments".equals(status) && !currencyNames.isEmpty()) {
                            calibrate(frame,token);
                        } else {
                            frame.recycle();
                            scanned(result,status,token,false);
                        }
                    } finally {done.run();}
                });
            });
        });
    }

    private void calibrate(Bitmap frame,int token) {
        removeOverlay();
        panel=null;
        String realm=CaptureOptions.prefs(context).getString("realm","tw");
        StashCurrencyLayout layout=new StashCurrencyLayout(frame.getWidth(),frame.getHeight(),realm);
        android.content.SharedPreferences saved=context.getSharedPreferences("stash_grid",Context.MODE_PRIVATE);
        layout.restore(saved.getString(layout.key(),null));
        host.show(new StashCalibrationPanel(root.getContext(),frame,layout,currencyNames,
            edited->saved.edit().putString(edited.key(),edited.stored()).apply(),
            bitmap->scanCurrency(bitmap,layout,token)));
    }

    private void scanCurrency(Bitmap frame,StashCurrencyLayout layout,int token) {
        if (disposed || token!=generation) {frame.recycle();return;}
        if (!layout.realm.equals(CaptureOptions.prefs(context).getString("realm","tw"))) {
            frame.recycle();host.failed("伺服器已切換，請重新截圖。");return;
        }
        try {
            scanner().scan(frame,layout.options(),(result,status)->{
                frame.recycle();
                if (!disposed && token==generation) scanned(result,status,token,true);
            });
        } catch (org.json.JSONException invalid) {frame.recycle();host.failed("通貨校正資料無法讀取。");}
    }

    private void scanned(JSONObject result,String status,int token,boolean currency) {
        if (!"ok".equals(status)) {host.failed(StashFlowRules.statusText(status));return;}
        try {
            cells=StashGridPrices.cells(result);
        } catch (Exception invalid) {
            host.failed("掃描結果格式不對。");
            return;
        }
        currencyMode=currency;
        quotes.clear();
        market=null;
        marketNote="還沒有價格。";
        panel=new StashGridPanel(root.getContext(),this,currencyMode);
        showOverlay();
        refresh();
        host.show(panel);
        resolveMarket(token,this::requote);
    }

    private void resolveMarket(int token,Runnable then) {
        String realm=CaptureOptions.prefs(context).getString("realm","tw");
        StashGridPrices.Realm kind="tw".equals(realm)?StashGridPrices.Realm.TAIWAN:StashGridPrices.Realm.INTERNATIONAL;
        android.content.SharedPreferences saved=context.getSharedPreferences("reader",Context.MODE_PRIVATE);
        String league=StashFlowRules.league(saved.getString("trade_league_"+realm,""),null);
        if (league!=null) {market=new StashGridPrices.Market(kind,league);then.run();return;}
        marketNote="取得聯盟清單中…";
        refresh();
        engine().leagues(realm,(response,error)->{
            if (disposed || token!=generation) return;
            String picked=error==null && response!=null && response.optBoolean("ok")?StashFlowRules.league(null,response.optString("picked")):null;
            if (picked==null) {marketNote="無法取得聯盟清單，所以沒有估價。請到「交易網站」選好聯盟後再掃一次。";refresh();return;}
            saved.edit().putString("trade_league_"+realm,picked).apply();
            market=new StashGridPrices.Market(kind,picked);
            then.run();
        });
    }

    @Override public void requote() {
        if (disposed || market==null || cells.isEmpty()) return;
        int token=generation;
        List<StashMarketAdapter.Item> items=new ArrayList<>();
        for (String name:StashFlowRules.namesToPrice(cells)) {
            if ("Chaos Orb".equals(name)) continue;
            String zhName=(currencyMode?currencyNames:zh).get(name);
            String clipboard=currencyMode?StashFlowRules.currencyClipboard(zhName):StashFlowRules.clipboard(zhName);
            items.add(new StashMarketAdapter.Item(name,clipboard));
        }
        boolean taiwan=market.realm==StashGridPrices.Realm.TAIWAN;
        marketNote=(taiwan?"台服 · ":"國際服 · ")+market.league+" · 查價中…";
        refresh();
        adapter().quote(market,items,found->{
            if (disposed || token!=generation) return;
            quotes.putAll(found);
            int missing=0;
            for (String name:StashFlowRules.namesToPrice(cells)) if (!"Chaos Orb".equals(name) && !quotes.containsKey(name)) missing++;
            marketNote=(taiwan?"台服 · "+market.league+" · 官方交易站線上掛單（取最便宜幾筆的中位數）"
                :"國際服 · "+market.league+" · poe.ninja 參考價（不是台服行情）")
                +"。報價 15 分鐘內有效。"+(missing>0?"還有 "+missing+" 種沒查到價（一次最多查 8 種，或查不到掛單）；可按「再量一批價格」。":"");
            refresh();
        });
    }

    @Override public void adjust(String cellId,int delta) {
        for (int i=0;i<cells.size();i++) {
            StashGridPrices.Cell c=cells.get(i);
            if (c.id.equals(cellId) && c.refName!=null) {
                cells.set(i,c.corrected(c.refName,StashFlowRules.step(c.quantity,delta)));
                break;
            }
        }
        refresh();
    }

    @Override public void ignore(String cellId) {
        for (int i=0;i<cells.size();i++) {
            StashGridPrices.Cell c=cells.get(i);
            if (c.id.equals(cellId)) {cells.set(i,new StashGridPrices.Cell(c.id,c.refName,"empty",c.x,c.y,c.w,c.h,null));break;}
        }
        refresh();
    }

    @Override public void rescan() {host.rescan();}

    @Override public void toggleOverlay() {
        if (overlay!=null) overlay.setVisibility(overlay.getVisibility()==View.VISIBLE?View.INVISIBLE:View.VISIBLE);
    }

    @Override public void close() {
        generation++;
        if (adapter!=null) adapter.cancel();
        removeOverlay();
        cells=new ArrayList<>();
        quotes.clear();
        panel=null;
        if (scanner!=null) {scanner.close();scanner=null;}
        if (engine!=null) {engine.close();engine=null;adapter=null;}
    }

    void dispose() {
        close();
        disposed=true;
        worker.shutdownNow();
    }

    private void refresh() {
        List<StashGridPrices.Valuation> entries;
        long now=System.currentTimeMillis();
        if (market!=null) entries=StashGridPrices.value(cells,quotes,market,now);
        else {
            entries=new ArrayList<>();
            for (StashGridPrices.Cell c:cells) if (!c.hidden()) entries.add(new StashGridPrices.Valuation(c,null));
        }
        if (overlay!=null) overlay.present(entries,width,height,new RectF(0,0,width,height),false,0);
        if (panel!=null) panel.update(entries,marketNote,currencyMode?currencyNames:zh);
    }

    private void showOverlay() {
        if (overlay==null) overlay=new StashGridOverlay(root.getContext());
        overlay.setVisibility(View.VISIBLE);
        if (!overlayAttached) {
            try {
                manager.addView(overlay,overlayWindow);
                OverlayCurtain.added(overlay);
                overlayAttached=true;
            } catch (RuntimeException refused) {
                host.failed("Android 未能顯示價格疊層（"+refused.getClass().getSimpleName()+"）。仍可在列表看價格。");
            }
        }
    }

    private void removeOverlay() {
        if (overlay!=null && overlayAttached) {
            try {manager.removeViewImmediate(overlay);} catch (RuntimeException ignored) {}
            OverlayCurtain.removed(overlay);
        }
        overlayAttached=false;
        overlay=null;
    }

    private StashLocalScanner scanner() {
        if (scanner==null) scanner=new StashLocalScanner(root);
        return scanner;
    }

    private AppraiserEngine engine() {
        if (engine==null) engine=new AppraiserEngine(root);
        return engine;
    }

    private StashMarketAdapter adapter() {
        if (adapter==null) adapter=new StashMarketAdapter(engine());
        return adapter;
    }

    /** English refName → 台服 name for ITEM entries (background thread). */
    private Map<String,String> names() throws java.io.IOException {
        Map<String,String> cached=zhNames;
        if (cached!=null) return cached;
        synchronized (StashFlow.class) {
            if (zhNames==null) {
                StashAppraiser.Index index=StashAppraiser.Index.load(context.getAssets().open(ITEMS));
                Map<String,String> out=new HashMap<>();
                for (String[] value:index.byEn.values()) if ("ITEM".equals(value[0])) out.putIfAbsent(value[1],value[2]);
                zhNames=out;
            }
            return zhNames;
        }
    }
}
