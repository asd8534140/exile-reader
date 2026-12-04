package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.provider.Settings;
import android.util.Log;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private TextView permission;
    private Button launch;
    private Button captureLaunch;
    private ReaderView reader;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private int startAttempt;
    private static final int CAPTURE_PERMISSION=549;
    static final String SHOW_ITEM="tw.poepocket.reader.SHOW_ITEM";
    private final ItemText.Listener itemListener=entry->{
        // Only when the floating reader is closed; otherwise the overlay shows it.
        if (!OverlayService.running() && reader!=null) reader.showItemText(entry);
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        RemoteRules.start(this);   // 買裝規則與詞庫：背景檢查公開倉庫有沒有新的（免重裝）
        TradeStatsSync.start(this);   // 截圖查價的官方詞綴庫（國際服＋台服）
        getWindow().setStatusBarColor(ReaderView.BG);
        getWindow().setNavigationBarColor(ReaderView.BG);
        LinearLayout screen=new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(ReaderView.BG);
        screen.setPadding(dp(14),dp(14),dp(14),dp(9));

        TextView title=label("流亡查閱器",28,ReaderView.GOLD);
        title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        LinearLayout heading=new LinearLayout(this);
        heading.setGravity(android.view.Gravity.CENTER_VERTICAL);
        heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button settings=new Button(this);
        settings.setAllCaps(false);
        settings.setText("設定 ▾");
        settings.setOnClickListener(view->startActivity(new Intent(this,SettingsHubActivity.class)));
        heading.addView(settings,new LinearLayout.LayoutParams(-2,dp(44)));
        final LinearLayout chrome=new LinearLayout(this);
        chrome.setOrientation(LinearLayout.VERTICAL);
        screen.addView(chrome);
        chrome.addView(heading);
        TextView description=label("進遊戲前開啟浮窗。點 Claude 桌寵（或「流」）開功能選單，拖曳可以移動。",15,ReaderView.INK);
        description.setPadding(0,dp(2),0,dp(9));
        chrome.addView(description);
        TextView tutorial=label("📘 第一次用？看新手教學（安裝與免費啟用）",14,ReaderView.GOLD);
        tutorial.setPadding(0,0,0,dp(9));
        tutorial.setOnClickListener(view->startActivity(new Intent(this,TutorialActivity.class)));
        chrome.addView(tutorial);

        permission=label("",13,ReaderView.MUTED);
        chrome.addView(permission);
        LinearLayout controls=new LinearLayout(this);
        launch=new Button(this);
        launch.setAllCaps(false);
        launch.setOnClickListener(view->startOverlay());
        controls.addView(launch,new LinearLayout.LayoutParams(0,dp(46),1));
        Button stop=new Button(this);
        stop.setAllCaps(false);
        stop.setText("關閉浮窗");
        stop.setOnClickListener(view->{
            startAttempt++;
            stopService(new Intent(this,OverlayService.class));
            TapMacro.removeAll();
            // Safety net: if any floating window is still on screen, end the whole app process.
            handler.postDelayed(()->{if (TapMacro.anyLeft()) android.os.Process.killProcess(android.os.Process.myPid());},400);
            launch.setEnabled(true);
            refreshPermission();
            Toast.makeText(this,"浮窗已關閉",Toast.LENGTH_SHORT).show();
        });
        controls.addView(stop,new LinearLayout.LayoutParams(-2,dp(46)));
        chrome.addView(controls);
        captureLaunch=new Button(this);
        captureLaunch.setAllCaps(false);
        captureLaunch.setText("截圖設定");
        captureLaunch.setOnClickListener(view->showCaptureOptions());
        chrome.addView(captureLaunch,new LinearLayout.LayoutParams(-1,dp(40)));
        reader=new ReaderView(this,new ReaderView.InputMode(){
            public void enable(EditText input) {
                input.requestFocus();
                input.post(()->getSystemService(InputMethodManager.class).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT));
            }
            public void disable(EditText input) {
                getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
            }
        });
        reader.setChromeHider(deep->chrome.setVisibility(deep?android.view.View.GONE:android.view.View.VISIBLE));
        reader.installCapture(null,this::snapshotFromApp,null);   // 查價頁的「截一張」：收起 App、截後面的遊戲畫面
        screen.addView(reader,new LinearLayout.LayoutParams(-1,0,1));
        screen.setFocusableInTouchMode(true);
        screen.requestFocus();
        setContentView(screen);
        ItemText.listen(itemListener);
        if (getIntent()!=null && getIntent().getBooleanExtra(SHOW_ITEM,false) && ItemText.latest()!=null)
            reader.showItemText(ItemText.latest());
    }

    private void snapshotFromApp() {
        if (!OverlayService.running()) {
            Toast.makeText(this,"先按「啟動浮窗」，再回來按這個鍵。",Toast.LENGTH_LONG).show();
            return;
        }
        startService(new Intent(this,OverlayService.class).setAction(OverlayService.SNAPSHOT));
        moveTaskToBack(true);
    }

    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request==CAPTURE_PERMISSION) {
            if (result==RESULT_OK && data!=null) {
                CaptureOptions.prefs(this).edit().putBoolean("projection",true).apply();
                startOverlay(data);
            }
            else permission.setText("畫面擷取未獲授權。可從此頁重新申請。");
            return;
        }
        if (request==NoteActivity.EDIT_REQUEST && result==RESULT_OK) reader.managePersonalEntries();
        if (request>=NoteTransfer.IMPORT && request<=NoteTransfer.EXPORT_CSV && result==RESULT_OK
                && data!=null && data.getData()!=null) transferNotes(request,data.getData());
    }

    private void transferNotes(int request,Uri file) {
        new Thread(()->{
            String status;
            try {
                PersonalEntries database=new PersonalEntries(getApplicationContext());
                if (request==NoteTransfer.IMPORT) {
                    try (java.io.InputStream in=getContentResolver().openInputStream(file)) {
                        status="匯入 "+NoteTransfer.importNotes(in,database)+" 筆資料。";
                    }
                } else {
                    String text=NoteTransfer.exportNotes(database.all(),request==NoteTransfer.EXPORT_CSV);
                    try (java.io.OutputStream out=getContentResolver().openOutputStream(file,"wt")) {
                        if (out==null) throw new java.io.IOException("無法寫入檔案。");
                        out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                    status="已匯出自訂資料。";
                }
            } catch (java.io.IOException error) {status=error.getMessage();}
            catch (Exception error) {status="檔案無法讀取或寫入。";}
            String message=status;
            runOnUiThread(()->{
                if(isDestroyed()) return;
                Toast.makeText(this,message,Toast.LENGTH_LONG).show();
                reader.managePersonalEntries();
            });
        },"poe-notes-transfer").start();
    }

    private TextView label(String text,int size,int color){
        TextView label=new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        return label;
    }

    @Override protected void onResume(){
        super.onResume();
        if (launch.isEnabled()) refreshPermission();
    }

    private void refreshPermission(){
        boolean allowed=Settings.canDrawOverlays(this);
        permission.setText(allowed?"浮窗權限已開啟":"首次使用請允許「顯示在其他應用程式上層」");
        launch.setText(allowed?"啟動浮窗":"設定浮窗權限");
        if (captureLaunch!=null) captureLaunch.setText(CaptureOptions.projection(this)?"截圖設定 · 備用分享":
            ScreenshotService.available()?"截圖設定 · 單張可用":"截圖設定 · 單張未就緒");
    }

    private void startOverlay() {startOverlay(null);}

    private void showCaptureOptions() {
        String lang=CaptureOptions.language(this);
        String method=CaptureOptions.projection(this)?"備用螢幕分享":"無障礙單張截圖";
        new android.app.AlertDialog.Builder(this).setTitle("截圖設定")
            .setItems(new String[]{
                "目前："+method+" · 無障礙"+(ScreenshotService.available()?"已就緒":"未就緒"),
                "使用單張截圖／開啟無障礙設定","使用備用螢幕分享並授權",
                "辨識語言："+(lang.equals("eng")?"英文":lang.equals("chi_tra")?"繁體中文":"自動辨識"),
                "交易伺服器："+(CaptureOptions.prefs(this).getString("realm","tw").equals("tw")?"台服":"國際服"),
                "本機引擎："+(CaptureOptions.paddle(this)?"PP-OCR（自動選模型）":"Tesseract")
            },(dialog,index)->{
                if (index==1) {
                    boolean previous=CaptureOptions.projection(this);
                    CaptureOptions.prefs(this).edit().putBoolean("projection",false).apply();
                    if (previous) stopService(new Intent(this,OverlayService.class));
                    if (!ScreenshotService.available()) startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } else if (index==2) requestCaptureBeforeGame();
                else if (index==3) chooseCaptureValue("辨識語言","language",
                    new String[]{"自動辨識","繁體中文","英文"},new String[]{"auto","chi_tra","eng"});
                else if (index==4) chooseCaptureValue("交易伺服器","realm",
                    new String[]{"台服","國際服"},new String[]{"tw","intl"});
                else if (index==5) chooseCaptureValue("本機引擎","ocr_engine",
                    new String[]{"PP-OCR（自動選模型）","Tesseract"},new String[]{"paddle","tesseract"});
            }).setNegativeButton("關閉",null).show();
    }

    private void chooseCaptureValue(String title,String key,String[] labels,String[] values) {
        new android.app.AlertDialog.Builder(this).setTitle(title).setItems(labels,(dialog,index)->
            CaptureOptions.prefs(this).edit().putString(key,values[index]).apply()).show();
    }

    private void requestCaptureBeforeGame() {
        if (!Settings.canDrawOverlays(this)) {startOverlay();return;}
        MediaProjectionManager projection=getSystemService(MediaProjectionManager.class);
        try {
            Intent consent=Build.VERSION.SDK_INT>=34
                ?projection.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                :projection.createScreenCaptureIntent();
            startActivityForResult(consent,CAPTURE_PERMISSION);
        } catch (RuntimeException error) {
            permission.setText("無法開啟 Android 畫面擷取授權（"+error.getClass().getSimpleName()+"）。");
        }
    }

    private void startOverlay(Intent grant){
        if(!Settings.canDrawOverlays(this)){
            Intent settings=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()));
            try {startActivity(settings);}
            catch (RuntimeException error){
                Toast.makeText(this,"請從 Android 設定開啟浮窗權限。",Toast.LENGTH_LONG).show();
            }
            return;
        }
        reader.endInput();
        launch.setEnabled(false);
        captureLaunch.setEnabled(false);
        permission.setText("正在啟動浮窗…");
        int attempt=++startAttempt;
        ResultReceiver reply=new ResultReceiver(handler) {
            @Override protected void onReceiveResult(int code,Bundle details) {
                if (attempt!=startAttempt || isFinishing() || isDestroyed()) return;
                startAttempt++;
                launch.setEnabled(true);
                captureLaunch.setEnabled(true);
                if (code==OverlayService.STARTED) {
                    Toast.makeText(MainActivity.this,grant==null?"點畫面上的「流」就能查詢":"已授權。進 GFN 後按浮窗的「價」再截取畫面。",
                        Toast.LENGTH_SHORT).show();
                    finish();
                    return;
                }
                refreshPermission();
                String message=details==null?null:details.getString(OverlayService.MESSAGE);
                permission.setText(message==null?"浮窗啟動失敗。":message);
            }
        };
        try {
            Intent start=new Intent(this,OverlayService.class).putExtra(OverlayService.RESULT,reply);
            if (grant!=null) start.putExtra(OverlayService.PROJECTION_GRANT,grant);
            startForegroundService(start);
            handler.postDelayed(()->{
                if (attempt!=startAttempt || isFinishing() || isDestroyed()) return;
                startAttempt++;
                launch.setEnabled(true);
                captureLaunch.setEnabled(true);
                permission.setText("未收到浮窗服務的回應，請再試一次。");
            },8000);
        } catch(RuntimeException error){
            startAttempt++;
            launch.setEnabled(true);
            captureLaunch.setEnabled(true);
            Log.e("PoEPocketOverlay","Unable to start overlay service",error);
            permission.setText("無法啟動浮窗服務（"+error.getClass().getSimpleName()+"）。");
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent!=null && intent.getBooleanExtra(SHOW_ITEM,false) && ItemText.latest()!=null)
            reader.showItemText(ItemText.latest());
    }

    @Override protected void onDestroy(){
        ItemText.unlisten(itemListener);
        handler.removeCallbacksAndMessages(null);
        if(reader!=null) reader.dispose();
        super.onDestroy();
    }
}
