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
    private Button steamLaunch;
    private final ItemText.Listener itemListener=entry->{
        // Only when the floating reader is closed; otherwise the overlay shows it.
        if (!OverlayService.running() && reader!=null) reader.showItemText(entry);
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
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
        Button aiSettings=new Button(this);
        aiSettings.setAllCaps(false);
        aiSettings.setText("AI 設定");
        aiSettings.setOnClickListener(view->startActivity(new Intent(this,AiSettingsActivity.class)));
        heading.addView(aiSettings,new LinearLayout.LayoutParams(-2,dp(44)));
        screen.addView(heading);
        TextView description=label("進遊戲前開啟浮窗。點「流」可以查資料，拖曳搜尋列左側把手可以移動。",15,ReaderView.INK);
        description.setPadding(0,dp(2),0,dp(9));
        screen.addView(description);

        permission=label("",13,ReaderView.MUTED);
        screen.addView(permission);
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
        screen.addView(controls);
        captureLaunch=new Button(this);
        captureLaunch.setAllCaps(false);
        captureLaunch.setText("截圖設定");
        captureLaunch.setOnClickListener(view->showCaptureOptions());
        steamLaunch=new Button(this);
        steamLaunch.setAllCaps(false);
        steamLaunch.setOnClickListener(view->showSteamOptions());
        Button relayLaunch=new Button(this);
        relayLaunch.setAllCaps(false);
        relayLaunch.setText("Steam 網頁聊天");
        relayLaunch.setOnClickListener(view->showSteamChatOptions());
        relayLaunch.setOnLongClickListener(view->{showRelayOptions();return true;});
        LinearLayout setupRow=new LinearLayout(this);
        setupRow.addView(captureLaunch,new LinearLayout.LayoutParams(0,dp(40),1));
        setupRow.addView(steamLaunch,new LinearLayout.LayoutParams(0,dp(40),1));
        setupRow.addView(relayLaunch,new LinearLayout.LayoutParams(0,dp(40),1));
        screen.addView(setupRow,new LinearLayout.LayoutParams(-1,-2));
        reader=new ReaderView(this,new ReaderView.InputMode(){
            public void enable(EditText input) {
                input.requestFocus();
                input.post(()->getSystemService(InputMethodManager.class).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT));
            }
            public void disable(EditText input) {
                getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
            }
        });
        screen.addView(reader,new LinearLayout.LayoutParams(-1,0,1));
        screen.setFocusableInTouchMode(true);
        screen.requestFocus();
        setContentView(screen);
        ItemText.listen(itemListener);
        if (getIntent()!=null && getIntent().getBooleanExtra(SHOW_ITEM,false) && ItemText.latest()!=null)
            reader.showItemText(ItemText.latest());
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
        if (SteamNotificationListener.granted(this) && !SteamNotificationListener.prefs(this).contains("service"))
            SteamNotificationListener.rebind(this);
        if (launch.isEnabled()) refreshPermission();
    }

    private void refreshPermission(){
        boolean allowed=Settings.canDrawOverlays(this);
        permission.setText(allowed?"浮窗權限已開啟":"首次使用請允許「顯示在其他應用程式上層」");
        launch.setText(allowed?"啟動浮窗":"設定浮窗權限");
        if (steamLaunch!=null) steamLaunch.setText(SteamNotificationListener.granted(this)
            ?(SteamNotificationListener.enabled(this)?"Steam 接收 · 已就緒":"Steam 接收 · 已暫停"):"Steam 接收 · 未授權");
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

    private void showSteamChatOptions() {
        boolean signed=SteamChatReceiver.hasSession();
        boolean enabled=SteamChatReceiver.enabled(this);
        String account=SteamChatReceiver.account(this);
        new android.app.AlertDialog.Builder(this).setTitle("Steam 網頁聊天（推薦）")
            .setItems(new String[]{
                signed?"已登入"+(account.isEmpty()?"":"："+account)+"（點此重新登入）":"未登入（點此登入接收用小號）",
                "接收："+(enabled?"啟用中（點此暫停）":"已暫停（點此啟用）"),
                "狀態："+SteamChatReceiver.status(),
                "登出 Steam",
                "使用步驟",
                "流亡查閱器鍵盤（測試）：點此開啟鍵盤設定"
            },(dialog,index)->{
                if (index==5) {
                    startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
                    Toast.makeText(this,"打開「流亡查閱器鍵盤」，之後在 GFN 叫出鍵盤時切換過去",Toast.LENGTH_LONG).show();
                    return;
                }
                if (index==0) startActivity(new Intent(this,SteamLoginActivity.class));
                else if (index==1) {
                    SteamChatReceiver.prefs(this).edit().putBoolean("enabled",!enabled).apply();
                    if (enabled) SteamChatReceiver.stop(); else if (OverlayService.running()) SteamChatReceiver.start(this);
                } else if (index==3) {
                    SteamChatReceiver.stop();
                    SteamChatReceiver.signOut(this);
                    Toast.makeText(this,"已登出 Steam",Toast.LENGTH_SHORT).show();
                } else if (index==4) {
                    new android.app.AlertDialog.Builder(this).setTitle("使用步驟").setMessage(
                        "第一次：按「登入」，登入接收用小號（勾記住我）。\n\n"
                        +"每次查價：\n"
                        +"1. 浮窗要開著。\n"
                        +"2. GFN 裡裝備上按 Ctrl+Alt+C → Shift+Tab → 在和小號的聊天貼上送出 → Shift+Tab。\n"
                        +"3. 約 3 秒內浮窗自動跳出解析。\n\n"
                        +"不需要 Steam 通知。App 只保留 Steam 的登入狀態，不保存帳密；不用時可按「登出 Steam」。")
                        .setPositiveButton("知道了",null).show();
                }
            }).setNegativeButton("關閉",null).show();
    }

    private void showRelayOptions() {
        boolean enabled=WebRelay.enabled(this);
        String address=WebRelay.address(this);
        new android.app.AlertDialog.Builder(this).setTitle("網頁傳送（推薦）")
            .setItems(new String[]{
                "複製設定連結（第一次設定用）",
                "接收："+(enabled?"啟用中（點此暫停）":"已暫停（點此啟用）"),
                "狀態："+WebRelay.status(),
                "換一個新連結（舊的立即失效）",
                "使用步驟"
            },(dialog,index)->{
                if (index==0) {
                    android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);
                    if (clipboard!=null) clipboard.setPrimaryClip(android.content.ClipData.newPlainText("網頁傳送",WebRelay.senderLink(this)));
                    Toast.makeText(this,"已複製設定連結，請照「使用步驟」第 2 步貼到 Steam",Toast.LENGTH_LONG).show();
                } else if (index==1) {
                    WebRelay.prefs(this).edit().putBoolean("enabled",!enabled).apply();
                    if (enabled) WebRelay.stop(); else if (OverlayService.running()) WebRelay.start(getApplicationContext());
                } else if (index==3) {
                    WebRelay.prefs(this).edit().remove("topic").apply();
                    if (OverlayService.running()) WebRelay.restart(getApplicationContext());
                    Toast.makeText(this,"新網址："+WebRelay.address(this),Toast.LENGTH_LONG).show();
                } else if (index==4) {
                    new android.app.AlertDialog.Builder(this).setTitle("使用步驟").setMessage(
                        "第一次設定（只做一次）：\n"
                        +"1. 按「複製設定連結」。\n"
                        +"2. 在手機 Steam App 把它貼給大號送出（小號傳大號）。\n"
                        +"3. 在 GFN 按 Shift+Tab，在聊天裡複製那串連結，打開覆蓋介面的網頁瀏覽器，貼到網址列打開，之後不要關它（可加書籤）。\n\n"
                        +"每次查價：\n"
                        +"滑鼠停在裝備上 Ctrl+Alt+C → Shift+Tab → Ctrl+V（貼上就自動送出，看到 OK）→ Shift+Tab。\n"
                        +"浮窗要開著，會自動展開並解析。\n\n"
                        +"文字經開源服務 ntfy.sh 轉送，不用帳號；連結就是鑰匙，別給別人，外流就按「換一個新連結」。")
                        .setPositiveButton("知道了",null).show();
                }
            }).setNegativeButton("關閉",null).show();
    }

    private void showSteamOptions() {
        boolean granted=SteamNotificationListener.granted(this);
        boolean enabled=SteamNotificationListener.enabled(this);
        String sender=SteamNotificationListener.sender(this);
        new android.app.AlertDialog.Builder(this).setTitle("Steam 裝備文字接收")
            .setItems(new String[]{
                "通知存取："+(granted?"已授權":"未授權（點此開啟設定）"),
                "接收："+(enabled?"啟用中（點此暫停）":"已暫停（點此啟用）"),
                "指定聊天對象："+(sender.isEmpty()?"任何 Steam 聊天":sender),
                "最近狀態："+SteamNotificationListener.lastStatus(this),
                "使用步驟",
                "監聽服務："+SteamNotificationListener.serviceStatus(this)+"（點此重新連接）"
            },(dialog,index)->{
                if (index==5) {
                    SteamNotificationListener.rebind(this);
                    Toast.makeText(this,"已要求重新連接，幾秒後再打開此選單查看",Toast.LENGTH_LONG).show();
                    return;
                }
                if (index==0) startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                else if (index==1) {
                    SteamNotificationListener.prefs(this).edit().putBoolean("enabled",!enabled).apply();
                    refreshPermission();
                } else if (index==2) {
                    EditText input=new EditText(this);
                    input.setSingleLine(true);
                    input.setText(sender);
                    input.setHint("寄件帳號的 Steam 暱稱（選填）");
                    new android.app.AlertDialog.Builder(this).setTitle("只接收這位好友的訊息").setView(input)
                        .setPositiveButton("儲存",(d,w)->{
                            SteamNotificationListener.prefs(this).edit().putString("sender",input.getText().toString().trim()).apply();
                            refreshPermission();
                        }).setNegativeButton("取消",null).show();
                } else if (index==4) {
                    new android.app.AlertDialog.Builder(this).setTitle("使用步驟").setMessage(
                        "1. 手機的 Steam App 登入「接收用」小號，並開啟 Steam 聊天通知。\n"
                        +"2. 在這裡授權「通知存取」給流亡查閱器。\n"
                        +"3. 在 GFN 的 POE 內，滑鼠停在裝備上按 Ctrl+Alt+C（含階級與區間）或 Ctrl+C。\n"
                        +"4. Shift+Tab 開啟 Steam 覆蓋介面，在與小號的聊天視窗貼上（Ctrl+V）並送出。\n"
                        +"5. 手機收到通知後，浮窗會自動展開並解析、可直接查價。\n\n"
                        +"若通知內容被截斷，浮窗會提示；請到 Steam App 複製該訊息，再按浮窗「貼上裝備文字」。\n"
                        +"本功能只讀取 Steam App 的通知內容，不登入 Steam、不保存或上傳訊息。")
                        .setPositiveButton("知道了",null).show();
                }
            }).setNegativeButton("關閉",null).show();
    }

    @Override protected void onDestroy(){
        ItemText.unlisten(itemListener);
        handler.removeCallbacksAndMessages(null);
        if(reader!=null) reader.dispose();
        super.onDestroy();
    }
}
