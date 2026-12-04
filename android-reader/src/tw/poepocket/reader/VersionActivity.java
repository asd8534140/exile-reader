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
 * 設定 → 版本與更新。顯示 App／核心／資料版本；按「檢查更新」讀 GitHub 倉庫 asd8534140/exile-reader 的發布版（含測試版），
 * 有新版就「下載並安裝」：App 自己下載 APK，交給 Android 系統的安裝畫面（系統會驗證簽章，簽章不同的 APK 無法覆蓋安裝）。
 * 倉庫是公開的，不需要權杖。只有使用者按「檢查更新」才查；安裝前一定由系統跳出確認畫面。
 */
public final class VersionActivity extends Activity {
    static final String INSTALL_STATUS = "tw.poepocket.reader.INSTALL_STATUS";
    private TextView result;
    private LinearLayout form, actions;
    private int mine;
    private String mineName = "";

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
        mine=info==null?0:Build_versionCode(info);
        mineName=info==null?"":info.versionName;
        StringBuilder text=new StringBuilder();
        text.append("App 版本：").append(info==null?"?":info.versionName);
        if (info!=null) text.append("（versionCode ").append(mine).append("）");
        text.append("\n查價核心：ExileAppraiser v0.3.13");
        text.append("\n天賦樹資料：PoB TreeData 3.30");
        text.append("\n套件名稱：").append(getPackageName());
        add(text.toString(),15,ReaderView.INK);
        Button check=button("檢查更新");
        form.addView(check,new LinearLayout.LayoutParams(-1,dp(52)));
        result=add("",14,ReaderView.INK);
        result.setPadding(0,dp(12),0,0);
        actions=new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        form.addView(actions);
        check.setOnClickListener(v->check());

        add("按「檢查更新」會看 GitHub 上 asd8534140/exile-reader 最新的版本（含測試版），有新版就能一鍵下載並安裝。"
            +"買裝規則與詞庫平常會在 App 啟動時自動同步，不用為了它們重裝。",12,ReaderView.MUTED);
        add(RemoteRules.status(this),12,ReaderView.MUTED);
        add(TradeStatsSync.status(this),12,ReaderView.MUTED);
        if (INSTALL_STATUS.equals(getIntent().getAction())) installStatus(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (INSTALL_STATUS.equals(intent.getAction())) installStatus(intent);
    }

    @SuppressWarnings("deprecation")
    private static int Build_versionCode(PackageInfo info) {return info.versionCode;}

    private void check() {
        result.setText("檢查中…");
        actions.removeAllViews();
        new Thread(()->{
            String message;
            UpdateCheck.Release found=null;
            try {
                found=UpdateCheck.newest(UpdateCheck.releases(),mineName);
                message=found==null?"目前已是最新版（"+mineName+"）。"
                    :"有新版 "+found.versionText()+(found.prerelease?"（測試版）":"")+"\n"+found.assetName
                        +(found.size>0?"　"+(found.size/1048576)+" MB":"")
                        +"\n下載後由 Android 系統驗證簽章並安裝；簽章不同會安裝失敗，舊版與資料不受影響。";
            } catch (Exception error) {
                message="檢查失敗（保留目前版本）："+(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage());
            }
            String shown=message;
            UpdateCheck.Release release=found;
            runOnUiThread(()->{
                result.setText(shown);
                if (release!=null) {
                    Button install=button("下載並安裝 "+release.versionText());
                    install.setOnClickListener(v->downloadAndInstall(release,install));
                    actions.addView(install,new LinearLayout.LayoutParams(-1,dp(52)));
                }
            });
        }).start();
    }

    private void downloadAndInstall(UpdateCheck.Release release,Button button) {
        if (android.os.Build.VERSION.SDK_INT>=26 && !getPackageManager().canRequestPackageInstalls()) {
            result.setText("請先允許「流亡查閱器」安裝應用程式，開好後回來再按一次「下載並安裝」。");
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));
            return;
        }
        button.setEnabled(false);
        result.setText("下載中…");
        new Thread(()->{
            java.io.File apk=new java.io.File(getCacheDir(),"update.apk");
            try {
                UpdateCheck.download(release,apk,done->{
                    if (release.size>0) {int pct=(int)(done*100/release.size);runOnUiThread(()->result.setText("下載中… "+pct+"%"));}
                });
                runOnUiThread(()->result.setText("下載完成，準備安裝…"));
                install(apk);
            } catch (Exception error) {
                String why=error.getMessage()==null?error.getClass().getSimpleName():error.getMessage();
                runOnUiThread(()->{result.setText("下載或安裝失敗（保留目前版本）："+why);button.setEnabled(true);});
            }
        }).start();
    }

    /** 交給系統安裝程式（系統會跳出確認畫面，並檢查簽章）。 */
    private void install(java.io.File apk) throws java.io.IOException {
        android.content.pm.PackageInstaller installer=getPackageManager().getPackageInstaller();
        android.content.pm.PackageInstaller.SessionParams params=new android.content.pm.PackageInstaller.SessionParams(
            android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(getPackageName());
        int id=installer.createSession(params);
        try (android.content.pm.PackageInstaller.Session session=installer.openSession(id)) {
            try (java.io.InputStream in=new java.io.FileInputStream(apk);
                 java.io.OutputStream out=session.openWrite("update.apk",0,apk.length())) {
                byte[] buf=new byte[65536];
                for (int n;(n=in.read(buf))!=-1;) out.write(buf,0,n);
                session.fsync(out);
            }
            Intent callback=new Intent(this,VersionActivity.class).setAction(INSTALL_STATUS);
            int flags=android.app.PendingIntent.FLAG_UPDATE_CURRENT|(android.os.Build.VERSION.SDK_INT>=31?android.app.PendingIntent.FLAG_MUTABLE:0);
            session.commit(android.app.PendingIntent.getActivity(this,id,callback,flags).getIntentSender());
        }
    }

    @SuppressWarnings("deprecation")
    private void installStatus(Intent intent) {
        int status=intent.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS,-999);
        if (status==android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm=intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm!=null) startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        if (result==null) return;
        if (status==android.content.pm.PackageInstaller.STATUS_SUCCESS) result.setText("更新完成。");
        else if (status!=-999) result.setText("安裝沒有完成（保留目前版本）："
            +intent.getStringExtra(android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE));
    }

    private Button button(String text) {
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        return b;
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
