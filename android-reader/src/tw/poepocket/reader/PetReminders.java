package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The pet's reminders (Issue #16, PetCompanionRules contract): up to 20, every 1–10080 minutes or 1–168 hours,
 * text up to 80 characters, one-shot or repeating, each with its own switch. Due times are wall-clock so they
 * survive a restart; a reminder that fell due while the app was not running fires ONCE when it is back (repeats
 * are coalesced and continue on their original cadence). Pure Java: JSON in and out, no Android.
 */
final class PetReminders {
    static final int MAX_TEXT=80;

    static final class Reminder {
        final String id,text;
        final int amount;
        final boolean hours,repeat,enabled;
        final long dueWall;
        Reminder(String id,String text,int amount,boolean hours,boolean repeat,boolean enabled,long dueWall) {
            this.id=id;this.text=text;this.amount=amount;this.hours=hours;this.repeat=repeat;this.enabled=enabled;this.dueWall=dueWall;
        }
        long intervalMs() {return PetCompanionRules.intervalMs(amount,hours);}
        Reminder with(boolean enabledNow,long due) {return new Reminder(id,text,amount,hours,repeat,enabledNow,due);}
        String describe() {return text+"（"+(repeat?"每 ":"")+amount+(hours?" 小時":" 分鐘")+(repeat?"":"後")+"）";}
    }

    static final class Tick {
        final List<Reminder> fired=new ArrayList<>(), next=new ArrayList<>();
    }

    private PetReminders() {}

    /** A new enabled reminder starting now; throws IllegalArgumentException with a player-readable reason. */
    static Reminder create(String text,int amount,boolean hours,boolean repeat,long nowWall,List<Reminder> existing) {
        if (existing.size()>=PetCompanionRules.MAX_REMINDERS) throw new IllegalArgumentException("最多 "+PetCompanionRules.MAX_REMINDERS+" 組提醒");
        long interval=PetCompanionRules.intervalMs(amount,hours);
        return new Reminder(java.util.UUID.randomUUID().toString(),validatedText(text),amount,hours,repeat,true,nowWall+interval);
    }

    static Reminder edited(Reminder current,String text,int amount,boolean hours,boolean repeat,long nowWall) {
        long interval=PetCompanionRules.intervalMs(amount,hours);
        boolean intervalChanged=current.amount!=amount || current.hours!=hours;
        long due=current.enabled && intervalChanged?nowWall+interval:current.dueWall;
        return new Reminder(current.id,validatedText(text),amount,hours,repeat,current.enabled,due);
    }

    private static String validatedText(String text) {
        String value=text==null?"":text.trim().replaceAll("\\s+"," ");
        if (value.isEmpty()) throw new IllegalArgumentException("提醒文字不能空白");
        if (value.length()>MAX_TEXT) throw new IllegalArgumentException("提醒文字最多 "+MAX_TEXT+" 字");
        return value;
    }

    /** Fires every enabled reminder that is due; repeats move on, one-shots switch themselves off. */
    static Tick tick(List<Reminder> all,long nowWall) {
        Tick out=new Tick();
        for (Reminder r:all) {
            if (!r.enabled || r.dueWall>nowWall) {out.next.add(r);continue;}
            out.fired.add(r);
            if (r.repeat) out.next.add(r.with(true,PetCompanionRules.nextDue(r.dueWall,nowWall,r.intervalMs(),true)));
            else out.next.add(r.with(false,r.dueWall));
        }
        return out;
    }

    /** The earliest due time of an enabled reminder, or Long.MAX_VALUE when none is on. */
    static long nextDue(List<Reminder> all) {
        long next=Long.MAX_VALUE;
        for (Reminder r:all) if (r.enabled) next=Math.min(next,r.dueWall);
        return next;
    }

    /** Switching a reminder on starts a fresh countdown. */
    static Reminder toggled(Reminder r,boolean on,long nowWall) {
        return r.with(on,on?nowWall+r.intervalMs():r.dueWall);
    }

    static String toJson(List<Reminder> list) {
        JSONArray a=new JSONArray();
        try {
            for (Reminder r:list) a.put(new JSONObject().put("id",r.id).put("t",r.text).put("n",r.amount).put("h",r.hours)
                .put("r",r.repeat).put("e",r.enabled).put("d",r.dueWall));
        } catch (org.json.JSONException impossible) {throw new IllegalStateException(impossible);}
        return a.toString();
    }

    /** Unreadable or out-of-range entries are skipped, never fatal. */
    static List<Reminder> parse(String json) {
        List<Reminder> out=new ArrayList<>();
        try {
            JSONArray a=new JSONArray(json==null||json.isEmpty()?"[]":json);
            for (int i=0;i<a.length() && out.size()<PetCompanionRules.MAX_REMINDERS;i++) {
                JSONObject o=a.optJSONObject(i);
                if (o==null) continue;
                String text=o.optString("t","").trim();
                int amount=o.optInt("n",0);
                boolean hours=o.optBoolean("h",false);
                try {PetCompanionRules.intervalMs(amount,hours);} catch (IllegalArgumentException bad) {continue;}
                if (text.isEmpty() || text.length()>MAX_TEXT || o.optLong("d",-1)<0) continue;
                out.add(new Reminder(o.optString("id",Integer.toString(i)),text,amount,hours,o.optBoolean("r",false),o.optBoolean("e",true),o.optLong("d")));
            }
        } catch (Exception unreadable) {/* start empty */}
        return out;
    }
}
