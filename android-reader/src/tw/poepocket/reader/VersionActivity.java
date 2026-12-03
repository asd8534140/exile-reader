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
 * 倉庫是私人的：沒有 GitHub 唯讀權杖時改用「在瀏覽器開啟發布頁」（手機瀏覽器有登入 GitHub 就能下載）。不背景輪詢、不自動安裝。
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

        // GitHub 唯讀權杖（私人倉庫才需要）
        GithubToken token=new GithubToken(this);
        add("GitHub 讀取權杖（選填）",17,ReaderView.GOLD).setPadding(0,dp(24),0,dp(4));
        add("倉庫是私人的，App 要有權杖才能自己下載更新。到 GitHub → Settings → Developer settings → Fine-grained tokens 建一把，"
            +"只勾這個倉庫、Contents 選 Read-only。權杖加密存在手機，只送到 GitHub。沒有也沒關係：可以用「在瀏覽器開啟發布頁」下載。",12,ReaderView.MUTED);
        TextView tokenState=add("目前權杖："+token.masked(),13,ReaderView.MUTED);
        android.widget.EditText field=new android.widget.EditText(this);
        field.setHint("貼上 github_pat_… 權杖");
        field.setTextColor(ReaderView.INK);
        field.setHintTextColor(ReaderView.MUTED);
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(field);
        LinearLayout row=new LinearLayout(this);
        Button save=button("儲存權杖");
        save.setOnClickListener(v->{
            try {token.save(field.getText().toString());field.setText("");tokenState.setText("目前權杖："+token.masked());check();}
            catch (IllegalArgumentException bad) {tokenState.setText(bad.getMessage());}
            catch (Exception error) {tokenState.setText("儲存失敗："+error.getClass().getSimpleName());}
        });
        Button remove=button("刪除權杖");
        remove.setOnClickListener(v->{token.clear();tokenState.setText("目前權杖：未設定");});
        row.addView(save,new LinearLayout.LayoutParams(0,dp(48),1));
        row.addView(remove,new LinearLayout.LayoutParams(0,dp(48),1));
        form.addView(row);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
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
            boolean noAccess=false;
            String token=null;
            try {
                try {token=new GithubToken(this).read();} catch (Exception unreadable) {token=null;}
                found=UpdateCheck.newest(UpdateCheck.releases(token),mineName);
                message=found==null?"目前已是最新版（"+mineName+"）。"
                    :"有新版 "+found.versionText()+(found.prerelease?"（測試版）":"")+"\n"+found.assetName
                        +(found.size>0?"　"+(found.size/1048576)+" MB":"")
                        +"\n下載後由 Android 系統驗證簽章並安裝；簽章不同會安裝失敗，舊版與資料不受影響。";
            } catch (UpdateCheck.NoAccess denied) {
                noAccess=true;
                message=denied.getMessage()+"\n可以按下面的按鈕，用已登入 GitHub 的瀏覽器開發布頁下載；或在下方貼上 GitHub 權杖，之後就能一鍵下載安裝。";
            } catch (Exception error) {
                message="檢查失敗（保留目前版本）："+(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage());
            }
            String shown=message, key=token;
            UpdateCheck.Release release=found;
            boolean browser=noAccess || found!=null;
            runOnUiThread(()->{
                result.setText(shown);
                if (release!=null && key!=null) {
                    Button install=button("下載並安裝 "+release.versionText());
                    install.setOnClickListener(v->downloadAndInstall(release,key,install));
                    actions.addView(install,new LinearLayout.LayoutParams(-1,dp(52)));
                }
                if (browser) {
                    Button open=button("在瀏覽器開啟發布頁");
                    String url=release!=null && key==null && !release.browserUrl.isEmpty()?release.browserUrl:UpdateCheck.RELEASES_PAGE;
                    open.setOnClickListener(v->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))));
                    actions.addView(open,new LinearLayout.LayoutParams(-1,dp(52)));
                }
            });
        }).start();
    }

    private void downloadAndInstall(UpdateCheck.Release release,String token,Button button) {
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
                UpdateCheck.download(release,token,apk,done->{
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
