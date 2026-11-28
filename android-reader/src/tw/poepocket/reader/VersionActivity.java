package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 設定 → 版本與更新。顯示 App／核心／資料版本；使用者手動按「檢查更新」，只比對版本、顯示說明與 SHA-256，
 * 下載交給瀏覽器、安裝交給 Android 系統（系統會驗證簽章，簽章不同的 APK 無法覆蓋安裝）。
 * 更新來源寫在 assets/update/update-source.txt（HTTPS 的 manifest 網址）；沒填就明講「尚無更新來源」。不背景輪詢、不自動安裝。
 * Manifest 格式：{"packages":[{"id":"tw.poepocket.reader","versionCode":93,"versionName":"1.28.15","apkUrl":"https://…","sha256":"…","size":123,"changelog":"…"}]}
 */
public final class VersionActivity extends Activity {
    private TextView result;
    private LinearLayout form;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(ReaderView.BG);
        getWindow().setNavigationBarColor(ReaderView.BG);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(ReaderView.BG);
        form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16),dp(16),dp(16),dp(16));
        scroll.addView(form);
        setContentView(BackBar.wrap(this,scroll));
        add("版本與更新",24,ReaderView.GOLD);
        PackageInfo info=null;
        try {info=getPackageManager().getPackageInfo(getPackageName(),0);} catch (Exception ignored) {}
        StringBuilder text=new StringBuilder();
        text.append("App 版本：").append(info==null?"?":info.versionName);
        if (info!=null) text.append("（versionCode ").append(Build_versionCode(info)).append("）");
        text.append("\n查價核心：ExileAppraiser v0.3.13");
        text.append("\n天賦樹資料：PoB TreeData 3.30");
        text.append("\n套件名稱：").append(getPackageName());
        add(text.toString(),15,ReaderView.INK);
        Button check=new Button(this);
        check.setAllCaps(false);
        check.setText("檢查更新");
        form.addView(check,new LinearLayout.LayoutParams(-1,dp(52)));
        result=add("",14,ReaderView.INK);
        result.setPadding(0,dp(12),0,0);
        String source=source();
        if (source.isEmpty()) result.setText("尚未設定更新來源，所以還不能檢查更新。");
        check.setOnClickListener(v->check(source));
        mine=info==null?0:Build_versionCode(info);
    }

    private int mine;

    @SuppressWarnings("deprecation")
    private static int Build_versionCode(PackageInfo info) {return info.versionCode;}

    private String source() {
        try (InputStream in=getAssets().open("update/update-source.txt")) {
            byte[] b=new byte[2048];
            int n=in.read(b);
            return n<=0?"":new String(b,0,n,StandardCharsets.UTF_8).trim();
        } catch (Exception none) {return "";}
    }

    private void check(String source) {
        if (source.isEmpty()) {result.setText("尚未設定更新來源，所以還不能檢查更新。");return;}
        if (!source.startsWith("https://")) {result.setText("更新來源不是 https，已拒絕。");return;}
        result.setText("檢查中…");
        new Thread(()->{
            String message;
            String apk=null;
            try {
                HttpURLConnection c=(HttpURLConnection)new URL(source).openConnection();
                c.setConnectTimeout(8000);c.setReadTimeout(8000);
                c.setRequestProperty("User-Agent","PoeReader-update/1.0");
                if (c.getResponseCode()!=200) throw new java.io.IOException("HTTP "+c.getResponseCode());
                StringBuilder sb=new StringBuilder();
                try (BufferedReader in=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))) {
                    char[] buf=new char[4096];int n;
                    while ((n=in.read(buf))>0 && sb.length()<200000) sb.append(buf,0,n);
                }
                JSONArray list=new JSONObject(sb.toString()).getJSONArray("packages");
                JSONObject found=null;
                for (int i=0;i<list.length();i++) if (getPackageName().equals(list.getJSONObject(i).optString("id"))) found=list.getJSONObject(i);
                if (found==null) throw new java.io.IOException("更新清單裡沒有這個 App");
                int code=found.optInt("versionCode");
                if (code<=mine) message="目前已是最新（清單最新為 "+found.optString("versionName")+"）。";
                else {
                    message="有新版 "+found.optString("versionName")+"（versionCode "+code+"）\n"+found.optString("changelog")
                        +"\nSHA-256："+found.optString("sha256")+"\n下載後由 Android 系統驗證簽章並安裝；簽章不同會安裝失敗，舊版與資料不受影響。";
                    String url=found.optString("apkUrl");
                    if (url.startsWith("https://")) apk=url;
                }
            } catch (Exception error) {
                message="檢查失敗（保留目前版本）："+error.getMessage();
            }
            final String shown=message;
            final String link=apk;
            runOnUiThread(()->{
                result.setText(shown);
                if (link!=null) {
                    Button open=new Button(this);
                    open.setAllCaps(false);
                    open.setText("用瀏覽器下載");
                    open.setOnClickListener(v->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(link))));
                    form.addView(open,new LinearLayout.LayoutParams(-1,dp(52)));
                }
            });
        }).start();
    }

    private TextView add(String text,int size,int color) {
        TextView v=new TextView(this);
        v.setText(text);v.setTextSize(size);v.setTextColor(color);
        v.setPadding(0,dp(6),0,dp(6));
        form.addView(v);
        return v;
    }

    private int dp(int v) {return Math.round(v*getResources().getDisplayMetrics().density);}
}
