package tw.poepocket.reader;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;

public final class ScreenshotService extends AccessibilityService {
    private static ScreenshotService connected;

    static boolean available() {return Build.VERSION.SDK_INT>=30 && connected!=null;}

    static boolean gesturesAvailable() {return connected!=null;}

    /** One short tap at screen coordinates (only on the user's 「查」 press or while recording). */
    static void tap(int x,int y,java.util.function.Consumer<Boolean> done) {
        ScreenshotService service=connected;
        if (service==null) {if (done!=null) done.accept(false);return;}
        android.graphics.Path path=new android.graphics.Path();
        path.moveTo(Math.max(0,x),Math.max(0,y));
        android.accessibilityservice.GestureDescription gesture=new android.accessibilityservice.GestureDescription.Builder()
            .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path,0,60)).build();
        boolean sent=service.dispatchGesture(gesture,new GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription g) {if (done!=null) done.accept(true);}
            @Override public void onCancelled(android.accessibilityservice.GestureDescription g) {if (done!=null) done.accept(false);}
        },null);
        if (!sent && done!=null) done.accept(false);
    }

    @Override protected void onServiceConnected() {connected=this;}
    @Override public void onDestroy() {if (connected==this) connected=null; super.onDestroy();}
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    static void capture(CaptureSession.Result callback) {
        ScreenshotService service=connected;
        if (Build.VERSION.SDK_INT<30 || service==null) {
            callback.done(null,"無障礙截圖尚未啟用。回首頁的截圖設定啟用服務，或自行選擇備用分享。");
            return;
        }
        try {
            service.takeScreenshot(Display.DEFAULT_DISPLAY,service.getMainExecutor(),new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult result) {
                    Bitmap hardware=null;
                    Bitmap frame=null;
                    try (HardwareBuffer buffer=result.getHardwareBuffer()) {
                        hardware=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                        if (hardware!=null && (long)hardware.getWidth()*hardware.getHeight()<=16_000_000) {
                            frame=hardware.copy(Bitmap.Config.ARGB_8888,false);
                        }
                    } catch (RuntimeException ignored) {
                    } finally {
                        if (hardware!=null) hardware.recycle();
                    }
                    callback.done(frame,frame==null?"Android 未能轉換這張截圖。":null);
                }

                @Override public void onFailure(int code) {
                    String reason;
                    switch (code) {
                        case ERROR_TAKE_SCREENSHOT_SECURE_WINDOW: reason="Android 拒絕擷取受保護的畫面。"; break;
                        case ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT: reason="Android 截圖間隔太短，請稍後重試。"; break;
                        case ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS: reason="Android 未授予無障礙截圖權限。"; break;
                        default: reason="Android 無法單張截圖（代碼 "+code+"）。";
                    }
                    callback.done(null,reason);
                }
            });
        } catch (RuntimeException error) {
            callback.done(null,"Android 無法呼叫無障礙截圖（"+error.getClass().getSimpleName()+"）。");
        }
    }
}
