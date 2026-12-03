package tw.poepocket.reader;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

/**
 * Path of Building's calculator (PobLua) in its own process (":pob", large heap), so the floating
 * window stays light. Requests: what=CALC with {xml, config (JSON {var: value})}; replies STATUS
 * while working and RESULT {ok, outputs (JSON), main, config (JSON of the toggles' current values), error}.
 * PoB stays loaded between requests: changing a toggle only recalculates.
 */
public final class PobCalcService extends Service {
    static final int CALC = 1, RESULT = 2, STATUS = 3;
    private static final long STACK = 128L * 1024 * 1024;   // PoB recurses deeply (PC needed -Xss16m; ART frames are bigger)

    private Messenger messenger;
    private Handler worker;
    private PobLua pob;
    private String loadedXml;

    @Override public void onCreate() {
        super.onCreate();
        // A HandlerThread cannot take a stack size: run a plain thread with a big stack and a Looper inside.
        final Object ready = new Object();
        Thread thread = new Thread(null, () -> {
            Looper.prepare();
            synchronized (ready) {worker = new Handler(Looper.myLooper(), this::work); ready.notifyAll();}
            Looper.loop();
        }, "pob-calc", STACK);
        thread.start();
        synchronized (ready) {while (worker == null) try {ready.wait();} catch (InterruptedException ignored) {}}
        messenger = new Messenger(new Handler(Looper.getMainLooper(), message -> {
            if (message.what == CALC) worker.sendMessage(Message.obtain(message));
            return true;
        }));
    }

    @Override public IBinder onBind(Intent intent) {return messenger.getBinder();}

    private boolean work(Message message) {
        Messenger reply = message.replyTo;
        Bundle in = message.getData();
        Bundle out = new Bundle();
        try {
            if (pob == null) {
                java.io.File root = unpack(reply);
                status(reply, "啟動 Path of Building（第一次約 30–90 秒）…");
                PobLua engine = new PobLua(root);
                engine.start();
                pob = engine;
            }
            String xml = in.getString("xml", "");
            String timeless = PobTimeless.socketed(xml);
            if (timeless != null) {   // no bundled lookup tables: say so instead of showing a wrong number
                out.putBoolean("ok", false);
                out.putString("error", PobTimeless.message(timeless));
                send(reply, RESULT, out);
                return true;
            }
            boolean fresh = !xml.equals(loadedXml);
            if (fresh) {
                status(reply, "載入角色…");
                pob.load(xml);
                loadedXml = xml;
            }
            org.json.JSONObject config = new org.json.JSONObject(in.getString("config", "{}"));
            if (config.length() > 0) status(reply, "重新計算…");
            for (java.util.Iterator<String> keys = config.keys(); keys.hasNext(); ) {
                String var = keys.next();
                Object value = config.get(var);
                pob.set(var, value == org.json.JSONObject.NULL ? null : value);
            }
            org.json.JSONObject outputs = new org.json.JSONObject();
            for (java.util.Map.Entry<String, Double> e : pob.outputs().entrySet()) outputs.put(e.getKey(), e.getValue());
            org.json.JSONObject current = new org.json.JSONObject();
            for (String[] t : PobLua.TOGGLES) {
                Object v = pob.get(t[0]);
                if (v != null) current.put(t[0], v);
            }
            Object boss = pob.get("enemyIsBoss");
            if (boss != null) current.put("enemyIsBoss", boss);
            out.putBoolean("ok", true);
            out.putString("outputs", outputs.toString());
            out.putString("config", current.toString());
            out.putString("main", pob.mainSkill());
        } catch (Throwable error) {
            if (error instanceof OutOfMemoryError) pob = null;
            out.putBoolean("ok", false);
            out.putString("error", error instanceof OutOfMemoryError ? "手機記憶體不足，算不了這個角色"
                : error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
        }
        send(reply, RESULT, out);
        return true;
    }

    private void status(Messenger reply, String text) {
        Bundle b = new Bundle();
        b.putString("status", text);
        send(reply, STATUS, b);
    }

    private static void send(Messenger to, int what, Bundle data) {
        if (to == null) return;
        Message m = Message.obtain(null, what);
        m.setData(data);
        try {to.send(m);} catch (RemoteException ignored) {}
    }

    /** assets/pob/pob.zip → files/pob/<versionCode> (once per app version). */
    private java.io.File unpack(Messenger reply) throws java.io.IOException {
        long version;
        try {
            android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            version = android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        } catch (Exception e) {version = 0;}
        java.io.File base = new java.io.File(getFilesDir(), "pob");
        java.io.File dir = new java.io.File(base, String.valueOf(version));
        java.io.File done = new java.io.File(dir, ".unpacked");
        if (done.isFile()) return dir;
        status(reply, "第一次使用：解開 Path of Building 資料（約 64 MB）…");
        java.io.File[] old = base.listFiles();
        if (old != null) for (java.io.File f : old) deleteTree(f);
        dir.mkdirs();
        String canonical = dir.getCanonicalPath() + java.io.File.separator;
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new java.io.BufferedInputStream(getAssets().open("pob/pob.zip")))) {
            byte[] buf = new byte[65536];
            for (java.util.zip.ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                java.io.File target = new java.io.File(dir, e.getName());
                if (!target.getCanonicalPath().startsWith(canonical)) throw new java.io.IOException("bad entry");
                if (e.isDirectory()) {target.mkdirs(); continue;}
                target.getParentFile().mkdirs();
                try (java.io.OutputStream o = new java.io.FileOutputStream(target)) {
                    for (int n; (n = zip.read(buf)) > 0; ) o.write(buf, 0, n);
                }
            }
        } catch (java.io.FileNotFoundException missing) {
            throw new java.io.IOException("這個版本沒有內建 Path of Building 資料（請用 GitHub 建置的 APK）");
        }
        if (!done.createNewFile() && !done.isFile()) throw new java.io.IOException("無法寫入 PoB 資料");
        return dir;
    }

    private static void deleteTree(java.io.File f) {
        java.io.File[] children = f.listFiles();
        if (children != null) for (java.io.File c : children) deleteTree(c);
        f.delete();
    }
}
