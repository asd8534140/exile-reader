package tw.poepocket.reader;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Steam's own sign-in page in a WebView.  The password is typed into Steam's page and sent only
 * to Steam; this app never reads form fields and keeps only Steam's session cookies.
 */
public final class SteamLoginActivity extends Activity {
    private WebView web;
    private TextView note;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout screen=new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(ReaderView.BG);
        note=new TextView(this);
        note.setTextColor(ReaderView.INK);
        note.setPadding(24,16,24,8);
        note.setText("請登入「接收用小號」，勾選「記住我」。看到 Steam 聊天畫面後按「完成」。");
        screen.addView(note);
        Button done=new Button(this);
        done.setAllCaps(false);
        done.setText("完成");
        done.setOnClickListener(v->{
            CookieManager.getInstance().flush();
            if (OverlayService.running()) SteamChatReceiver.restart(getApplicationContext());
            finish();
        });
        screen.addView(done,new LinearLayout.LayoutParams(-1,-2));
        web=new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request) {
                String host=request.getUrl().getHost();
                boolean steam=host!=null && (host.equals("steamcommunity.com") || host.endsWith(".steamcommunity.com")
                    || host.equals("steampowered.com") || host.endsWith(".steampowered.com"));
                return !steam;
            }
            @Override public void onPageFinished(WebView view,String url) {
                if (SteamChatReceiver.hasSession()) note.setText("已登入 Steam。按「完成」返回。");
            }
        });
        screen.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(screen);
        web.loadUrl("https://steamcommunity.com/login/home/?goto=chat");
    }

    @Override protected void onDestroy() {
        if (web!=null) web.destroy();
        super.onDestroy();
    }
}
