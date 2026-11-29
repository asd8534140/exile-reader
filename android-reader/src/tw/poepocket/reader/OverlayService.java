package tw.poepocket.reader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class OverlayService extends Service {
    static final String STOP = "tw.poepocket.reader.STOP";
    static final String RESULT = "tw.poepocket.reader.OVERLAY_RESULT";
    static final String PROJECTION_GRANT = "tw.poepocket.reader.PROJECTION_GRANT";
    static final String MESSAGE = "message";
    static final int STARTED = 1;
    private static final String TAG = "PoEPocketOverlay";
    private static final String CHANNEL = "reader_overlay";
    private static final int NOTICE = 113;
    private WindowManager manager;
    private DisplayManager displays;
    private WindowManager.LayoutParams layout;
    private LinearLayout root;
    private Button bubble;
    private ReaderView reader;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private CaptureSession capture;
    private RegionOverlay selection;
    private SnapshotOverlay preview;
    private Bitmap lastSnapshot;
    private Rect snapshotRegion;
    private Rect cachedRegion;
    private String cachedLanguage="";
    private ItemEvidence.Result cachedRecognition;
    private long captureStarted, captureMillis;
    private Rect lastScreen;
    private int lastRotation;
    private FrameOcr ocr;
    private Rect previousRegion;
    private boolean busy,destroying;
    private int snapshotRequest;
    private String unavailable="目前沒有 Android 畫面擷取工作階段。請在進遊戲前從主畫面授權。";
    private boolean expanded,maximized;
    private boolean webTyping;
    private String windowOrientation="";
    private int preferredWidth,preferredHeight;
    private boolean typing,macroHidden;
    private int keyboardEpoch;
    private PetOverlayDialogs petDialogs;
    private PetTouch petTouch;
    private boolean imeVisible;
    private int beforeKeyboardY;
    private final Runnable refreshDisplay=this::displayChanged;
    private final DisplayManager.DisplayListener displayListener=new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) {}
        @Override public void onDisplayRemoved(int id) {}
        @Override public void onDisplayChanged(int id) {
            if (id==Display.DEFAULT_DISPLAY) queueDisplayUpdate();
        }
    };

    // ---- desk pet (replaces the 「流」 dot and the gold 「查」 button unless turned off) ----
    private PetSettings petSettings;
    private boolean petMode;
    private LinearLayout petBox;
    private LinearLayout petTools;
    private PetView petView;
    private PetBubble petBubble;
    private int petX,petY,panelX,panelY;

    private static volatile boolean running;
    private TapMacro macro;
    private final ItemText.Listener itemListener=this::itemReceived;

    static boolean running() {return running;}

    @Override public IBinder onBind(Intent intent) { return null; }

    /** Item text from AI screenshot / share / clipboard: open the panel and appraise it. */
    private void itemReceived(ItemText.Entry entry) {
        if (destroying || root==null || reader==null) return;
        if (petView!=null) petView.setPose(PetView.Pose.IDLE,0);
        if (!expanded) expand(true);
        reader.showItemText(entry);
    }

    /** From the app's 查價 page: leave the app, then take the screenshot of what is behind it (the game). */
    static final String SNAPSHOT="tw.poepocket.reader.SNAPSHOT";

    @SuppressWarnings("deprecation")
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent!=null && SNAPSHOT.equals(intent.getAction())) {
            if (root!=null) ui.postDelayed(()->{if (root!=null && !destroying) {expand(true);reader.priceByScreenshot();}},1000);
            return START_NOT_STICKY;
        }
        if (intent!=null && PetSettings.RELOAD.equals(intent.getAction())) {
            if (root!=null) applyPetSettings(); else stopSelf();
            return START_NOT_STICKY;
        }
        if (intent == null || STOP.equals(intent.getAction())) {
            if (macro!=null) macro.dismiss();
            TapMacro.removeAll();
            stopSelf();
            // Safety net for the notification's 關閉浮窗: never leave a floating window behind.
            new Handler(Looper.getMainLooper()).postDelayed(()->{
                if (TapMacro.anyLeft()) android.os.Process.killProcess(android.os.Process.myPid());
            },400);
            return START_NOT_STICKY;
        }
        ResultReceiver callback=intent.getParcelableExtra(RESULT);
        Intent grant=Build.VERSION.SDK_INT>=33?intent.getParcelableExtra(PROJECTION_GRANT,Intent.class)
            :intent.getParcelableExtra(PROJECTION_GRANT);
        String stage="背景服務";
        try {
            foreground(grant!=null || captureActive());
            if (!Settings.canDrawOverlays(this)) {
                sendResult(callback,0,"系統目前未授予流亡查閱器浮窗權限。");
                stopSelf();
                return START_NOT_STICKY;
            }
            stage="建立浮窗";
            if (root == null) showBubble();
            if (grant!=null) {
                stage="啟動畫面擷取";
                if (capture!=null) capture.close();
                capture=null;
                try {
                    capture=new CaptureSession(this,grant,fullScreen(),this::projectionEnded);
                    previousRegion=null;
                } catch (RuntimeException error) {
                    foreground(false);
                    Log.w(TAG,"Projection start rejected",error);
                    unavailable="Android 無法啟動畫面擷取（"+error.getClass().getSimpleName()+"）。";
                    sendResult(callback,0,unavailable);
                    return START_NOT_STICKY;
                }
            }
            sendResult(callback,STARTED,null);
        } catch (RuntimeException error) {
            Log.e(TAG,"Overlay startup failed at " + stage,error);
            sendResult(callback,0,stage+"失敗（"+error.getClass().getSimpleName()+"）。");
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private boolean captureActive() {return capture!=null && capture.active();}

    private void foreground(boolean projection) {
        Notification notification=createNotification(projection);
        if (Build.VERSION.SDK_INT>=29) {
            int type=projection?ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION:0;
            if (Build.VERSION.SDK_INT>=34) type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
            startForeground(NOTICE,notification,type);
        } else startForeground(NOTICE,notification);
    }

    private static void sendResult(ResultReceiver callback, int result, String message) {
        if (callback == null) return;
        Bundle details=new Bundle();
        details.putString(MESSAGE,message);
        callback.send(result,details);
    }

    private Notification createNotification(boolean projection) {
        NotificationManager notifications=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"流亡浮窗",NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        notifications.createNotificationChannel(channel);
        Intent stop=new Intent(this,OverlayService.class).setAction(STOP);
        PendingIntent stopAction=PendingIntent.getService(this,1,stop,PendingIntent.FLAG_IMMUTABLE);
        PendingIntent home=PendingIntent.getActivity(this,2,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("流亡浮窗啟用中")
            .setContentText(projection?"框選擷取已授權。只在按下「辨識」時取畫面。":"遊戲上方的「流」可以開啟查詢")
            .setOngoing(true)
            .setContentIntent(home)
            .addAction(new Notification.Action.Builder(null,"關閉浮窗",stopAction).build())
            .build();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private Button control(String name) {
        Button control=new Button(root.getContext());
        control.setAllCaps(false);
        control.setText(name);
        control.setTextSize(14);
        control.setTextColor(ReaderView.GOLD);
        control.setPadding(0,0,0,0);
        control.setMinWidth(0);
        control.setMinimumWidth(0);
        control.setMinHeight(0);
        control.setMinimumHeight(0);
        control.setBackground(reader.shape(ReaderView.PANEL,ReaderView.LINE,8));
        return control;
    }

    private void showBubble() {
        Context windowContext=this;
        displays=getSystemService(DisplayManager.class);
        if (Build.VERSION.SDK_INT >= 30) {
            Display screen=displays.getDisplay(Display.DEFAULT_DISPLAY);
            if (screen == null || !screen.isValid()) {
                throw new IllegalStateException("The primary display is unavailable");
            }
            windowContext=createDisplayContext(screen)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null);
        }
        manager=windowContext.getSystemService(WindowManager.class);
        root=new LinearLayout(windowContext);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setElevation(dp(8));
        root.setBackgroundColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((view,insets)->{
                boolean showing=insets.isVisible(WindowInsets.Type.ime());
                if(imeVisible && !showing && typing && reader!=null) reader.post(reader::endInput);
                if (imeVisible!=showing) {
                    imeVisible=showing;
                    root.post(this::updateWindow);
                }
                return insets;
            });
        }
        reader=new ReaderView(windowContext,new ReaderView.InputMode() {
            public void enable(EditText input) {
                beforeKeyboardY=layout.y;
                typing=true;
                int request=++keyboardEpoch;
                updateWindow();
                input.requestFocus();
                // show the keyboard only once the system has really given this window focus (over Chrome it can take a moment)
                whenWindowFocused(600,focused->input.postDelayed(()->{
                    if (request==keyboardEpoch && acceptsFocus() && input.isShown() && input.hasFocus()) {
                        input.getContext().getSystemService(InputMethodManager.class).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT);
                    }
                },focused?60:0));
            }
            public void disable(EditText input) {
                keyboardEpoch++;
                input.getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
                typing=webTyping;   // restore WebView focus while the trade page is open
                imeVisible=false;
                layout.y=beforeKeyboardY;
                updateWindow();
            }
            public void withFocus(Runnable read) {readWithFocus(read);}
            public void webInput(boolean on) {
                // The trade page has its own text boxes: keep the window focusable while it is shown.
                webTyping=on;
                if (typing==on) return;
                if (on) beforeKeyboardY=layout.y;
                typing=on;
                if (!on) {imeVisible=false;layout.y=beforeKeyboardY;}
                updateWindow();
            }
        },true);
        bubble=control("流");
        bubble.setTextSize(19);
        bubble.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        bubble.setContentDescription("開啟流亡查閱浮窗");
        bubble.setBackground(reader.shape(ReaderView.PANEL,ReaderView.GOLD,24));
        bubble.setOnClickListener(view->expand(true));
        bubble.setOnTouchListener(new Drag());
        root.addView(bubble,new LinearLayout.LayoutParams(-1,-1));
        petSettings=new PetSettings(this);
        petMode=petSettings.enabled();
        petBox=buildPet(windowContext);
        root.addView(petBox,new LinearLayout.LayoutParams(-2,-2));

        reader.installOverlayControls(new Drag(),()->expand(false),this::stopSelf,this::updateWindow,this::toggleMaximized);
        TextView resizeHandle=new TextView(windowContext);
        resizeHandle.setText("◢");
        resizeHandle.setTextColor(ReaderView.GOLD);
        resizeHandle.setGravity(Gravity.END|Gravity.BOTTOM);
        resizeHandle.setPadding(0,0,dp(5),dp(2));
        resizeHandle.setContentDescription("拖曳調整浮窗大小");
        resizeHandle.setOnTouchListener(new Resize());
        reader.installResizeHandle(resizeHandle);
        reader.installCapture(this::beginSelection,this::takeSnapshot,this::showSnapshot);
        reader.installStash(this::stashQuick);
        reader.installStashGrid(this::stashGridQuick);
        running=true;
        ItemText.listen(itemListener);
        // Warm up so the first 「查」 doesn't wait for the item databases and the price core.
        ui.postDelayed(()->{
            if (destroying || reader==null) return;
            reader.warmUpAppraiser();
            new Thread(()->{try {catalog();} catch (Exception ignored) {}},"poe-warmup").start();
        },1500);
        reader.setVisibility(View.GONE);
        root.addView(reader,new LinearLayout.LayoutParams(-1,0,1));

        layout=new WindowManager.LayoutParams(dp(49),dp(49),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,windowFlags(),PixelFormat.TRANSLUCENT);
        layout.gravity=Gravity.TOP|Gravity.LEFT;
        layout.softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        layout.setTitle("流亡查閱器");
        Rect screen=usableArea();
        layout.x=Math.max(dp(4),screen.width()-dp(60));
        layout.y=Math.max(dp(4),screen.height()/3);
        restoreGeometry(screen);
        bubble.setVisibility(petMode?View.GONE:View.VISIBLE);
        petBox.setVisibility(petMode?View.VISIBLE:View.GONE);
        manager.addView(root,layout);
        OverlayCurtain.added(root);
        petBubble=new PetBubble(windowContext,manager);
        petDialogs=new PetOverlayDialogs(windowContext,this::usableArea);
        macro=new TapMacro(windowContext,manager,this::aiQuick,hidden->{
            if (root==null) return;
            macroHidden=hidden;
            if (petView!=null) petView.setPaused(hidden || screenOff);   // alpha 0 is still "shown": stop decoding / redrawing
            if (hidden) {
                cancelPetInteraction();
                releaseOverlayInput();
            }
            updateWindow();
        });
        if (!petMode) try {macro.show();} catch (RuntimeException error) {Log.w(TAG,"Macro button unavailable",error);}
        applyPetSettings();
        watchScreen();
        companion=new PetCompanion(this,new PetCompanion.Host() {
            @Override public boolean canSpeak() {
                return petShowing() && petQuickMenu==null && !petView.playingClip() && (petDialogs==null || !petDialogs.showing())
                    && petBubble!=null && !petBubble.showing() && !busy && !macroHidden && root.getVisibility()==View.VISIBLE;
            }
            @Override public void show(String title,String detail,long millis) {
                if (petShowing() && petBubble!=null) {petView.setPose(PetView.Pose.HAPPY,1400);updateWindow();petBubble.show(title,detail,millis);}
            }
        },petSettings);
        companion.start();
        lastScreen=fullScreen();
        lastRotation=rotation();
        displays.registerDisplayListener(displayListener,ui);
    }

    @SuppressWarnings("deprecation")
    private Rect fullScreen() {
        Display screen=displays.getDisplay(Display.DEFAULT_DISPLAY);
        Point size=new Point();
        if (screen!=null) screen.getRealSize(size);
        if (size.x<1 || size.y<1) {
            if (Build.VERSION.SDK_INT>=30) return new Rect(manager.getMaximumWindowMetrics().getBounds());
            manager.getDefaultDisplay().getRealSize(size);
        }
        return new Rect(0,0,size.x,size.y);
    }

    private int rotation() {
        Display screen=displays.getDisplay(Display.DEFAULT_DISPLAY);
        return screen==null?0:screen.getRotation();
    }

    private void queueDisplayUpdate() {
        ui.removeCallbacks(refreshDisplay);
        ui.postDelayed(refreshDisplay,90);
    }

    private void displayChanged() {
        if (destroying || root==null) return;
        Rect next=fullScreen();
        int rotation=rotation();
        if (!next.equals(lastScreen) || rotation!=lastRotation) {
            lastScreen=next;
            lastRotation=rotation;
            cancelPetInteraction();
            previousRegion=null;
            if (selection!=null) {
                hideSelection();
                reader.showCaptureStatus("畫面已轉向。請重新框選。");
            }
            if (captureActive()) {
                try {capture.screenChanged(next);}
                catch (RuntimeException error) {
                    reader.showCaptureStatus("擷取畫面尺寸尚未更新。可再按「截一張」試一次。");
                }
            }
        }
        updateWindow();
    }

    private void beginSelection() {
        if (!captureActive()) {takeSnapshot();return;}
        if (busy || selection!=null) return;
        reader.endInput();
        RegionOverlay frame=new RegionOverlay(root.getContext(),previousRegion,()->{
            hideSelection();
            reader.showCaptureStatus("已取消，可再次點「框選」。");
        },this::readSelection);
        try {
            root.setVisibility(View.INVISIBLE);
            manager.addView(frame, fullscreenWindow("遊戲內透明框選"));
            OverlayCurtain.added(frame);
            selection=frame;
        } catch (RuntimeException error) {
            root.setVisibility(View.VISIBLE);
            reader.showCaptureStatus("Android 未能顯示透明框選層（"+error.getClass().getSimpleName()+"）。");
        }
    }

    private WindowManager.LayoutParams fullscreenWindow(String title) {
        WindowManager.LayoutParams placement=new WindowManager.LayoutParams(-1,-1,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        placement.gravity=Gravity.TOP|Gravity.LEFT;
        placement.setTitle(title);
        if (Build.VERSION.SDK_INT>=30) placement.setFitInsetsTypes(0);
        if (Build.VERSION.SDK_INT>=28) placement.layoutInDisplayCutoutMode=
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        return placement;
    }

    private void hideSelection() {
        if (selection!=null) {
            if (selection.isAttachedToWindow()) manager.removeViewImmediate(selection);
            OverlayCurtain.removed(selection);
            selection=null;
        }
        if (root!=null) root.setVisibility(View.VISIBLE);
    }

    private void readSelection(Rect region) {
        captureStarted=android.os.SystemClock.elapsedRealtime();
        previousRegion=new Rect(region);
        hideSelection();
        captureFrame(region);
    }

    private OverlayCurtain.Token curtain;

    /**
     * 取圖前：本 App 所有浮窗（主浮窗、桌寵、圈圈、膠囊、對話框、倉庫標籤、連點鈕…）一起遮起來、收鍵盤（OverlayCurtain）。
     * 取到圖、失敗、取消都會 openCurtain；萬一都沒回來，8 秒後自己還原，不會一直藏著。
     */
    private void closeCurtain() {
        if (petBubble!=null) petBubble.hide();
        OverlayCurtain.open(curtain);
        OverlayCurtain.Token token=OverlayCurtain.close(this);
        curtain=token;
        Diagnostics.technical("截圖遮簾：隱藏 "+token.count()+" 個本 App 浮窗（共 "+OverlayCurtain.attached()+" 個）");
        ui.postDelayed(()->{if (curtain==token) openCurtain();},8000);
    }

    private void openCurtain() {
        OverlayCurtain.Token token=curtain;
        curtain=null;
        OverlayCurtain.open(token);
    }

    private void takeSnapshot() {
        if (busy) return;
        captureStarted=android.os.SystemClock.elapsedRealtime();
        reader.endInput();
        if (CaptureOptions.projection(this)) {captureFrame(null);return;}
        if (!ScreenshotService.available()) {
            captureFailed("無障礙截圖未就緒。請在首頁「截圖設定」啟用，或自行選擇備用分享。");
            return;
        }
        busy=true;
        int request=++snapshotRequest;
        closeCurtain();
        ui.postDelayed(()->{
            if (destroying || request!=snapshotRequest) return;
            int orientation=rotation();
            Rect bounds=fullScreen();
            ScreenshotService.capture((frame,error)->{
                if (destroying || request!=snapshotRequest) {
                    if (frame!=null) frame.recycle();
                    return;
                }
                snapshotRequest++;
                if (orientation!=rotation() || !bounds.equals(fullScreen())) {
                    if (frame!=null) frame.recycle();
                    captureFailed("截圖時方向或畫面尺寸改變，請再按一次「截一張」。");
                    return;
                }
                if (frame==null) {captureFailed(error);return;}
                openCurtain();
                if (stashGridNext) {stashGridNext=false;stashGridSnapshot(frame);} else if (stashNext) {stashNext=false;stashSnapshot(frame);} else if (new ClaudeKey(this).enabled()) aiSnapshot(frame); else acceptSnapshot(frame);
            });
        },180);
        ui.postDelayed(()->{
            if (destroying || request!=snapshotRequest) return;
            snapshotRequest++;
            captureFailed("Android 未在時限內回傳無障礙截圖，可再試一次。");
        },4500);
    }

    private void captureFrame(Rect region) {
        if (!captureActive()) {reader.showCaptureStatus(unavailable);return;}
        if (busy) return;
        Rect screen=fullScreen();
        int lockedRotation=rotation();
        CaptureSession session=capture;
        busy=true;
        closeCurtain();
        // Let every overlay window leave the compositor before attaching a fresh frame surface
        // (the virtual display only delivers frames composed after the surface is attached, so no stale frame).
        ui.postDelayed(()->{
            if (destroying) return;
            Rect currentScreen=fullScreen();
            if (capture!=session || (region!=null && (!screen.equals(currentScreen)||lockedRotation!=rotation()))) {
                captureFailed("擷取工作階段或畫面方向已變更，請重新框選。");
                return;
            }
            int frameRotation=rotation();
            session.capture(region,currentScreen,(crop,error)->{
                if (destroying) {if (crop!=null) crop.recycle();return;}
                openCurtain();
                if (error!=null || crop==null) {captureFailed(error);return;}
                if (frameRotation!=rotation() || !currentScreen.equals(fullScreen())) {
                    crop.recycle();
                    captureFailed("取圖時畫面剛轉向。請在方向穩定後再擷取。");
                    return;
                }
                if (region==null) {
                    if (stashGridNext) {stashGridNext=false;stashGridSnapshot(crop);} else if (stashNext) {stashNext=false;stashSnapshot(crop);} else if (new ClaudeKey(this).enabled()) aiSnapshot(crop); else acceptSnapshot(crop);
                } else {
                    captureMillis=android.os.SystemClock.elapsedRealtime()-captureStarted;
                    recognize(crop,0,null,"");
                }
            });
        },180);
    }

    private long busySince;
    private static ItemEvidence catalogCache;

    /** Item database for AI heading correction (loaded once, off the UI thread). */
    private ItemEvidence catalog() throws java.io.IOException {
        synchronized (OverlayService.class) {
            if (catalogCache==null) catalogCache=new ItemEvidence(AssetStreams.open(getAssets(),"itemdb/poe1-330.tsv.gz"));
            return catalogCache;
        }
    }

    private static java.util.Set<String> gemNamesCache;
    private static UniqueFingerprints fingerprintsCache;

    /** 傳奇詞綴指紋（截圖文字名稱不明時用詞綴認傳奇）；讀不到就是 null（校正照舊、不認傳奇）。 */
    private UniqueFingerprints fingerprints() {
        synchronized (OverlayService.class) {
            if (fingerprintsCache==null) {
                try (java.io.InputStream in=getAssets().open("itemdb/unique-fingerprints.tsv")) {fingerprintsCache=new UniqueFingerprints(in);}
                catch (java.io.IOException ignored) {}
            }
            return fingerprintsCache;
        }
    }

    /** Chinese gem names (itemdb/gem-catalog.tsv) for the AI gem name check; empty if unreadable. */
    private java.util.Set<String> gemNames() {
        synchronized (OverlayService.class) {
            if (gemNamesCache==null) {
                java.util.Set<String> names=new java.util.HashSet<>();
                try (java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(
                        getAssets().open("itemdb/gem-catalog.tsv"),java.nio.charset.StandardCharsets.UTF_8))) {
                    for (String row;(row=in.readLine())!=null;) {
                        String[] f=row.split("\t",-1);
                        if (f.length==3 && f[0].equals("cmn-Hant")) names.add(f[1]);
                    }
                } catch (java.io.IOException ignored) {}
                gemNamesCache=names;
            }
            return gemNamesCache;
        }
    }

    /** 「查」: always shows a status in the panel, never fails silently. */
    private boolean aiQuick() {
        if (destroying || reader==null) return true;
        ClaudeKey key=new ClaudeKey(this);
        if (!key.configured()) {
            if (!expanded) expand(true);
            reader.showAiStatus("尚未設定 Anthropic 金鑰：主畫面「AI 設定」→ 截圖 AI 查價，貼上金鑰後按「儲存截圖 AI 設定」。");
            return true;
        }
        if (!key.enabled()) {
            if (!expanded) expand(true);
            reader.showAiStatus("截圖 AI 查價已暫停：到「AI 設定」勾選「啟用截圖 AI 查價」。");
            return true;
        }
        if (busy) {
            if (android.os.SystemClock.elapsedRealtime()-busySince<30000) {
                if (petShowing()) petSay("等我一下","上一次還在處理中…",3000);
                else {if (!expanded) expand(true);reader.showAiStatus("上一次還在處理中，請稍等…");}
                return true;
            }
            busy=false;
        }
        if (!CaptureOptions.projection(this) && !ScreenshotService.available()) {
            if (!expanded) expand(true);
            reader.showAiStatus("無障礙截圖未開啟：手機設定 → 無障礙 →「流亡查閱器單張截圖」打開後再按「查」。");
            return true;
        }
        // With the pet, the panel opens only when the result is ready; the pet "thinks" meanwhile.
        if (petShowing()) petView.setPose(PetView.Pose.THINK,0);
        else if (!expanded) expand(true);
        reader.showAiStatus("截圖中…");
        busySince=android.os.SystemClock.elapsedRealtime();
        takeSnapshot();
        return true;
    }

    /**
     * 單鍵查價：乾淨截圖 → 本機找出唯一可信的物品說明框（PaddleOcr.detect＋TooltipLocator）→ 只把那塊送 Claude。
     * 找不到、或有兩個以上的說明框：不送任何東西，開這張截圖讓玩家框選後按「AI 精準辨識」確認（GPT #7246914655 Q3）。
     * 不傳整張畫面、不多叫一次 AI；原圖只留在手機（「回看截圖」）。
     */
    private void aiSnapshot(Bitmap frame) {
        if (lastSnapshot!=null) lastSnapshot.recycle();
        lastSnapshot=frame;
        snapshotRegion=null;
        reader.snapshotAvailable(frame.getWidth(),frame.getHeight());
        if (!expanded && !petMode) expand(true);
        reader.showAiStatus("在手機上找物品說明框…");
        if (petShowing()) {
            petView.setPose(PetView.Pose.THINK,0);
            petSay("我看看…","先在手機上找說明框",0);
        }
        if (ocr==null) ocr=new FrameOcr(root);
        FrameOcr engine=ocr;
        int width=frame.getWidth(), height=frame.getHeight();
        busy=true;
        busySince=android.os.SystemClock.elapsedRealtime();
        new Thread(()->{
            long started=android.os.SystemClock.elapsedRealtime();
            TooltipLocator.Result found;
            try {
                int[] pixels=new int[width*height];
                if (frame.isRecycled()) throw new IllegalStateException("screenshot gone");
                frame.getPixels(pixels,0,width,0,0,width,height);
                found=TooltipLocator.locate(engine.paddleSession().detect(pixels,width,height,240),pixels,width,height);
            } catch (Exception | LinkageError | OutOfMemoryError error) {
                found=new TooltipLocator.Result(null,0,"手機上的文字偵測無法使用（"+error.getClass().getSimpleName()+"）");
            }
            TooltipLocator.Result result=found;
            long millis=android.os.SystemClock.elapsedRealtime()-started;
            ui.post(()->{
                busy=false;
                if (destroying || lastSnapshot!=frame) return;
                Diagnostics.technical("說明框定位："+(result.crop==null?"沒有定位（"+result.reason+"）"
                    :"裁切 "+(result.crop[2]-result.crop[0])+"×"+(result.crop[3]-result.crop[1])+" / 整張 "+width+"×"+height)
                    +" · "+result.lines+" 行 · "+millis+" ms");
                if (result.crop!=null) {
                    snapshotRegion=new Rect(result.crop[0],result.crop[1],result.crop[2],result.crop[3]);
                    aiCrop(new Rect(snapshotRegion),"本機定位");
                } else askToFrame(result.reason);
            });
        },"poe-tooltip-locate").start();
    }

    /** No single trustworthy tooltip: nothing is sent; the player frames it on this screenshot (or goes back). */
    private void askToFrame(String reason) {
        String why=reason==null||reason.isEmpty()?"找不到唯一的物品說明框":reason;
        reader.showAiStatus("還沒送出：「"+why+"」。請在截圖上框出物品說明框，按「AI 精準辨識」確認才會送出；按返回就不送。");
        if (petShowing()) petSay("幫我框一下","「"+why+"」：框出說明框再送",6000);
        showSnapshot("「"+why+"」：框出要查的那個說明框，按「AI 精準辨識」確認才送出（只送框選範圍）。");
    }

    /** Only the framed / located tooltip goes to Claude (the user's own key), never the whole screen. */
    private void aiCrop(Rect region,String how) {
        Bitmap frame=lastSnapshot;
        if (frame==null || busy) return;
        Rect bounds=new Rect(region);
        if (!bounds.intersect(0,0,frame.getWidth(),frame.getHeight()) || bounds.width()<8 || bounds.height()<8) {askToFrame("框選範圍太小");return;}
        Bitmap crop=Bitmap.createBitmap(frame,bounds.left,bounds.top,bounds.width(),bounds.height());
        sendToVision(crop,how+" "+bounds.width()+"×"+bounds.height());
    }

    /** The located or framed tooltip (not the whole screenshot) → Claude reads it → item text → normal price check. */
    private void sendToVision(Bitmap picture,String how) {
        ClaudeKey key=new ClaudeKey(this);
        String first=key.model();
        reader.showAiStatus("AI 讀圖中（"+(first.equals(ClaudeKey.SONNET)?"Sonnet":"Haiku")+" · "+how+"）…");
        if (petShowing()) {
            petView.setPose(PetView.Pose.THINK,0);
            petSay("我看看…","AI 讀圖中（"+(first.equals(ClaudeKey.SONNET)?"Sonnet":"Haiku")+"）",0);
        }
        // 1568 px is the long edge the API keeps anyway: smaller only loses detail on small tooltip text.
        float scale=Math.min(1f,1568f/Math.max(picture.getWidth(),picture.getHeight()));
        Bitmap small=Bitmap.createScaledBitmap(picture,Math.max(8,Math.round(picture.getWidth()*scale)),
            Math.max(8,Math.round(picture.getHeight()*scale)),true);
        java.io.ByteArrayOutputStream jpeg=new java.io.ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG,92,jpeg);
        if (small!=picture) small.recycle();
        if (picture!=lastSnapshot) picture.recycle();
        byte[] image=jpeg.toByteArray();
        String sentHow=how;
        busy=true;
        busySince=android.os.SystemClock.elapsedRealtime();
        new Thread(()->{
            String failure=null;
            ClaudeVision.Result result=null;
            String fixNotes="";
            try {
                String apiKey=key.read();
                if (apiKey==null) throw new java.io.IOException("尚未設定 Anthropic 金鑰");
                result=ClaudeVision.read(apiKey,first,image);
                boolean usable=ItemText.looksLikeItem(result.text);
                if (!usable && key.fallback() && first.equals(ClaudeKey.HAIKU)) {
                    ClaudeVision.Result cheap=result;
                    ui.post(()->{
                        reader.showAiStatus("Haiku 沒讀出物品，改用 Sonnet 再讀一次…");
                        petSay("再看仔細一點","Haiku 沒讀出物品，改用 Sonnet…",0);
                    });
                    result=ClaudeVision.read(apiKey,ClaudeKey.SONNET,image);
                    result=new ClaudeVision.Result(result.text,result.model,result.inputTokens+cheap.inputTokens,
                        result.outputTokens+cheap.outputTokens,result.millis+cheap.millis);
                }
                if (ItemText.looksLikeItem(result.text)) {
                    StringBuilder notes=new StringBuilder();
                    String corrected=ClaudeVision.correctAll(result.text,gemNames(),catalog(),fingerprints(),notes);
                    result=new ClaudeVision.Result(corrected,result.model,result.inputTokens,result.outputTokens,result.millis);
                    fixNotes=notes.toString().trim();
                }
                if (!ItemText.looksLikeItem(result.text)) failure=result.text.startsWith(ClaudeVision.NO_ITEM)
                    ?"AI 在畫面上找不到物品說明框。請先讓物品說明顯示出來再按。"
                    :"AI 讀出的內容不像物品文字，請再按一次「查」。";
            } catch (Exception error) {
                failure=error instanceof java.io.IOException?error.getMessage():"AI 讀圖失敗："+error.getClass().getSimpleName();
            }
            ClaudeVision.Result done=result;
            String message=failure;
            Diagnostics.record(this,DiagnosticLog.Category.AI,message==null,done==null?0:done.millis,
                DiagnosticLog.Code.NETWORK,done==null?0:done.outputTokens>0?1:0);
            String notes=fixNotes;
            boolean nothingThere=done!=null && done.text.startsWith(ClaudeVision.NO_ITEM);
            ui.post(()->{
                busy=false;
                if (destroying) return;
                // a wrong crop (or a framed area without a tooltip): let the player frame it on the same screenshot
                if (nothingThere && lastSnapshot!=null) {askToFrame("AI 在送出的範圍裡沒看到說明框");return;}
                if (message!=null) {captureFailed(message);return;}
                String model=done.model.equals(ClaudeKey.SONNET)?"Sonnet":"Haiku";
                ItemText.offer(done.text,String.format(java.util.Locale.ROOT,"AI 看圖（%s · %s · %.1f 秒 · 約 NT$%.3f）%s",
                    model,sentHow,done.millis/1000.0,ClaudeVision.costTwd(done),notes.isEmpty()?"":" · "+notes));
            });
        },"poe-claude-vision").start();
    }

    // ---------------------------------------------------------------- 倉庫估價

    private boolean stashNext;

    /** Pet menu / panel 「倉庫估價」: one screenshot of the open stash tab, only when asked. */
    void stashQuick() {
        if (destroying || reader==null) return;
        ClaudeKey key=new ClaudeKey(this);
        if (!key.configured()) {
            if (!expanded) expand(true);
            reader.showAiStatus("倉庫估價要用 AI 看圖：先到主畫面「AI 設定」貼上 Anthropic 金鑰。");
            return;
        }
        if (busy) {petSay("等我一下","上一次還在處理中…",3000);return;}
        if (!CaptureOptions.projection(this) && !ScreenshotService.available()) {
            if (!expanded) expand(true);
            reader.showAiStatus("無障礙截圖未開啟：手機設定 → 無障礙 →「流亡查閱器單張截圖」打開後再試。");
            return;
        }
        if (expanded) expand(false);
        stashNext=true;
        if (petShowing()) petView.setPose(PetView.Pose.THINK,0);
        busySince=android.os.SystemClock.elapsedRealtime();
        // Give the panel a moment to collapse so the stash is visible in the screenshot.
        ui.postDelayed(()->{if (!destroying) takeSnapshot();},250);
    }

    private void stashSnapshot(Bitmap frame) {
        byte[] image=jpeg(frame);
        frame.recycle();
        ClaudeKey key=new ClaudeKey(this);
        String model=key.model();
        if (petShowing()) petSay("我數數看…","AI 看倉庫中（"+(model.equals(ClaudeKey.SONNET)?"Sonnet":"Haiku")+"）",0);
        busy=true;
        new Thread(()->{
            String failure=null;
            ClaudeVision.Result result=null;
            try {
                String apiKey=key.read();
                if (apiKey==null) throw new java.io.IOException("尚未設定 Anthropic 金鑰");
                result=ClaudeVision.readWith(apiKey,model,image,StashAppraiser.PROMPT,4096);
            } catch (Exception error) {
                failure=error instanceof java.io.IOException?error.getMessage():"AI 讀圖失敗："+error.getClass().getSimpleName();
            }
            ClaudeVision.Result done=result;
            String message=failure;
            ui.post(()->{
                busy=false;
                if (destroying) return;
                if (petView!=null) petView.setPose(PetView.Pose.IDLE,0);
                if (petBubble!=null) petBubble.hide();
                if (!expanded) expand(true);
                if (message!=null) {reader.showAiStatus("倉庫估價失敗："+message);return;}
                reader.showStash(StashAppraiser.parse(done.text),String.format(java.util.Locale.ROOT,"AI 看圖（%s · %.1f 秒 · 約 NT$%.3f）",
                    done.model.equals(ClaudeKey.SONNET)?"Sonnet":"Haiku",done.millis/1000.0,ClaudeVision.costTwd(done)));
            });
        },"poe-stash-vision").start();
    }

    // ---------------------------------------------------------------- 倉庫逐格價格（本機辨識，只在使用者按下時截一張）

    private boolean stashGridNext;
    private StashFlow stashGrid;

    void stashGridQuick() {
        if (destroying || reader==null) return;
        if (busy) {petSay("等我一下","上一次還在處理中…",3000);return;}
        if (!CaptureOptions.projection(this) && !ScreenshotService.available()) {
            if (!expanded) expand(true);
            reader.showCaptureStatus("無障礙截圖未開啟：手機設定 → 無障礙 →「流亡查閱器單張截圖」打開後再試。");
            return;
        }
        if (expanded) expand(false);
        stashGridNext=true;
        if (stashGrid!=null) stashGrid.hideForCapture();
        if (petShowing()) petView.setPose(PetView.Pose.THINK,0);
        busySince=android.os.SystemClock.elapsedRealtime();
        ui.postDelayed(()->{if (!destroying) takeSnapshot();},250);
    }

    private void stashGridSnapshot(Bitmap frame) {
        if (stashGrid==null) {
            if (ocr==null) ocr=new FrameOcr(root);
            WindowManager.LayoutParams window=fullscreenWindow("倉庫逐格價格");
            stashGrid=new StashFlow(this,root,manager,window,ui,ocr,new StashFlow.Host() {
                @Override public void show(View panel) {
                    if (destroying) return;
                    if (!expanded) expand(true);
                    reader.showPanel(panel);
                }
                @Override public void failed(String message) {
                    if (destroying) return;
                    if (!expanded) expand(true);
                    reader.showCaptureStatus(message);
                }
                @Override public void rescan() {stashGridQuick();}
            });
        }
        if (petShowing()) petSay("我數數看…","本機辨識倉庫格子中",0);
        busy=true;
        stashGrid.run(frame,()->{
            busy=false;
            if (destroying) return;
            if (petView!=null) petView.setPose(PetView.Pose.IDLE,0);
            if (petBubble!=null) petBubble.hide();
        });
    }

    /** Screenshot → JPEG at the API's own long-edge limit. */
    private static byte[] jpeg(Bitmap frame) {
        float scale=Math.min(1f,1568f/Math.max(frame.getWidth(),frame.getHeight()));
        Bitmap small=Bitmap.createScaledBitmap(frame,Math.max(8,Math.round(frame.getWidth()*scale)),
            Math.max(8,Math.round(frame.getHeight()*scale)),true);
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG,92,out);
        if (small!=frame) small.recycle();
        return out.toByteArray();
    }

    private void acceptSnapshot(Bitmap frame) {
        busy=false;
        if (lastSnapshot!=null) lastSnapshot.recycle();
        lastSnapshot=frame;
        snapshotRegion=null;
        cachedRegion=null;
        cachedRecognition=null;
        captureMillis=android.os.SystemClock.elapsedRealtime()-captureStarted;
        reader.snapshotAvailable(frame.getWidth(),frame.getHeight());
        showSnapshot();
    }

    private void showSnapshot() {showSnapshot(null);}

    private void showSnapshot(String hint) {
        if (lastSnapshot==null || preview!=null || busy) return;
        ClaudeKey key=new ClaudeKey(this);
        java.util.function.Consumer<Rect> vision=key.configured() && key.enabled()?region->{
            hideSnapshot();
            snapshotRegion=new Rect(region);
            aiCrop(region,"手動框選");
        }:null;
        SnapshotOverlay viewer=new SnapshotOverlay(root.getContext(),lastSnapshot,snapshotRegion,
            this::hideSnapshot,this::stopSharing,this::readSnapshot,vision);
        if (hint!=null) viewer.hint(hint);
        try {
            root.setVisibility(View.INVISIBLE);
            manager.addView(viewer,fullscreenWindow("擷取畫面預覽"));
            OverlayCurtain.added(viewer);
            preview=viewer;
            if (!captureActive()) viewer.hideShareControl();
        } catch (RuntimeException error) {
            root.setVisibility(View.VISIBLE);
            reader.showCaptureStatus("Android 未能顯示截圖預覽（"+error.getClass().getSimpleName()+"）。");
        }
    }

    private void hideSnapshot() {
        if (preview!=null) {
            if (preview.isAttachedToWindow()) manager.removeViewImmediate(preview);
            OverlayCurtain.removed(preview);
            preview=null;
        }
        if (root!=null) root.setVisibility(View.VISIBLE);
    }

    private void readSnapshot(Rect region) {
        Bitmap frame=lastSnapshot;
        if (frame==null || busy) return;
        String language=CaptureOptions.language(this)+":"+CaptureOptions.paddle(this);
        if (cachedRecognition!=null && region.equals(cachedRegion) && language.equals(cachedLanguage)) {
            hideSnapshot();
            reader.showRecognized(cachedRecognition,"重用同張圖與框選，未重跑 OCR。");
            return;
        }
        long cropStarted=android.os.SystemClock.elapsedRealtime();
        snapshotRegion=new Rect(region);
        Bitmap crop=Bitmap.createBitmap(frame,region.left,region.top,region.width(),region.height());
        if (crop==frame) crop=frame.copy(Bitmap.Config.ARGB_8888,false);
        if (crop==null) {reader.showCaptureStatus("無法複製框選範圍。");return;}
        hideSnapshot();
        recognize(crop,android.os.SystemClock.elapsedRealtime()-cropStarted,new Rect(region),language);
    }

    private void recognize(Bitmap crop,long cropped,Rect cacheRegion,String language) {
        busy=true;
        reader.showCaptureStatus("已擷取範圍，正在本機辨識文字…");
        if (ocr==null) ocr=new FrameOcr(root);
        long ocrStart=android.os.SystemClock.elapsedRealtime();
        ocr.read(crop,(lines,failure)->{
            Diagnostics.record(this,DiagnosticLog.Category.OCR,failure==null,android.os.SystemClock.elapsedRealtime()-ocrStart,
                DiagnosticLog.Code.UNKNOWN,lines==null?0:1);
            busy=false;
            if (failure!=null) captureFailed(failure);
            else {
                if (cacheRegion!=null) {
                    cachedRecognition=lines;
                    cachedRegion=cacheRegion;
                    cachedLanguage=language;
                }
                reader.showRecognized(lines,"取圖 "+captureMillis+" ms · 獨立裁切 "+cropped+" ms");
            }
        });
    }

    private void stopSharing() {
        if (capture==null) return;
        capture.close();
        projectionEnded();
    }

    private void captureFailed(String reason) {
        busy=false;
        stashNext=false;
        stashGridNext=false;
        openCurtain();
        root.setVisibility(View.VISIBLE);
        reader.showCaptureStatus(reason==null?"Android 沒有回傳可用畫面。":reason);
        if (petShowing()) {
            petView.setPose(PetView.Pose.ERROR,0);
            petSay("沒查到",reason==null?"Android 沒有回傳可用畫面。":reason,8000);
        }
    }

    private void projectionEnded() {
        if (destroying) return;
        capture=null;
        previousRegion=null;
        unavailable="Android 畫面擷取工作階段已結束。需要在進遊戲前重新授權。";
        try {foreground(false);}
        catch (RuntimeException ignored) {
            getSystemService(NotificationManager.class).notify(NOTICE,createNotification(false));
        }
        if (preview!=null) preview.sharingEnded();
        else {
            hideSelection();
            if (!busy) reader.showCaptureStatus(lastSnapshot==null?unavailable:"分享已結束。仍可回看截圖並框選。");
        }
    }

    private boolean acceptsFocus() {
        return OverlayInputPolicy.focus(expanded,typing||clipboardFocus,macroHidden,root==null || root.isShown());
    }

    private boolean clipboardFocus;
    private int clipboardEpoch;

    /**
     * 貼上鍵：Android 10 以後只有取得輸入焦點的 App 能讀剪貼簿，浮窗平常不可聚焦（不搶遊戲／瀏覽器的鍵盤），
     * 所以在 Chrome 上按貼上會讀到空的。這裡讓浮窗短暫可聚焦、等系統真的把視窗焦點給它（最多 600 ms）再讀，
     * 讀完馬上交還（不是正在打字就恢復不可聚焦）。沒有可聚焦的輸入框，所以不會叫出鍵盤；也不跳離 GFN。
     */
    private void readWithFocus(Runnable read) {
        if (root==null || !root.isAttachedToWindow()) {read.run();return;}
        int epoch=++clipboardEpoch;
        boolean had=root.hasWindowFocus();
        long started=android.os.SystemClock.elapsedRealtime();
        clipboardFocus=true;
        if (!had) updateWindow();
        whenWindowFocused(600,focused->{
            Diagnostics.technical("貼上焦點：原本 "+had+" → "+focused+"（"+(android.os.SystemClock.elapsedRealtime()-started)
                +" ms）· 展開 "+expanded+" · 打字中 "+typing+" · 浮窗 "+layout.width+"×"+layout.height+" @"+layout.x+","+layout.y);
            try {read.run();}
            finally {
                if (epoch==clipboardEpoch) {
                    clipboardFocus=false;
                    if (!had) updateWindow();
                }
            }
        });
    }

    /** Runs {@code then} (main thread, once) as soon as the overlay window has focus, or after {@code timeoutMs} with false. */
    private void whenWindowFocused(int timeoutMs,java.util.function.Consumer<Boolean> then) {
        if (root.hasWindowFocus()) {then.accept(true);return;}
        android.view.ViewTreeObserver.OnWindowFocusChangeListener[] watch=new android.view.ViewTreeObserver.OnWindowFocusChangeListener[1];
        boolean[] done={false};
        java.util.function.Consumer<Boolean> once=focused->{
            if (done[0]) return;
            done[0]=true;
            if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnWindowFocusChangeListener(watch[0]);
            then.accept(focused);
        };
        watch[0]=hasFocus->{if (hasFocus) root.post(()->once.accept(true));};
        root.getViewTreeObserver().addOnWindowFocusChangeListener(watch[0]);
        root.postDelayed(()->once.accept(root.hasWindowFocus()),timeoutMs);
    }

    /**
     * 桌寵（收合）時，視窗四周透明邊（精靈圖畫框比角色大）可以超出螢幕，讓看得到的角色本體貼到邊；角色本體不會出界，
     * 所以一定拉得回來。{left, top, right, bottom} px；面板或沒有精靈圖時全是 0。
     */
    private int[] petSlack() {
        if (!petMode || expanded || petView==null || petBox==null || petView.getWidth()<=0 || layout==null) return new int[4];
        android.graphics.RectF body=petView.characterBounds();
        int ox=petBox.getLeft()+petView.getLeft(), oy=petBox.getTop()+petView.getTop();
        return new int[]{
            Math.max(0,ox+Math.round(body.left)), Math.max(0,oy+Math.round(body.top)),
            Math.max(0,layout.width-(ox+Math.round(body.right))), Math.max(0,layout.height-(oy+Math.round(body.bottom)))};
    }

    private int windowFlags() {
        int value=WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (petMode && !expanded) value|=WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;   // see petSlack
        if (!acceptsFocus()) value|=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        if (macroHidden) value|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        return value;
    }

    private void releaseOverlayInput() {
        keyboardEpoch++;
        boolean active=typing;
        if (reader!=null) reader.endInput();
        if (active && root!=null && root.getWindowToken()!=null) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
            layout.y=beforeKeyboardY;
        }
        typing=false;
        imeVisible=false;
    }

    private Rect usableArea() {
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowMetrics metrics=manager.getCurrentWindowMetrics();
            Rect bounds=new Rect(metrics.getBounds());
            android.graphics.Insets insets=metrics.getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            bounds.inset(insets.left,insets.top,insets.right,insets.bottom);
            return bounds;
        }
        android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();
        manager.getDefaultDisplay().getMetrics(metrics);
        return new Rect(0,0,metrics.widthPixels,metrics.heightPixels);
    }

    private void expand(boolean next) {
        cancelPetInteraction();
        if (next) closePetChat();
        boolean reopening=next && !expanded;
        if (!next) releaseOverlayInput();
        if (petMode && next!=expanded && !maximized) {
            // The pet and the panel each keep their own place on screen.
            if (next) {petX=layout.x;petY=layout.y;layout.x=panelX;layout.y=panelY;}
            else {panelX=layout.x;panelY=layout.y;layout.x=petX;layout.y=petY;}
        }
        expanded=next;
        if (reopening && webTyping) {beforeKeyboardY=layout.y;typing=true;}
        if (next && petBubble!=null) petBubble.hide();
        if (!next) {
            if (maximized) {
                maximized=false;
                windowOrientation="";
                restoreGeometry(usableArea());
            }
            // Keep the page: reopening shows it again without loading anything.
        }
        bubble.setVisibility(next||petMode?View.GONE:View.VISIBLE);
        petBox.setVisibility(!next&&petMode?View.VISIBLE:View.GONE);
        if (!next && petMode) petView.setPose(PetView.Pose.HAPPY,1400);
        reader.setVisibility(next?View.VISIBLE:View.GONE);
        updateWindow();
    }

    private android.content.SharedPreferences geometryPrefs() {
        return getSharedPreferences("overlay_geometry",MODE_PRIVATE);
    }

    private void restoreGeometry(Rect screen) {
        String direction=screen.width()>screen.height()?"landscape":"portrait";
        if (direction.equals(windowOrientation)) return;
        windowOrientation=direction;
        var prefs=geometryPrefs();
        preferredWidth=prefs.getInt(direction+".width",0);
        preferredHeight=prefs.getInt(direction+".height",0);
        layout.x=prefs.getInt(direction+".x",Math.max(dp(4),screen.width()-dp(60)));
        layout.y=prefs.getInt(direction+".y",Math.max(dp(4),screen.height()/3));
        panelX=layout.x;panelY=layout.y;
        petX=prefs.getInt(direction+".petx",Math.max(0,screen.width()-dp(90)));
        petY=prefs.getInt(direction+".pety",Math.max(dp(4),screen.height()/3));
        if (petMode && !expanded) {layout.x=petX;layout.y=petY;}
        beforeKeyboardY=layout.y;
        maximized=false;
        reader.setMaximized(false);
    }

    private void saveGeometry() {
        if (maximized || typing || windowOrientation.isEmpty()) return;
        if (petMode && !expanded) {
            petX=layout.x;petY=layout.y;
            geometryPrefs().edit().putInt(windowOrientation+".petx",petX).putInt(windowOrientation+".pety",petY).apply();
            return;
        }
        geometryPrefs().edit().putInt(windowOrientation+".width",preferredWidth)
            .putInt(windowOrientation+".height",preferredHeight)
            .putInt(windowOrientation+".x",layout.x).putInt(windowOrientation+".y",layout.y).apply();
    }

    private void toggleMaximized() {
        if (!expanded) return;
        reader.endInput();
        if (!maximized) {
            saveGeometry();
            maximized=true;
        } else {
            maximized=false;
            windowOrientation="";
            restoreGeometry(usableArea());
        }
        reader.setMaximized(maximized);
        updateWindow();
    }

    private void updateWindow() {
        if(destroying||root==null||layout==null||!root.isAttachedToWindow()) return;
        if(!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        Rect screen=usableArea();
        restoreGeometry(screen);
        layout.flags=windowFlags();
        int availableWidth=Math.max(1,screen.width());
        int availableHeight=Math.max(1,screen.height()-dp(acceptsFocus() && imeVisible?196:0));
        int collapsedWidth=dp(49), collapsedHeight=dp(49);
        if (petMode && !expanded) {
            petBox.measure(View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
            collapsedWidth=petBox.getMeasuredWidth();
            collapsedHeight=petBox.getMeasuredHeight();
        }
        layout.alpha=macroHidden?0f:1f;
        root.setAlpha(macroHidden?0f:petMode && !expanded?PetMath.alpha(petSettings.alphaPercent()):1f);
        layout.width=Math.min(availableWidth,!expanded?collapsedWidth:maximized?availableWidth:
            preferredWidth>0?preferredWidth:defaultWidth(screen));
        layout.height=Math.min(availableHeight,!expanded?collapsedHeight:maximized?availableHeight:
            preferredHeight>0?preferredHeight:reader.overlayHeight()+dp(24));
        if (expanded && maximized) {layout.x=0;layout.y=0;}
        int[] slack=petSlack();
        layout.x=Math.max(-slack[0],Math.min(layout.x,availableWidth-layout.width+slack[2]));
        layout.y=Math.max(-slack[1],Math.min(layout.y,availableHeight-layout.height+slack[3]));
        if(acceptsFocus() && imeVisible) layout.y=Math.min(layout.y,dp(8));
        try { manager.updateViewLayout(root,layout); }
        catch (IllegalArgumentException | SecurityException ignored) { stopSelf(); return; }
        if (petBubble!=null) {
            petBubble.anchor(layout.x,layout.y,layout.width,layout.height,availableWidth,screen.height());
            final int screenWidth=availableWidth, screenHeight=screen.height();
            if (petView!=null) petView.post(()->{   // then hug the visible character (the sprite frame has a lot of empty margin above her head)
                if (petBubble==null || petView==null || !petView.isAttachedToWindow()) return;
                int[] at=new int[2];
                petView.getLocationOnScreen(at);
                android.graphics.RectF body=petView.characterBounds();
                if (body.width()<=0 || body.height()<=0) return;
                petBubble.anchor(at[0]+Math.round(body.left),at[1]+Math.round(body.top),Math.round(body.width()),Math.round(body.height()),screenWidth,screenHeight);
            });
        }
        if ((petQuickMenu!=null || petChat!=null || petFinder!=null) && petView!=null && !followPending) {
            followPending=true;
            petView.postOnAnimation(()->{
                followPending=false;
                if (petView==null) return;
                if (petQuickMenu!=null) petQuickMenu.follow(petView);
                if (petChat!=null) petChat.follow(petView);
                if (petFinder!=null) petFinder.follow(petView);
            });
        }
    }

    /** Portrait: 325 dp. Landscape (the game): about half the screen, so tables have room. */
    private int defaultWidth(Rect screen) {
        return screen.width()>screen.height()?Math.max(dp(325),Math.min(dp(640),screen.width()*11/20)):dp(325);
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        queueDisplayUpdate();
    }

    // ---------------------------------------------------------------- desk pet

    private boolean petShowing() {return petMode && !expanded && root!=null && petView!=null;}

    private void petSay(String title,String detail,long millis) {
        if (!petShowing() || petBubble==null || !petSettings.bubble() || root.getVisibility()!=View.VISIBLE) return;
        updateWindow();   // the bubble must know where the pet really is (it used to open at the screen's top-left corner)
        petBubble.show(title,detail,millis);
    }

    private LinearLayout buildPet(Context context) {
        LinearLayout box=new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        petView=new PetView(context);
        petTouch=new PetTouch();
        petView.setOnTouchListener(petTouch);
        petView.setOnClickListener(view->onPetClick());
        box.addView(petView,new LinearLayout.LayoutParams(dp(57),dp(68)));
        // a slim "talk to 小克" bar under the pet (tap = type); the old ✎ / 🎙 / ︿ row is gone (the pet itself opens the menu)
        petTools=new LinearLayout(context);
        petTools.setOrientation(LinearLayout.HORIZONTAL);
        petTools.setGravity(Gravity.CENTER_VERTICAL);
        petTools.setPadding(dp(8),0,dp(3),0);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.argb(238,38,27,25));
        bg.setCornerRadius(dp(13));
        bg.setStroke(dp(1),Color.argb(255,0xB7,0x6C,0x44));
        petTools.setBackground(bg);
        TextView hint=new TextView(context);
        hint.setText("跟小克說話…");
        hint.setTextColor(Color.argb(210,255,226,205));
        hint.setSingleLine(true);
        hint.setGravity(Gravity.CENTER_VERTICAL);
        hint.setContentDescription("打字（搜尋／問）");
        hint.setOnClickListener(view->{expand(true);reader.startTyping();});
        petTools.addView(hint,new LinearLayout.LayoutParams(0,-1,1f));
        TextView send=petTool("›","送出（打字）",()->{expand(true);reader.startTyping();});
        send.setTextColor(Color.WHITE);
        android.graphics.drawable.GradientDrawable sendBg=new android.graphics.drawable.GradientDrawable();
        sendBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        sendBg.setColor(Color.argb(255,0xD9,0x77,0x57));
        send.setBackground(sendBg);
        petTools.addView(send,new LinearLayout.LayoutParams(dp(20),dp(20)));
        LinearLayout.LayoutParams tools=new LinearLayout.LayoutParams(dp(96),dp(22));
        tools.topMargin=dp(1);
        box.addView(petTools,tools);
        return box;
    }

    private LinearLayout.LayoutParams petBarParams(int toolDp,int size) {
        int width=Math.max(88,Math.min(150,PetMath.characterWidthDp(size)+34));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(dp(width),dp(toolDp+2));
        params.topMargin=dp(1);
        return params;
    }

    private TextView petTool(String symbol,String description,Runnable run) {
        TextView tool=new TextView(petBox==null?root.getContext():petBox.getContext());
        tool.setText(symbol);
        tool.setGravity(Gravity.CENTER);
        tool.setTextColor(PetView.ORANGE);
        tool.setContentDescription(description);
        tool.setOnClickListener(view->run.run());
        return tool;
    }

    /** Settings changed (or first start): size, opacity, toolbar, look, pet on/off. */
    private void applyPetSettings() {
        PetCompanion.wake();   // chat / reminder settings may have changed while it was idle
        if (root==null || petView==null) return;
        boolean next=petSettings.enabled();
        if (!expanded && next!=petMode) {
            if (next) {panelX=layout.x;panelY=layout.y;layout.x=petX;layout.y=petY;}
            else {petX=layout.x;petY=layout.y;layout.x=panelX;layout.y=panelY;}
        }
        petMode=next;
        int size=petSettings.size();
        int tool=PetMath.toolDp(size);
        // slim bar: height follows the pet's tool size, width a bit wider than the pet
        petTools.setLayoutParams(petBarParams(Math.max(18,tool),size));
        ((TextView)petTools.getChildAt(0)).setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,dp(tool)*0.5f);
        TextView sendButton=(TextView)petTools.getChildAt(1);
        sendButton.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,dp(tool)*0.7f);
        sendButton.setLayoutParams(new LinearLayout.LayoutParams(dp(tool)-dp(2),dp(tool)-dp(2)));
        petTools.setVisibility(View.GONE);   // replaced by the tap-to-show chat pill (PetChatPill)
        petView.setMaid(petSettings.maid());
        petView.configureRotation(petSettings.autoMotion(),petSettings.motionSeconds());
        if (!petMode) closePetQuickMenu();
        loadCustomPet();
        if (!petMode && petBubble!=null) petBubble.hide();
        bubble.setVisibility(!expanded&&!petMode?View.VISIBLE:View.GONE);
        petBox.setVisibility(!expanded&&petMode?View.VISIBLE:View.GONE);
        if (macro!=null) {
            if (petMode) macro.hide();
            else try {macro.show();} catch (RuntimeException error) {Log.w(TAG,"Macro button unavailable",error);}
        }
        updateWindow();
    }

    /** The user's own picture: PNG, or animated GIF / WebP (Android 9+). Decoded off the UI thread. */
    private void loadCustomPet() {
        if (!petSettings.useCustom()) {petView.setCustom(null);ensureSprite();sizePet();return;}
        java.io.File file=petSettings.customFile();
        int limit=dp(PetMath.characterDp(PetMath.LARGE))*2;
        new Thread(()->{
            android.graphics.drawable.Drawable picture=null;
            try {picture=PetView.decode(this,file,limit);}
            catch (Exception | OutOfMemoryError error) {Log.w(TAG,"Custom pet image unreadable",error);}
            android.graphics.drawable.Drawable done=picture;
            ui.post(()->{
                if (destroying || petView==null || !petSettings.useCustom()) return;
                petView.setCustom(done);
                if (done==null) ensureSprite();
                sizePet();
                if (done==null) petSay("圖片讀不到","改用所選角色",4000);
            });
        },"poe-pet-image").start();
    }

    private boolean petGreeted;

    /** Select the installed character and keep the existing Canvas fallback. */
    private void ensureSprite() {
        PetSprite selected=PetSprite.open(this,petSettings.claudePack(),petSettings.motionAudio(),
            ()->{if (petView!=null) petView.postInvalidate();});
        petView.setSprite(selected);
        if (selected!=null && !petGreeted) {petGreeted=true;petView.setPose(PetView.Pose.WAVE,0);}
    }

    /** Size each character to its original canvas aspect ratio. */
    private void sizePet() {
        int size=petSettings.size();
        int[] picture=petView.customSize();
        int displayHeight=PetMath.spriteDp(size);
        int[] dps=petView.spriteActive()?new int[]{Math.round(displayHeight*picture[0]/(float)picture[1]),displayHeight}:picture[0]>0?PetMath.customSizeDp(size,picture[0],picture[1])
            :new int[]{PetMath.characterWidthDp(size),PetMath.characterDp(size)};
        petView.setLayoutParams(new LinearLayout.LayoutParams(dp(dps[0]),dp(dps[1])));
        updateWindow();
    }

    /** 關閉桌寵 = end the floating service, exactly like the notification's 關閉浮窗. */
    private void closeEverything() {
        closePetChat();
        closePetFinder();
        if (macro!=null) macro.dismiss();
        TapMacro.removeAll();
        stopSelf();
        new Handler(Looper.getMainLooper()).postDelayed(()->{
            if (TapMacro.anyLeft()) android.os.Process.killProcess(android.os.Process.myPid());
        },400);
    }

    private PetQuickMenu petQuickMenu;

    private PetChatPill petChat, petFinder;
    private boolean followPending;

    /**
     * Normally only the pet is shown. Tap her: the ring menu and the small chat pill pop in together (~0.2 s) and both stay
     * when other places are tapped; tap the pet again to put them away.
     */
    private void onPetClick() {
        if (petFinder!=null) {closePetFinder();return;}
        if (petQuickMenu!=null || petChat!=null) {closePetQuickMenu();closePetChat();return;}
        if (petView.playingClip() || busy) return;
        if (petBubble!=null) petBubble.hide();
        petView.playTap(null);   // a visible reaction to the tap
        openPetQuickMenu();
        if (petQuickMenu!=null) openPetChat();
    }

    private void openPetChat() {
        if (petChat!=null || petView==null || !petShowing() || destroying) return;
        PetChatPill pill=new PetChatPill(root.getContext(),manager,text->{
            closePetChat();
        closePetFinder();
            expand(true);
            reader.submitTyped(text);
        });
        if (pill.show(petView,usableArea())) petChat=pill; else pill.close();
    }

    /** 買裝: the ring and the small chat pill go away; a 「幫我找」 box opens above the head. Typed + sent → the answer (recognised → trade search). */
    private void openPetFinder() {
        closePetChat();
        closePetFinder();
        if (petFinder!=null || petView==null || !petShowing() || destroying) return;
        PetChatPill pill=new PetChatPill(root.getContext(),manager,text->{
            closePetFinder();
            expand(true);
            reader.finderAuto(text);
        },true);
        if (pill.show(petView,usableArea())) petFinder=pill; else pill.close();
    }

    private void closePetFinder() {
        if (petFinder==null) return;
        PetChatPill pill=petFinder;
        petFinder=null;
        pill.close();
    }

    private void closePetChat() {
        if (petChat==null) return;
        PetChatPill pill=petChat;
        petChat=null;
        pill.close();
    }

    private void openPetQuickMenu() {
        if (!petShowing() || !petView.isShown() || destroying || busy || macroHidden
            || petQuickMenu!=null || (petDialogs!=null && petDialogs.showing())) return;
        PetQuickMenu menu=new PetQuickMenu(root.getContext(),manager,this::selectPetAction,this::closePetQuickMenu,petTouch);
        if (menu.show(petView,usableArea())) {
            petQuickMenu=menu;
            petView.setMenuOpen(true);
        } else {
            menu.close();
            petSay("選單暫時無法顯示","可再點一次試試",2500);
        }
    }

    private void closePetQuickMenu() {
        if (petQuickMenu==null) return;
        PetQuickMenu menu=petQuickMenu;
        petQuickMenu=null;
        menu.close();
        if (petView!=null) petView.setMenuOpen(false);
    }

    private void cancelPetInteraction() {cancelPetInteraction(true);}

    /** keepMenu: while the pet is being dragged the ring (and chat pill) stay and follow it. */
    private void cancelPetInteraction(boolean keepMenuClosed) {
        if (keepMenuClosed) closePetQuickMenu();
        if (petDialogs!=null) petDialogs.close();
        if (petTouch!=null) petTouch.cancelLongPress();
        if (petView!=null) petView.cancelClip();
    }

    /** 圈圈「動作」：短按＝切到下一個已安裝的動作並在桌寵本體播放；長按＝小選單指定動作。圈圈不關、不開 App。 */
    private boolean petMotionCommand(String command) {
        if (!"motions".equals(command) && !"motions-menu".equals(command)) return false;
        if (petView==null || petDialogs==null) return true;
        if ("motions".equals(command)) {
            String name=petView.playNextMotion();
            if (name==null) {closePetQuickMenu();showPetNotice("動作","還沒有可播放的動作。到 設定→桌寵設定→動作預覽 先下載。",3500);}
            else {
                petView.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);   // a tap you can feel even before the first frame shows
                Diagnostics.technical("動作短按：播放「"+name+"」");
            }
            return true;
        }
        java.util.List<String[]> list=petView.manualMotions();
        if (list.isEmpty()) {closePetQuickMenu();showPetNotice("動作","還沒有可播放的動作。到 設定→桌寵設定→動作預覽 先下載。",3500);return true;}
        String[] names=new String[list.size()];
        for (int i=0;i<names.length;i++) names[i]=list.get(i)[1];
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(root.getContext()).setTitle("選擇動作")
            .setItems(names,(d,which)->{closePetQuickMenu();petView.playMotion(list.get(which)[0]);})
            .setNegativeButton("取消",null).create();
        petDialogs.show(dialog,false,null);
        return true;
    }

    private void showPetNotice(String title,String detail,long millis) {
        if (petBubble!=null) {updateWindow();petBubble.show(title,detail,millis);}
    }

    private void selectPetAction(String command) {
        if (petMotionCommand(command)) return;
        closePetQuickMenu();
        closePetChat();   // the small chat pill goes away with the ring, whatever was pressed (settings, 套用…)
        switch (command) {
            case "reader": expand(true);reader.openChronicle();break;
            case "price": expand(true);reader.priceByScreenshot();break;
            case "buy": openPetFinder();break;
            case "income": expand(true);reader.openIncome();break;   // no longer in the ring (kept reachable)
            case "build": expand(true);reader.openCharacter();break;   // back to the build from earlier in this session, if any
            case "reminders": openPetSettings("reminders");break;
            case "motions": openPetSettings("motions");break;
            case "settings": startActivity(new Intent(this,SettingsHubActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));break;
            case "exit": closeEverything();break;
            default: break;
        }
    }

    private void openPetSettings(String section) {
        if (petDialogs==null || macroHidden || !petShowing()) return;
        if ("reminders".equals(section)) new PetReminderManager(root.getContext(),petSettings,petDialogs).show();
        else if ("motions".equals(section)) PetMotionPreview.show(root.getContext(),petSettings.claudePack(),petSettings.motionAudio(),petDialogs);
        else petDialogs.settings(petSettings,this::applyPetSettings);
    }

    /** Long press = advanced menu. Drag never opens the quick menu. */
    private final class PetTouch implements View.OnTouchListener {
        private float startX,startY;
        private int fromX,fromY;
        private boolean moved,longPressed;

        void cancelLongPress() {ui.removeCallbacks(longPress);}

        private final Runnable longPress=()->{
            if (!petShowing() || !petView.isShown() || macroHidden || busy) return;
            longPressed=true;
            cancelPetInteraction();
            if (petView!=null) {
                petView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                TapMacro.advancedMenu(root.getContext(),petView);
            }
        };
        @Override public boolean onTouch(View view,MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    cancelLongPress();
                    petView.poke();
                    startX=event.getRawX();startY=event.getRawY();
                    fromX=layout.x;fromY=layout.y;moved=false;longPressed=false;
                    ui.postDelayed(longPress,ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (longPressed) return true;
                    float dx=event.getRawX()-startX, dy=event.getRawY()-startY;
                    if (!moved && Math.hypot(dx,dy)>ViewConfiguration.get(view.getContext()).getScaledTouchSlop()) {
                        moved=true;
                        cancelPetInteraction(false);
                        ui.removeCallbacks(longPress);
                        petView.setPose(PetView.Pose.DRAG,0);
                    }
                    if (moved && !longPressed) {
                        layout.x=fromX+Math.round(dx);
                        layout.y=fromY+Math.round(dy);
                        updateWindow();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    ui.removeCallbacks(longPress);
                    if (longPressed) return true;
                    if (moved) {
                        petView.setPose(PetView.Pose.LAND,0);
                        // stays where it was dropped (no snapping to the screen edge)
                        updateWindow();
                        saveGeometry();
                    } else {
                        view.performClick();
                    }
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_CANCEL:
                    cancelLongPress();
                    longPressed=true;
                    if (moved) petView.setPose(PetView.Pose.LAND,0);
                    return true;
                default:
                    return false;
            }
        }
    }

    private final class Drag implements View.OnTouchListener {
        private float startX,startY;
        private int fromX,fromY;
        private boolean moved;
        @Override public boolean onTouch(View view,MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startX=event.getRawX();startY=event.getRawY();
                    fromX=layout.x;fromY=layout.y;moved=false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx=event.getRawX()-startX, dy=event.getRawY()-startY;
                    if(Math.hypot(dx,dy)>ViewConfiguration.get(view.getContext()).getScaledTouchSlop()) moved=true;
                    if(moved && !maximized) {
                        layout.x=fromX+Math.round(dx);
                        layout.y=fromY+Math.round(dy);
                        updateWindow();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if(!moved) view.performClick();
                    else saveGeometry();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return false;
            }
        }
    }

    private final class Resize implements View.OnTouchListener {
        private float x,y;
        private int width,height;
        private String direction;
        @Override public boolean onTouch(View view,MotionEvent event) {
            if (!expanded || maximized || typing) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x=event.getRawX();y=event.getRawY();width=layout.width;height=layout.height;
                    direction=windowOrientation;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!windowOrientation.equals(direction)) return true;
                    Rect screen=usableArea();
                    preferredWidth=boundedSize(width+Math.round(event.getRawX()-x),dp(260),screen.width()-layout.x);
                    preferredHeight=boundedSize(height+Math.round(event.getRawY()-y),dp(120),screen.height()-layout.y);
                    updateWindow();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (windowOrientation.equals(direction)) saveGeometry();
                    return true;
                default: return true;
            }
        }
    }

    static int boundedSize(int requested,int minimum,int available) {
        return Math.max(1,Math.min(available,Math.max(minimum,requested)));
    }

    private PetCompanion companion;

    /** Screen off: the pet stops animating (nothing to see), back on: it continues. */
    private boolean screenOff;
    private final android.content.BroadcastReceiver screenReceiver=new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            screenOff=Intent.ACTION_SCREEN_OFF.equals(intent.getAction());
            if (petView!=null) petView.setPaused(screenOff || macroHidden);
        }
    };
    private boolean screenWatched;

    private void watchScreen() {
        if (screenWatched) return;
        android.content.IntentFilter filter=new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        try {
            if (Build.VERSION.SDK_INT>=33) registerReceiver(screenReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenReceiver,filter);
            screenWatched=true;
        } catch (RuntimeException ignored) {}
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level>=TRIM_MEMORY_RUNNING_LOW && petView!=null) petView.trimCaches();
    }

    @Override public void onDestroy() {
        destroying=true;
        if (screenWatched) {try {unregisterReceiver(screenReceiver);} catch (RuntimeException ignored) {} screenWatched=false;}
        closePetChat();
        closePetFinder();
        cancelPetInteraction();
        releaseOverlayInput();
        if (companion!=null) companion.stop();
        running=false;
        ItemText.unlisten(itemListener);
        if (macro!=null) macro.dismiss();
        TapMacro.removeAll();
        ui.removeCallbacksAndMessages(null);
        if (displays!=null) displays.unregisterDisplayListener(displayListener);
        hideSelection();
        hideSnapshot();
        if (petBubble!=null) petBubble.hide();
        if (petView!=null) {petView.setCustom(null);petView.setSprite(null);}
        if (lastSnapshot!=null) {lastSnapshot.recycle();lastSnapshot=null;}
        if (capture!=null) capture.close();
        if (stashGrid!=null) stashGrid.dispose();
        if (ocr!=null) ocr.close();
        if(reader!=null) reader.dispose();
        if(root!=null&&root.isAttachedToWindow()) manager.removeViewImmediate(root);
        root=null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
