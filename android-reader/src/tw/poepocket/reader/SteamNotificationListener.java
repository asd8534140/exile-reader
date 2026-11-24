package tw.poepocket.reader;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Parcelable;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Receives POE item text that the user sends from GFN's Steam overlay to their own receiving
 * Steam account.  Uses only the user-granted Android notification-access API: it reads the text
 * of notifications posted by the Steam app on this phone, ignores every other app, and never
 * logs in to Steam, stores credentials or sends the text anywhere.
 */
public final class SteamNotificationListener extends NotificationListenerService {
    static final Set<String> STEAM=new HashSet<>(Arrays.asList(
        "com.valvesoftware.android.steam.community",
        "com.valvesoftware.android.steam.friendsui"));
    private static final String PREFS="steam_receiver";
    private static String lastText="";
    private static long lastAt;

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
    }

    static boolean granted(Context context) {
        String enabled=Settings.Secure.getString(context.getContentResolver(),"enabled_notification_listeners");
        ComponentName self=new ComponentName(context,SteamNotificationListener.class);
        return enabled!=null && (enabled.contains(self.flattenToString()) || enabled.contains(self.flattenToShortString()));
    }

    static boolean enabled(Context context) {return prefs(context).getBoolean("enabled",true);}

    static String sender(Context context) {return prefs(context).getString("sender","");}

    /** Short human-readable status of the last Steam notification (no message content). */
    static String lastStatus(Context context) {return prefs(context).getString("last","尚未收到 Steam 通知");}

    /** Whether Android has actually bound the listener (granted is only the settings switch). */
    static String serviceStatus(Context context) {
        return prefs(context).getString("service","服務尚未連線（按「重新連接」）")
            +" · 已看到其他 App 通知 "+prefs(context).getInt("seen",0)+" 則（不讀內容）";
    }

    /** Any Valve app (Steam, Steam Chat, future renames). */
    static boolean isSteam(String pkg) {
        return pkg!=null && (STEAM.contains(pkg) || pkg.startsWith("com.valvesoftware."));
    }

    /** Ask Android to (re)bind the listener; toggling the component forces a fresh bind on stubborn ROMs. */
    static void rebind(Context context) {
        ComponentName self=new ComponentName(context,SteamNotificationListener.class);
        android.content.pm.PackageManager pm=context.getPackageManager();
        pm.setComponentEnabledSetting(self,android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            android.content.pm.PackageManager.DONT_KILL_APP);
        pm.setComponentEnabledSetting(self,android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            android.content.pm.PackageManager.DONT_KILL_APP);
        requestRebind(self);
    }

    @Override public void onListenerConnected() {
        String time=new java.text.SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new java.util.Date());
        prefs(this).edit().putString("service","服務已連線 "+time).apply();
        // Pick up a Steam message that is already in the shade (handy for testing).
        try {
            StatusBarNotification[] active=getActiveNotifications();
            if (active!=null) for (StatusBarNotification posted:active) if (isSteam(posted.getPackageName())) onNotificationPosted(posted);
        } catch (RuntimeException ignored) {}
    }

    @Override public void onListenerDisconnected() {
        prefs(this).edit().putString("service","服務已中斷（按「重新連接」）").apply();
    }

    @Override public void onNotificationPosted(StatusBarNotification posted) {
        if (posted==null || !enabled(this)) return;
        if (!isSteam(posted.getPackageName())) {
            SharedPreferences p=prefs(this);
            p.edit().putInt("seen",p.getInt("seen",0)+1).apply();
            return;
        }
        Notification notification=posted.getNotification();
        if (notification==null || notification.extras==null) return;
        Bundle extras=notification.extras;
        String title=text(extras.getCharSequence(Notification.EXTRA_TITLE));
        String conversation=text(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));
        String wanted=sender(this).trim().toLowerCase(Locale.ROOT);
        if (!wanted.isEmpty() && !title.toLowerCase(Locale.ROOT).contains(wanted)
            && !conversation.toLowerCase(Locale.ROOT).contains(wanted)) {
            record("略過：寄件者「"+title+"」不是指定的聊天對象",extras,null);
            return;
        }
        List<String> candidates=candidates(extras);
        String best="";
        for (String candidate:candidates) {
            if (ItemText.looksLikeItem(candidate) && candidate.length()>best.length()) best=candidate;
        }
        if (best.isEmpty()) {
            record("Steam 通知不含裝備文字（標題「"+title+"」）",extras,candidates);
            return;
        }
        long now=System.currentTimeMillis();
        synchronized (SteamNotificationListener.class) {
            if (best.equals(lastText) && now-lastAt<15000) return;
            lastText=best;lastAt=now;
        }
        boolean complete=ItemText.looksComplete(best);
        record((complete?"已收到裝備文字 ":"已收到，但通知內容可能被截斷 ")+best.length()+" 字",extras,candidates);
        ItemText.offer(best,complete?"Steam 通知":"Steam 通知（可能不完整）");
    }

    /** Every text field Android exposes for a messaging notification, longest messages included. */
    static List<String> candidates(Bundle extras) {
        List<String> out=new ArrayList<>();
        add(out,extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        add(out,extras.getCharSequence(Notification.EXTRA_TEXT));
        CharSequence[] lines=extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lines!=null) {
            StringBuilder joined=new StringBuilder();
            for (CharSequence line:lines) {
                add(out,line);
                if (line!=null) joined.append(line).append('\n');
            }
            add(out,joined);
        }
        Parcelable[] messages=extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (messages!=null) {
            StringBuilder joined=new StringBuilder();
            for (Parcelable message:messages) {
                if (!(message instanceof Bundle)) continue;
                CharSequence text=((Bundle)message).getCharSequence("text");
                add(out,text);
                if (text!=null) joined.append(text).append('\n');
            }
            add(out,joined);
        }
        return out;
    }

    private static void add(List<String> out,CharSequence value) {
        String text=text(value);
        if (!text.isEmpty() && !out.contains(text)) out.add(text);
    }

    private static String text(CharSequence value) {return value==null?"":value.toString();}

    private void record(String status,Bundle extras,List<String> candidates) {
        StringBuilder fields=new StringBuilder();
        for (String key:new String[]{Notification.EXTRA_TEXT,Notification.EXTRA_BIG_TEXT,
                Notification.EXTRA_TEXT_LINES,Notification.EXTRA_MESSAGES}) {
            Object value=extras.get(key);
            if (value==null) continue;
            int length=value instanceof CharSequence?((CharSequence)value).length():
                value instanceof Object[]?((Object[])value).length:0;
            fields.append(fields.length()==0?"":"、").append(key.replace("android.","")).append(' ').append(length);
        }
        int longest=0;
        if (candidates!=null) for (String c:candidates) longest=Math.max(longest,c.length());
        String time=new java.text.SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new java.util.Date());
        prefs(this).edit().putString("last",time+" "+status+"\n欄位："+(fields.length()==0?"無":fields)
            +" · 最長 "+longest+" 字").apply();
    }
}
