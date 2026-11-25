package tw.poepocket.reader;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small divination card thumbnails from poewiki / poecdn (memory cache only). */
final class CardArt {
    private static final LruCache<String,Bitmap> CACHE=new LruCache<String,Bitmap>(6*1024*1024) {
        @Override protected int sizeOf(String key,Bitmap value) {return value.getByteCount();}
    };
    private static final ExecutorService POOL=Executors.newFixedThreadPool(3);
    private static final Handler UI=new Handler(Looper.getMainLooper());

    private CardArt() {}

    static boolean allowed(String address) {return DivinationDrops.allowedArt(address);}

    /** Loads into the view (tagged with the URL so recycled views are not overwritten). */
    static void load(ImageView view,String address,int widthPx) {
        view.setTag(address);
        Bitmap cached=CACHE.get(address);
        if (cached!=null) {view.setImageBitmap(cached);return;}
        if (!allowed(address)) return;
        POOL.execute(()->{
            Bitmap bitmap=null;
            try {
                HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(12000);
                connection.setRequestProperty("User-Agent",AppraiserEngine.APP_AGENT);
                if (connection.getResponseCode()==200) {
                    byte[] bytes;
                    try (InputStream in=connection.getInputStream()) {
                        ByteArrayOutputStream out=new ByteArrayOutputStream();
                        byte[] buffer=new byte[16384];
                        for (int n;(n=in.read(buffer))!=-1;) {
                            out.write(buffer,0,n);
                            if (out.size()>4_000_000) throw new java.io.IOException("too large");
                        }
                        bytes=out.toByteArray();
                    }
                    BitmapFactory.Options bounds=new BitmapFactory.Options();
                    bounds.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
                    BitmapFactory.Options options=new BitmapFactory.Options();
                    options.inSampleSize=1;
                    while (bounds.outWidth/(options.inSampleSize*2)>=widthPx) options.inSampleSize*=2;
                    bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
                }
                connection.disconnect();
            } catch (Exception ignored) {}
            if (bitmap==null) return;
            Bitmap ready=bitmap;
            CACHE.put(address,ready);
            UI.post(()->{if (address.equals(view.getTag())) view.setImageBitmap(ready);});
        });
    }
}
