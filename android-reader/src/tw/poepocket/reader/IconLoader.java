package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Small item / gem pictures from the game's own image server (the URLs are in the item data), cached in memory and on disk.
 * Only https on the two poecdn hosts is fetched; a failed download just leaves the picture empty (never blocks a page).
 */
final class IconLoader {
    private static final ExecutorService POOL=Executors.newFixedThreadPool(3);
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private static final android.util.LruCache<String,Bitmap> MEMORY=new android.util.LruCache<String,Bitmap>(6*1024*1024) {
        @Override protected int sizeOf(String key,Bitmap value) {return value.getByteCount();}
    };

    private IconLoader() {}

    static boolean allowed(String url) {
        return url!=null && url.matches("https://(web|webtw)\\.poecdn\\.com/[A-Za-z0-9/_=+.%-]{1,600}");
    }

    /** Shows the picture in the view when ready; the view's tag guards against a recycled row showing the wrong picture. */
    static void load(Context context,String url,ImageView view) {
        view.setTag(url);
        view.setImageDrawable(null);
        if (!allowed(url)) return;
        Bitmap hit=MEMORY.get(url);
        if (hit!=null) {view.setImageBitmap(hit);return;}
        File dir=new File(context.getApplicationContext().getCacheDir(),"icons");
        POOL.execute(()->{
            Bitmap bitmap=null;
            try {
                dir.mkdirs();
                File file=new File(dir,name(url));
                byte[] data=null;
                if (file.isFile() && file.length()>0) data=readAll(new java.io.FileInputStream(file));
                else {
                    HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(12000);
                    c.setInstanceFollowRedirects(false);
                    try {
                        if (c.getResponseCode()==200) {
                            data=readAll(c.getInputStream());
                            try (FileOutputStream out=new FileOutputStream(file)) {out.write(data);}
                        }
                    } finally {c.disconnect();}
                }
                if (data!=null) {
                    BitmapFactory.Options bounds=new BitmapFactory.Options();
                    bounds.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(data,0,data.length,bounds);
                    BitmapFactory.Options decode=new BitmapFactory.Options();
                    decode.inSampleSize=Math.max(1,Math.max(bounds.outWidth,bounds.outHeight)/160);
                    bitmap=BitmapFactory.decodeByteArray(data,0,data.length,decode);
                }
            } catch (Exception | OutOfMemoryError ignored) {/* no picture, the page works without it */}
            Bitmap ready=bitmap;
            if (ready!=null) {
                MEMORY.put(url,ready);
                UI.post(()->{if (url.equals(view.getTag())) view.setImageBitmap(ready);});
            }
        });
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        try (InputStream source=in) {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[8192];
            int total=0;
            for (int n;(n=source.read(buf))>0;) {
                total+=n;
                if (total>2*1024*1024) throw new java.io.IOException("too large");
                out.write(buf,0,n);
            }
            return out.toByteArray();
        }
    }

    private static String name(String url) throws Exception {
        byte[] d=MessageDigest.getInstance("SHA-256").digest(url.getBytes("UTF-8"));
        StringBuilder s=new StringBuilder();
        for (int i=0;i<12;i++) s.append(String.format("%02x",d[i]));
        return s.append(".img").toString();
    }
}
