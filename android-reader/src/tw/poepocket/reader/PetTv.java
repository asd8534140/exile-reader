package tw.poepocket.reader;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * "電視": a big floating web page (YouTube / bilibili / any address) that pops up above the pet's head. Drag the top bar to move
 * it, drag the ◢ corner to resize it, ◐ changes the transparency. Only http(s) pages are opened inside it.
 */
final class PetTv {
    static final String YOUTUBE="https://m.youtube.com/", BILIBILI="https://m.bilibili.com/";
    private static final String PREFS="pet_tv";
    private final Context context;
    private final WindowManager manager;
    private final FrameLayout root;
    private final WebView web;
    private final Runnable onClosed;
    private WindowManager.LayoutParams window;
    private boolean attached, closed;
    private int alphaStep;
    private Rect area=new Rect();

    @SuppressLint({"SetJavaScriptEnabled","ClickableViewAccessibility"})
    PetTv(Context context,WindowManager manager,Runnable onClosed) {
        this.context=context;
        this.manager=manager;
        this.onClosed=onClosed;
        root=new FrameLayout(context);
        GradientDrawable frame=new GradientDrawable();
        frame.setColor(Color.rgb(20,14,13));
        frame.setCornerRadius(dp(10));
        frame.setStroke(dp(2),Color.rgb(0xB7,0x6C,0x44));
        root.setBackground(frame);
        root.setClipToOutline(true);
        LinearLayout column=new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout bar=new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Color.rgb(38,27,25));
        bar.setPadding(dp(4),0,dp(2),0);
        column.addView(bar,new LinearLayout.LayoutParams(-1,dp(30)));
        web=new WebView(context);
        web.setBackgroundColor(Color.BLACK);
        WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request) {
                String scheme=request.getUrl().getScheme();
                return scheme==null || !(scheme.equals("http") || scheme.equals("https"));   // app deep links (bilibili://, intent://) stay out
            }
        });
        column.addView(web,new LinearLayout.LayoutParams(-1,0,1f));
        addButton(bar,"‹",view->{if (web.canGoBack()) web.goBack();});
        addButton(bar,"YT",view->web.loadUrl(YOUTUBE));
        addButton(bar,"B站",view->web.loadUrl(BILIBILI));
        addButton(bar,"貼網址",view->pasteAddress());
        View spacer=new View(context);
        bar.addView(spacer,new LinearLayout.LayoutParams(0,1,1f));
        addButton(bar,"◐",view->cycleAlpha());
        addButton(bar,"✕",view->close());
        // dragging the bar moves the window
        bar.setOnTouchListener(new View.OnTouchListener() {
            private float startX,startY;private int fromX,fromY;
            @Override public boolean onTouch(View v,MotionEvent event) {
                if (window==null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: startX=event.getRawX();startY=event.getRawY();fromX=window.x;fromY=window.y;return true;
                    case MotionEvent.ACTION_MOVE:
                        window.x=fromX+Math.round(event.getRawX()-startX);
                        window.y=fromY+Math.round(event.getRawY()-startY);
                        update();
                        return true;
                    default: return true;
                }
            }
        });
        // the corner grip resizes it
        TextView grip=new TextView(context);
        grip.setText("◢");
        grip.setTextColor(Color.rgb(0xE8,0x9D,0x60));
        grip.setTextSize(15);
        grip.setGravity(Gravity.CENTER);
        grip.setBackgroundColor(Color.argb(150,20,14,13));
        FrameLayout.LayoutParams gripParams=new FrameLayout.LayoutParams(dp(30),dp(30),Gravity.BOTTOM|Gravity.RIGHT);
        root.addView(grip,gripParams);
        grip.setOnTouchListener(new View.OnTouchListener() {
            private float startX,startY;private int fromW,fromH;
            @Override public boolean onTouch(View v,MotionEvent event) {
                if (window==null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: startX=event.getRawX();startY=event.getRawY();fromW=window.width;fromH=window.height;return true;
                    case MotionEvent.ACTION_MOVE:
                        window.width=clamp(fromW+Math.round(event.getRawX()-startX),dp(200),Math.max(dp(200),area.width()));
                        window.height=clamp(fromH+Math.round(event.getRawY()-startY),dp(150),Math.max(dp(150),area.height()));
                        update();
                        return true;
                    case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: remember();return true;
                    default: return true;
                }
            }
        });
    }

    private void addButton(LinearLayout bar,String text,View.OnClickListener click) {
        TextView button=new TextView(context);
        button.setText(text);
        button.setTextColor(Color.rgb(255,233,212));
        button.setTextSize(12);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(7),0,dp(7),0);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(Color.rgb(74,47,38));
        bg.setCornerRadius(dp(8));
        button.setBackground(bg);
        button.setOnClickListener(click);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,dp(22));
        params.rightMargin=dp(3);
        bar.addView(button,params);
    }

    /** Pops up above the pet's head (below it when there is no room); size and last page are remembered. */
    boolean show(View anchor,Rect usable) {
        area=new Rect(usable);
        SharedPreferences prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        int defaultW=Math.min(area.width()-dp(12),dp(380));
        int w=clamp(prefs.getInt("w",defaultW),dp(200),Math.max(dp(200),area.width()));
        int h=clamp(prefs.getInt("h",Math.round(defaultW*9f/16f)+dp(30)),dp(150),Math.max(dp(150),area.height()));
        int[] location=new int[2];
        anchor.getLocationOnScreen(location);
        int x=clamp(location[0]+anchor.getWidth()/2-w/2,area.left,Math.max(area.left,area.right-w));
        int y=location[1]-h-dp(6);
        if (y<area.top) y=Math.min(location[1]+anchor.getHeight()+dp(6),Math.max(area.top,area.bottom-h));
        window=new WindowManager.LayoutParams(w,h,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                |WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
        if (android.os.Build.VERSION.SDK_INT>=30) window.setFitInsetsTypes(0);
        window.gravity=Gravity.TOP|Gravity.LEFT;
        window.x=x;
        window.y=Math.max(area.top,y);
        window.setTitle("桌寵電視");
        try {
            manager.addView(root,window);
            attached=true;
            web.loadUrl(prefs.getString("url",YOUTUBE));
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    private void pasteAddress() {
        ClipboardManager clipboard=(ClipboardManager)context.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip=clipboard==null?null:clipboard.getPrimaryClip();
        String text=clip!=null && clip.getItemCount()>0 && clip.getItemAt(0).getText()!=null?clip.getItemAt(0).getText().toString().trim():"";
        if (text.matches("(?is)^https?://\\S+$")) web.loadUrl(text);
        else Toast.makeText(context,"剪貼簿裡沒有網址（先複製影片網址再按「貼網址」）",Toast.LENGTH_LONG).show();
    }

    private void cycleAlpha() {
        alphaStep=(alphaStep+1)%3;
        if (window!=null) {window.alpha=alphaStep==0?1f:alphaStep==1?0.75f:0.5f;update();}
    }

    private void update() {
        if (!attached || closed) return;
        try {manager.updateViewLayout(root,window);} catch (RuntimeException ignored) {}
    }

    private void remember() {
        if (window==null) return;
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putInt("w",window.width).putInt("h",window.height).apply();
    }

    void close() {
        if (closed) return;
        closed=true;
        String url=web.getUrl();
        SharedPreferences.Editor edit=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit();
        if (url!=null && url.startsWith("http")) edit.putString("url",url);
        edit.apply();
        remember();
        if (attached) {
            attached=false;
            if (root.isAttachedToWindow()) {
                try {manager.removeViewImmediate(root);}
                catch (IllegalArgumentException alreadyDetached) {}
            }
        }
        web.stopLoading();
        web.destroy();                       // stops the sound too
        if (onClosed!=null) onClosed.run();
    }

    private static int clamp(int value,int min,int max) {return Math.max(min,Math.min(max,value));}
    private int dp(int value) {return Math.round(value*context.getResources().getDisplayMetrics().density);}
}
