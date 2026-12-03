package tw.poepocket.reader;

import android.content.Context;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * App-wide access to {@link DiagnosticLog}: one instance for the foreground process (the :pob process reports
 * through the existing messenger, so only this process writes the file). Everything runs on one I/O thread.
 * Only enums and counters are recorded — never OCR text, images, trade requests, accounts, keys or error text.
 */
final class Diagnostics {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"poe-diagnostics");t.setDaemon(true);return t;});
    private static volatile DiagnosticLog log;
    private static volatile String recentTechnical="";

    // The latest in-memory diagnostics; never included in the CSV or stored on disk.
    static void technical(String note) {
        recentTechnical=note.length()>4000?note.substring(0,4000):note;
    }

    static String technical() {return recentTechnical;}

    private Diagnostics() {}

    private static DiagnosticLog log(Context context) throws java.io.IOException {
        if (log==null) synchronized (Diagnostics.class) {
            if (log==null) log=new DiagnosticLog(new File(context.getApplicationContext().getNoBackupFilesDir(),"diagnostics").toPath());
        }
        return log;
    }

    /** Never throws and never blocks the caller. */
    static void record(Context context,DiagnosticLog.Category category,boolean ok,long elapsedMs,DiagnosticLog.Code failure,int count) {
        Context app=context.getApplicationContext();
        IO.execute(()->{
            try {
                log(app).record(category,ok?DiagnosticLog.Status.OK:DiagnosticLog.Status.FAILED,Math.max(0,elapsedMs),
                    ok?DiagnosticLog.Code.NONE:failure==null?DiagnosticLog.Code.UNKNOWN:failure,Math.max(0,count));
            } catch (java.io.IOException | RuntimeException ignored) {/* diagnostics must never break the feature */}
        });
    }

    /** Maps an exception to a coarse code; the message is dropped on purpose. */
    static DiagnosticLog.Code codeOf(Throwable error) {
        if (error instanceof java.net.SocketTimeoutException) return DiagnosticLog.Code.TIMEOUT;
        if (error instanceof java.net.UnknownHostException || error instanceof java.net.ConnectException) return DiagnosticLog.Code.NETWORK;
        if (error instanceof java.io.FileNotFoundException) return DiagnosticLog.Code.MISSING_DATA;
        if (error instanceof java.io.IOException) return DiagnosticLog.Code.IO;
        if (error instanceof org.json.JSONException || error instanceof IllegalArgumentException) return DiagnosticLog.Code.INVALID_DATA;
        return DiagnosticLog.Code.UNKNOWN;
    }

    interface Use {void run(DiagnosticLog log) throws java.io.IOException;}

    /** Runs {@code use} on the I/O thread with the log (panel: read, clear, export). */
    static void with(Context context,Use use,Runnable failed) {
        Context app=context.getApplicationContext();
        IO.execute(()->{
            try {use.run(log(app));} catch (java.io.IOException | RuntimeException error) {if (failed!=null) failed.run();}
        });
    }
}
