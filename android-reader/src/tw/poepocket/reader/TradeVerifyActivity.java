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
 * Opens the official trade site once so the user can pass a Cloudflare check by hand.
 * The resulting site cookies stay in Android's WebView cookie store and are attached only to
 * requests to the same official host.  No account login is required or requested.
 */
public final class TradeVerifyActivity extends Activity {
    private WebView web;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String host="intl".equals(getIntent().getStringExtra("realm"))?"www.pathofexile.com":"pathofexile.tw";
        LinearLayout screen=new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(ReaderView.BG);
        TextView note=new TextView(this);
        note.setText("若出現驗證畫面請完成驗證；看到交易站頁面後按「完成」。不需要登入。");
        note.setTextColor(ReaderView.INK);
        note.setPadding(24,16,24,8);
        screen.addView(note);
        Button done=new Button(this);
        done.setAllCaps(false);
        done.setText("完成");
        done.setOnClickListener(v->{CookieManager.getInstance().flush();finish();});
        screen.addView(done,new LinearLayout.LayoutParams(-1,-2));
        web=new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setUserAgentString(AppraiserEngine.userAgent(this));
        CookieManager.getInstance().setAcceptCookie(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request) {
                String target=request.getUrl().getHost();
                return target==null || !(target.equals(host) || target.endsWith(".cloudflare.com") || target.equals("challenges.cloudflare.com"));
            }
        });
        screen.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(screen);
        web.loadUrl("https://"+host+"/trade");
    }

    @Override protected void onDestroy() {
        if (web!=null) web.destroy();
        super.onDestroy();
    }
}
