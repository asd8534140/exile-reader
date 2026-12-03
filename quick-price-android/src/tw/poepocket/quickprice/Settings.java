package tw.poepocket.quickprice;

import android.content.Context;
import android.content.SharedPreferences;

/** 設定頁的內容（只存在這支手機上）。 */
final class Settings {
    final String geminiKey;
    final String model;
    final boolean taiwan;
    final String league;       // 空白＝自動抓目前賽季
    final boolean buyoutOnly;  // 只看直購

    private Settings(SharedPreferences p) {
        geminiKey = p.getString("gemini_key", "");
        model = p.getString("gemini_model", Gemini.DEFAULT_MODEL);
        taiwan = p.getBoolean("taiwan", true);
        league = p.getString("league", "");
        buyoutOnly = p.getBoolean("buyout_only", true);
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static Settings read(Context context) { return new Settings(prefs(context)); }

    String status() { return buyoutOnly ? "securable" : "available"; }
}
