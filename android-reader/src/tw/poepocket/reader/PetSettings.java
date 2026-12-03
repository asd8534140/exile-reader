package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;

/** Desk-pet preferences (look, size, opacity, toolbar, bubble, custom picture). */
final class PetSettings {
    static final String PREFS="desk_pet";
    static final String RELOAD="tw.poepocket.reader.PET_RELOAD";
    private final Context context;

    PetSettings(Context context) {this.context=context.getApplicationContext();}

    private SharedPreferences prefs() {return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}

    /** true = Claude desk pet replaces the 「流」 dot and the gold 「查」 button (default). */
    boolean enabled() {return prefs().getBoolean("enabled",true);}
    int size() {return prefs().getInt("size",PetMath.MEDIUM);}
    int alphaPercent() {return prefs().getInt("alpha",100);}
    boolean toolbar() {return prefs().getBoolean("toolbar",true);}
    boolean bubble() {return prefs().getBoolean("bubble",true);}
    boolean claudePack() {return prefs().getBoolean("claude_pack",false);}
    boolean motionAudio() {return prefs().getBoolean("motion_audio",false);}
    void saveCharacter(boolean claude,boolean sound) {
        prefs().edit().putBoolean("claude_pack",claude).putBoolean("motion_audio",sound).apply();
    }

    boolean autoMotion() {return prefs().getBoolean("auto_motion",true);}
    int motionSeconds() {return PetMotion.normalize(prefs().getInt("motion_seconds",PetMotion.DEFAULT_SECONDS));}
    void saveMotion(boolean enabled,int intervalSeconds) {
        prefs().edit().putBoolean("auto_motion",enabled).putInt("motion_seconds",PetMotion.normalize(intervalSeconds)).apply();
    }

    boolean maid() {return prefs().getBoolean("maid",true);}
    boolean useCustom() {return prefs().getBoolean("custom",false) && customFile().isFile();}

    void save(boolean enabled,int size,int alpha,boolean toolbar,boolean bubble,boolean maid,boolean custom) {
        prefs().edit().putBoolean("enabled",enabled).putInt("size",size).putInt("alpha",alpha)
            .putBoolean("toolbar",toolbar).putBoolean("bubble",bubble).putBoolean("maid",maid)
            .putBoolean("custom",custom).apply();
    }

    // ---- companion (Issue #16): bubble lines, loot notices, reminders ----
    boolean chat() {return prefs().getBoolean("chat",true);}
    boolean lootBubble() {return prefs().getBoolean("loot_bubble",true);}
    boolean reminderBubble() {return prefs().getBoolean("reminder_bubble",true);}
    /** Bubble time 2–10 s (default 4). */
    long bubbleMs() {return Math.max(2,Math.min(10,prefs().getInt("bubble_sec",4)))*1000L;}
    /** Idle chat gap in minutes (default 5). */
    int chatMinutes() {return Math.max(1,Math.min(60,prefs().getInt("chat_min",5)));}
    String remindersJson() {return prefs().getString("reminders","[]");}

    void saveCompanion(boolean chat,boolean loot,boolean reminder,int bubbleSec,int chatMin) {
        prefs().edit().putBoolean("chat",chat).putBoolean("loot_bubble",loot).putBoolean("reminder_bubble",reminder)
            .putInt("bubble_sec",bubbleSec).putInt("chat_min",chatMin).apply();
    }

    void saveReminders(String json) {prefs().edit().putString("reminders",json).apply();}

    /** The user's picture, only on this phone (app-private storage, never uploaded). */
    java.io.File customFile() {return new java.io.File(context.getFilesDir(),"pet/custom-image");}
}
