package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.InputStream;
import java.io.IOException;
import java.util.function.Consumer;

/** A bounded, nonmodal overlay. The HTML is also the exact source for the visual preview. */
final class PetQuickMenu {
    private static final String PAGE="pet/quick-menu.html";
    private static final String ORIGIN="https://pet.invalid/";
    private static String source;
    private final WindowManager manager;
    private final WebView view;
    private boolean attached, disposed;

    PetQuickMenu(Context context,WindowManager manager,Consumer<String> select,Runnable dismiss) {
        this.manager=manager;
        view=new WebView(context);
        view.setBackgroundColor(Color.TRANSPARENT);
        view.setVerticalScrollBarEnabled(false);
        view.setHorizontalScrollBarEnabled(false);
        view.setOnTouchListener((v,event)->{
            if (event.getActionMasked()!=android.view.MotionEvent.ACTION_OUTSIDE) return false;
            if (attached) view.post(dismiss);
            return true;
        });
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        view.getSettings().setBlockNetworkLoads(true);
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView web,WebResourceRequest request) {
                if (!request.isForMainFrame() || !attached) return true;
                String uri=request.getUrl().toString();
                if (uri.startsWith(ORIGIN)) {
                    String command=uri.substring(ORIGIN.length());
                    if (command.matches("reader|price|income|reminders|motions|settings")) view.post(()->{
                        if (attached) select.accept(command);
                    });
                }
                return true;
            }
        });
    }

    boolean show(View anchor,Rect area) {
        int[] location=new int[2];
        anchor.getLocationOnScreen(location);
        int w=Math.min(dp(228),area.width()),h=dp(145);
        if (w<dp(100) || area.height()<h) return false;
        int head=location[1]+anchor.getHeight()/10;
        PetMotion.Placement position=PetMotion.place(location[0]-area.left,head-area.top,anchor.getWidth(),
            anchor.getHeight()*9/10,w,h,area.width(),area.height(),dp(3));
        try {
            if (source==null) try (InputStream input=view.getContext().getAssets().open(PAGE)) {
                java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
                byte[] buffer=new byte[4096];
                for (int n;(n=input.read(buffer))!=-1;) bytes.write(buffer,0,n);
                source=bytes.toString("UTF-8");
            }
            String html=source.replace("<html lang=\"zh-Hant\">","<html lang=\"zh-Hant\" data-side=\""
                +position.side+"\" style=\"--pointer:"+position.pointer+"%\">");
            view.loadDataWithBaseURL(ORIGIN,html,"text/html","UTF-8",null);
            WindowManager.LayoutParams window=new WindowManager.LayoutParams(w,h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    |WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    |WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,PixelFormat.TRANSLUCENT);
            if (android.os.Build.VERSION.SDK_INT>=30) window.setFitInsetsTypes(0);
            window.gravity=Gravity.TOP|Gravity.LEFT;
            window.x=area.left+position.x;
            window.y=area.top+position.y;
            window.setTitle("桌寵功能選單");
            manager.addView(view,window);
            attached=true;
            return true;
        } catch (IOException | RuntimeException failure) {
            return false;
        }
    }

    void close() {
        if (disposed) return;
        disposed=true;
        if (attached) {
            attached=false;
            if (view.isAttachedToWindow()) {
                try {manager.removeViewImmediate(view);}
                catch (IllegalArgumentException alreadyDetached) {}
            }
        }
        view.destroy();
    }

    private int dp(int value) {return Math.round(value*view.getResources().getDisplayMetrics().density);}
}
