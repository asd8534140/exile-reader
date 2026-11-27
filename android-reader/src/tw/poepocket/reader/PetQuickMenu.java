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
                    if (command.matches("reader|price|buy|income|reminders|settings|exit|close")) view.post(()->{
                        if (attached) select.accept(command);
                    });
                }
                return true;
            }
        });
    }

    private static final String[][] ITEMS={
        {"reader","📖","編年史"},{"price","💰","查價"},{"buy","🛒","買裝"},{"income","📈","收益"},{"reminders","🔔","提醒"},{"settings","⚙️","設定"}};
    private static final int[] ARC_ABOVE={-180,-144,-108,-72,-36,0};
    /** Used when the pet sits near the top edge: the buttons fan out below/beside it instead (the gap at the bottom is for 離開). */
    private static final int[] ARC_BELOW={195,160,125,55,20,-15};

    /** Round buttons fan out around the pet; 離開 sits under its feet. The window is a transparent square centred on the pet. */
    boolean show(View anchor,Rect area) {
        int[] location=new int[2];
        anchor.getLocationOnScreen(location);
        int cx=location[0]+anchor.getWidth()/2, cy=location[1]+anchor.getHeight()/2;
        int btn=dp(44);
        int half=Math.max(anchor.getWidth(),anchor.getHeight())/2;
        int ring=Math.max(half+dp(32),dp(72));
        int size=2*(ring+btn/2+dp(8))+0;
        int exitH=dp(22);
        if (area.width()<dp(180) || area.height()<dp(180)) return false;
        if (size>area.width()) {ring=Math.max(dp(52),(area.width()-btn-dp(16))/2);size=2*(ring+btn/2+dp(8));}
        if (size>area.height()) {ring=Math.max(dp(52),(area.height()-btn-dp(16))/2);size=2*(ring+btn/2+dp(8));}
        int wx=PetMath.clamp(cx-size/2,area.left,Math.max(area.left,area.right-size));
        int wy=PetMath.clamp(cy-size/2,area.top,Math.max(area.top,area.bottom-size));
        int px=cx-wx, py=cy-wy;                       // pet centre inside the window
        boolean below=py-ring-btn/2<dp(2) && py+ring+btn/2<=size;
        int[] arc=below?ARC_BELOW:ARC_ABOVE;
        float d=view.getResources().getDisplayMetrics().density;
        StringBuilder items=new StringBuilder();
        for (int i=0;i<ITEMS.length;i++) {
            double ang=Math.toRadians(arc[i]);
            float x=(px+(float)(ring*Math.cos(ang)))/d, y=(py+(float)(ring*Math.sin(ang)))/d;
            items.append("<a class=\"b").append("buy".equals(ITEMS[i][0])?" hot":"").append("\" href=\"/").append(ITEMS[i][0]).append("\" style=\"left:").append(Math.round(x))
                .append("px;top:").append(Math.round(y)).append("px;--i:").append(i).append("\"><i>").append(ITEMS[i][1])
                .append("</i><b>").append(ITEMS[i][2]).append("</b></a>\n");
        }
        StringBuilder sparks=new StringBuilder();
        int[][] spots={{-145,12},{-108,8},{-72,12},{-35,8},{-175,6},{-5,6},{55,10},{125,10}};
        for (int i=0;i<spots.length;i++) {
            double ang=Math.toRadians(spots[i][0]);
            float x=(px+(float)((ring+dp(spots[i][1]*2+10))*Math.cos(ang)))/d, y=(py+(float)((ring+dp(spots[i][1]*2+10))*Math.sin(ang)))/d;
            sparks.append("<span class=\"spark\" style=\"left:").append(Math.round(x)).append("px;top:").append(Math.round(y))
                .append("px;animation-delay:").append(i*0.3f).append("s\">✦</span>");
        }
        int exitY=Math.min(size-exitH-dp(2),py+anchor.getHeight()/2+dp(2));
        try {
            if (source==null) try (InputStream input=view.getContext().getAssets().open(PAGE)) {
                java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
                byte[] buffer=new byte[4096];
                for (int n;(n=input.read(buffer))!=-1;) bytes.write(buffer,0,n);
                source=bytes.toString("UTF-8");
            }
            String html=source.replace("{{BTN}}",String.valueOf(Math.round(btn/d)))
                .replace("{{RING_L}}",String.valueOf(Math.round((px-ring)/d))).replace("{{RING_T}}",String.valueOf(Math.round((py-ring)/d)))
                .replace("{{RING_D}}",String.valueOf(Math.round(2*ring/d)))
                .replace("{{ITEMS}}",items.toString()).replace("{{SPARKS}}",sparks.toString())
                .replace("{{EXIT_X}}",String.valueOf(Math.round(px/d))).replace("{{EXIT_Y}}",String.valueOf(Math.round(exitY/d)));
            view.loadDataWithBaseURL(ORIGIN,html,"text/html","UTF-8",null);
            WindowManager.LayoutParams window=new WindowManager.LayoutParams(size,size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    |WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    |WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,PixelFormat.TRANSLUCENT);
            if (android.os.Build.VERSION.SDK_INT>=30) window.setFitInsetsTypes(0);
            window.gravity=Gravity.TOP|Gravity.LEFT;
            window.x=wx;
            window.y=wy;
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
