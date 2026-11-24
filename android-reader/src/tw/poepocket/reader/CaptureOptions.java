package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;

final class CaptureOptions {
    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("capture_options",Context.MODE_PRIVATE);
    }

    static boolean projection(Context context) {
        return prefs(context).getBoolean("projection",false);
    }

    static boolean paddle(Context context) {return !prefs(context).getString("ocr_engine","paddle").equals("tesseract");}

    static String language(Context context) {
        return prefs(context).getString("language","auto");
    }
}
