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
    boolean maid() {return prefs().getBoolean("maid",true);}
    boolean useCustom() {return prefs().getBoolean("custom",false) && customFile().isFile();}

    void save(boolean enabled,int size,int alpha,boolean toolbar,boolean bubble,boolean maid,boolean custom) {
        prefs().edit().putBoolean("enabled",enabled).putInt("size",size).putInt("alpha",alpha)
            .putBoolean("toolbar",toolbar).putBoolean("bubble",bubble).putBoolean("maid",maid)
            .putBoolean("custom",custom).apply();
    }

    /** The user's picture, only on this phone (app-private storage, never uploaded). */
    java.io.File customFile() {return new java.io.File(context.getFilesDir(),"pet/custom-image");}
}
