package tw.poepocket.reader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;

/**
 * The pet's voice (Issue #16, contract PET-COMPANION-INTEGRATION.md): one bubble at a time over the pet.
 * Loot notices and reminders come first (FIFO, never dropped while the pet is hidden — they wait), idle chat only
 * when nothing else is queued and the pet is free. Reminders are checked every 20 s from their saved wall-clock due
 * times; a reminder missed while the app was stopped fires once on the next check. No AI, no network.
 */
final class PetCompanion {
    interface Host {
        /** The pet is on screen, idle, and a bubble may be shown now. */
        boolean canSpeak();
        void show(String title,String detail,long millis);
    }

    private static volatile PetCompanion current;

    private final Context context;
    private final Host host;
    private final PetSettings settings;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final List<Object[]> queue=new ArrayList<>();   // {priority, title, detail}
    private boolean speaking;
    private long chatSequence, lastChat=android.os.SystemClock.elapsedRealtime();
    private boolean started;

    PetCompanion(Context context,Host host,PetSettings settings) {
        this.context=context.getApplicationContext();this.host=host;this.settings=settings;
    }

    private final Runnable tick=new Runnable() {
        @Override public void run() {
            if (!started) return;
            checkReminders();
            long now=android.os.SystemClock.elapsedRealtime();
            if (settings.chat() && queue.isEmpty() && !speaking && now-lastChat>=settings.chatMinutes()*60_000L && host.canSpeak()) {
                lastChat=now;
                enqueue(PetCompanionRules.Kind.CHAT,"",PetCompanionRules.chatter(chatSequence++));
            }
            pump();
            schedule(now);
        }
    };

    /** Next look only when something can happen (a reminder, a chat moment, a queued bubble); otherwise idle until wake(). */
    private void schedule(long now) {
        ui.removeCallbacks(tick);
        if (!started) return;
        long untilChat=settings.chat()?lastChat+settings.chatMinutes()*60_000L-now:Long.MAX_VALUE;
        long due=settings.reminderBubble()?PetReminders.nextDue(PetReminders.parse(settings.remindersJson())):Long.MAX_VALUE;
        long untilReminder=due==Long.MAX_VALUE?Long.MAX_VALUE:due-System.currentTimeMillis();
        long delay=PetCompanionRules.nextTickDelay(settings.chat(),untilChat,untilReminder,!queue.isEmpty());
        if (delay>=0) ui.postDelayed(tick,delay);
    }

    /** Settings or reminders changed: look again soon (the companion may have been idle). */
    static void wake() {
        PetCompanion c=current;
        if (c!=null) c.ui.post(()->{if (c.started) {c.ui.removeCallbacks(c.tick);c.ui.postDelayed(c.tick,1_000);}});
    }

    void start() {
        if (started) return;
        started=true;
        current=this;
        ui.postDelayed(tick,5_000);
    }

    void stop() {
        started=false;
        ui.removeCallbacks(tick);
        if (current==this) current=null;
    }

    /** From the price screen: a pickup the player confirmed. Shown as 「name！約 X C／D」 (priority over chat). */
    static void loot(String name,double chaos,double chaosPerDivine) {
        PetCompanion c=current;
        if (c==null || !c.settings.lootBubble()) return;
        c.ui.post(()->{c.enqueue(PetCompanionRules.Kind.LOOT,"",PetCompanionRules.loot(name,chaos,chaosPerDivine));c.pump();});
    }

    private void checkReminders() {
        if (!settings.reminderBubble()) return;
        List<PetReminders.Reminder> all=PetReminders.parse(settings.remindersJson());
        if (all.isEmpty()) return;
        PetReminders.Tick result=PetReminders.tick(all,System.currentTimeMillis());
        if (result.fired.isEmpty()) return;
        settings.saveReminders(PetReminders.toJson(result.next));
        for (PetReminders.Reminder r:result.fired) enqueue(PetCompanionRules.Kind.REMINDER,"提醒",r.text);
    }

    private void enqueue(PetCompanionRules.Kind kind,String title,String detail) {
        if (queue.size()>=40) {
            // never lose a reminder or loot notice to chat
            for (int i=0;i<queue.size();i++) if ((int)queue.get(i)[0]<=1) {queue.remove(i);break;}
            if (queue.size()>=40) return;
        }
        queue.add(new Object[]{PetCompanionRules.priority(kind),title,detail});
    }

    /** Highest priority first, FIFO within a priority; waits while the pet cannot speak (panel open, hidden…). */
    private void pump() {
        if (speaking || queue.isEmpty()) return;
        if (!host.canSpeak()) {
            queue.removeIf(q->(int)q[0]<=1);   // chat is not worth waiting for
            return;
        }
        int best=0;
        for (int i=1;i<queue.size();i++) if ((int)queue.get(i)[0]>(int)queue.get(best)[0]) best=i;
        Object[] next=queue.remove(best);
        speaking=true;
        long ms=settings.bubbleMs();
        host.show((String)next[1],(String)next[2],ms);
        ui.postDelayed(()->{speaking=false;pump();},ms+400);
    }
}
