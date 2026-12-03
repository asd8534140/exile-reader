package tw.poepocket.quickprice;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * 浮動視窗服務：平常只顯示一顆小圓鈕「查」，點一下展開查價面板，按「縮小」收回。
 */
public final class OverlayService extends Service implements QueryPanel.Host {
    static final String STOP = "stop";

    private WindowManager windows;
    private TextView bubble;
    private WindowManager.LayoutParams bubbleParams;
    private QueryPanel panel;
    private WindowManager.LayoutParams panelParams;
    private boolean panelShown;

    static void start(Context context) {
        Intent i = new Intent(context, OverlayService.class);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i); else context.startService(i);
    }

    static void stop(Context context) {
        context.startService(new Intent(context, OverlayService.class).setAction(STOP));
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startInForeground();
        if (intent != null && STOP.equals(intent.getAction())) { close(); return START_NOT_STICKY; }
        if (bubble == null) showBubble();
        return START_NOT_STICKY;
    }

    private void startInForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("overlay", "浮動查價視窗", NotificationManager.IMPORTANCE_MIN));
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, OverlayService.class).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "overlay")
            .setSmallIcon(R.drawable.ic_bubble)
            .setContentTitle("流亡查價浮動視窗開啟中")
            .setContentText("點這裡關閉")
            .setContentIntent(stop)
            .setOngoing(true)
            .build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
    }

    private static int overlayType() {
        return WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
    }

    private void showBubble() {
        windows = getSystemService(WindowManager.class);
        bubble = new TextView(this);
        bubble.setText("查");
        bubble.setTextSize(20);
        bubble.setTextColor(0xFFFFFFFF);
        bubble.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable();
        circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        circle.setColor(0xDD4084DC);
        bubble.setBackground(circle);
        int size = Ui.dp(this, 52);
        bubbleParams = new WindowManager.LayoutParams(size, size, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = Ui.dp(this, 8);
        bubbleParams.y = Ui.dp(this, 160);
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY; int startX, startY; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX(); downY = e.getRawY();
                        startX = bubbleParams.x; startY = bubbleParams.y; moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(e.getRawX() - downX), dy = Math.round(e.getRawY() - downY);
                        if (Math.abs(dx) + Math.abs(dy) > Ui.dp(OverlayService.this, 8)) moved = true;
                        bubbleParams.x = startX + dx; bubbleParams.y = startY + dy;
                        windows.updateViewLayout(bubble, bubbleParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) expand();
                        return true;
                    default:
                        return false;
                }
            }
        });
        windows.addView(bubble, bubbleParams);
    }

    /** 展開查價面板（面板會保留，縮小再打開時上一次的輸入與結果都還在）。 */
    private void expand() {
        if (panel == null) {
            panel = new QueryPanel(this, this);
            int w = getResources().getDisplayMetrics().widthPixels;
            int h = getResources().getDisplayMetrics().heightPixels;
            panelParams = new WindowManager.LayoutParams(Math.min(w - Ui.dp(this, 16), Ui.dp(this, 560)),
                Math.round(Math.min(w, h) > Ui.dp(this, 500) ? h * 0.7f : h * 0.85f), overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
            panelParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            panelParams.y = Ui.dp(this, 24);
            panelParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        }
        if (!panelShown) { windows.addView(panel, panelParams); panelShown = true; }
        bubble.setVisibility(View.GONE);
    }

    @Override public void minimize() {
        // 整個面板從畫面移除（內容保留在記憶體），才不會擋到遊戲的點擊。
        if (panel != null && panelShown) { windows.removeView(panel); panelShown = false; }
        if (bubble != null) bubble.setVisibility(View.VISIBLE);
    }

    @Override public void moveBy(int dx, int dy) {
        if (panel == null || !panelShown) return;
        panelParams.x += dx;
        panelParams.y += dy;
        windows.updateViewLayout(panel, panelParams);
    }

    @Override public void close() {
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        if (panel != null) { panel.dispose(); if (panelShown) windows.removeView(panel); panel = null; }
        if (bubble != null) { windows.removeView(bubble); bubble = null; }
        super.onDestroy();
    }
}
