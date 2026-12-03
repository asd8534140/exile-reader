package tw.poepocket.reader;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

final class CaptureSession implements AutoCloseable {
    interface Result {void done(Bitmap crop,String failure);}

    private final Handler ui=new Handler(Looper.getMainLooper());
    private final HandlerThread receiver=new HandlerThread("poe-capture-images");
    private final Handler imageThread;
    private final int dpi;
    private final Runnable revoked;
    private MediaProjection projection;
    private VirtualDisplay display;
    private Pending pending;
    private int width,height;
    private int reportedWidth,reportedHeight;
    private boolean closed;

    private static final class Pending {
        final ImageReader reader;
        final Rect region;
        final Result result;
        final boolean snapshot;
        volatile boolean aligned;
        boolean closed,failed,finished;

        Pending(ImageReader reader,Rect region,Result result,boolean snapshot,boolean aligned) {
            this.reader=reader;this.region=region;this.result=result;this.snapshot=snapshot;this.aligned=aligned;
        }
    }

    private final MediaProjection.Callback callback=new MediaProjection.Callback() {
        @Override public void onStop() {
            close();
            revoked.run();
        }

        @Override public void onCapturedContentResize(int newWidth,int newHeight) {
            if (closed) return;
            reportedWidth=newWidth;
            reportedHeight=newHeight;
            Pending current=pending;
            if (current!=null && !current.snapshot) {
                current.aligned=width==newWidth && height==newHeight;
                if (current.aligned) imageThread.post(()->consume(current));
            }
        }
    };

    CaptureSession(Context context,Intent grant,Rect screen,Runnable revoked) {
        this.revoked=revoked;
        dpi=context.getResources().getConfiguration().densityDpi;
        receiver.start();
        imageThread=new Handler(receiver.getLooper());
        try {
            MediaProjectionManager manager=context.getSystemService(MediaProjectionManager.class);
            projection=manager.getMediaProjection(Activity.RESULT_OK,grant);
            if (projection==null) throw new IllegalStateException("Projection grant unavailable");
            projection.registerCallback(callback,ui);
            width=screen.width();
            height=screen.height();
            // This display survives between selections. Attach a surface only when the user requests a frame.
            display=projection.createVirtualDisplay("POE overlay selection",width,height,dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,null,null,ui);
            if (display==null) throw new IllegalStateException("Virtual display unavailable");
        } catch (RuntimeException error) {
            close();
            throw error;
        }
    }

    boolean active() {return !closed && display!=null;}

    void screenChanged(Rect screen) {
        if (!active() || (screen.width()==width && screen.height()==height)) return;
        if (pending!=null) finish(pending,null,"擷取時螢幕轉向，請在畫面穩定後再擷取。");
        resize(screen.width(),screen.height());
    }

    private void resize(int w,int h) {
        if (width==w && height==h) return;
        display.resize(w,h,dpi);
        width=w;height=h;
    }

    void capture(Rect region,Rect screen,Result result) {
        if (!active()) {result.done(null,"Android 畫面擷取已中止。");return;}
        if (pending!=null) {result.done(null,"前一個畫面仍在擷取中。");return;}
        int w=screen.width(),h=screen.height();
        if (w<1||h<1||w>4800||h>4800||(long)w*h>16_000_000) {
            result.done(null,"目前螢幕解析度超出可擷取範圍。");
            return;
        }
        boolean snapshot=region==null;
        Rect crop=snapshot?new Rect(0,0,w,h):new Rect(region);
        if (!snapshot) crop.offset(-screen.left,-screen.top);
        if (!crop.intersect(0,0,w,h) || crop.width()<8 || crop.height()<8) {
            result.done(null,"選取範圍太小或超出可擷取畫面。");
            return;
        }
        try {
            resize(w,h);
            ImageReader reader=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2);
            // Snapshot crops use coordinates of the delivered bitmap, even if Android letterboxes it.
            boolean aligned=snapshot || reportedWidth<=0 || (reportedWidth==w && reportedHeight==h);
            Pending job=new Pending(reader,crop,result,snapshot,aligned);
            pending=job;
            reader.setOnImageAvailableListener(source->consume(job),imageThread);
            display.setSurface(reader.getSurface());
            ui.postDelayed(()->{
                if (pending!=job) return;
                boolean invalid;
                synchronized(job) {invalid=job.failed;}
                String reason=!job.aligned?"Android 尚未回報可對準的螢幕尺寸。可用「截一張」後再框選。"
                    :invalid?"Android 收到影像，但無法對準選取範圍。請重新擷取。"
                    :"Android 在時限內沒有提供影像。請確認擷取工作階段尚在運作。";
                finish(job,null,reason);
            },4500);
        } catch (RuntimeException error) {
            String reason="無法取得擷取影像（"+error.getClass().getSimpleName()+"）。";
            if (pending!=null) finish(pending,null,reason);
            else result.done(null,reason);
        }
    }

    private void consume(Pending job) {
        synchronized(job) {
            if (job.closed || job.finished || !job.aligned) return;
            try (Image image=job.reader.acquireLatestImage()) {
                if (image==null) return;
                if (image.getWidth()!=job.reader.getWidth() || image.getHeight()!=job.reader.getHeight()
                    || image.getPlanes().length==0) {
                    job.failed=true;
                    return;
                }
                Image.Plane plane=image.getPlanes()[0];
                Rect r=job.region;
                int[] pixels=ProjectionPixels.crop(plane.getBuffer(),plane.getRowStride(),plane.getPixelStride(),
                    r.left,r.top,r.width(),r.height());
                if (ProjectionPixels.blank(pixels)) {
                    job.finished=true;
                    ui.post(()->finish(job,null,
                        "選取範圍擷取後是空白或全黑。可能選到空白，或 GFN／裝置政策限制擷取。"));
                    return;
                }
                Bitmap crop=Bitmap.createBitmap(pixels,r.width(),r.height(),Bitmap.Config.ARGB_8888);
                job.finished=true;
                ui.post(()->{
                    if (job.aligned) finish(job,crop,null);
                    else {
                        crop.recycle();
                        // A late size callback invalidated the frame. Wait for an aligned one.
                        synchronized(job) {job.finished=false;}
                        if (pending==job && job.aligned) imageThread.post(()->consume(job));
                    }
                });
            } catch (RuntimeException error) {job.failed=true;}
        }
    }

    private void finish(Pending job,Bitmap crop,String error) {
        if (pending!=job) {
            if (crop!=null) crop.recycle();
            return;
        }
        detach();
        job.result.done(crop,error);
    }

    private void detach() {
        Pending job=pending;
        pending=null;
        if (job==null) return;
        if (display!=null) {
            try {display.setSurface(null);}
            catch (RuntimeException ignored) {}
        }
        synchronized(job) {job.closed=true;job.reader.close();}
    }

    @Override public void close() {
        if (closed) return;
        closed=true;
        Pending aborted=pending;
        detach();
        if (display!=null) {display.release();display=null;}
        if (projection!=null) {
            projection.unregisterCallback(callback);
            projection.stop();
            projection=null;
        }
        receiver.quitSafely();
        if (aborted!=null) aborted.result.done(null,"Android 畫面擷取工作階段已結束。");
    }
}
