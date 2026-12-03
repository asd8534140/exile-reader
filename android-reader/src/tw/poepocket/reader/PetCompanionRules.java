package tw.poepocket.reader;

import java.util.Locale;

/** Offline companion policy. No Android, network, capture, or AI dependency. */
final class PetCompanionRules {
    static final long DEFAULT_BUBBLE_MS=4000L;
    static final long DEFAULT_CHAT_GAP_MS=5*60_000L;
    static final int MAX_REMINDERS=20;
    enum Kind { CHAT, STATUS, LOOT, REMINDER }
    static int priority(Kind kind) {
        switch(kind) {
            case REMINDER: return 3;
            case LOOT: return 3;
            case STATUS: return 2;
            default: return 1;
        }
    }
    private static final String[] CHAT={
        "慢慢打，我陪你喔～","這張圖順利嗎？","下一張也加油！",
        "記得看看倉庫喔。","我在這裡等你～","今天也要平安刷圖！"
    };
    static String chatter(long sequence) {return CHAT[(int)Math.floorMod(sequence,(long)CHAT.length)];}
    static String loot(String item, double chaos, double chaosPerDivine) {
        String name=item==null||item.trim().isEmpty()?"掉落物":item.trim();
        if (!Double.isFinite(chaos)||chaos<0) return name+"！價格待確認。";
        if (Double.isFinite(chaosPerDivine)&&chaosPerDivine>0&&chaos>=chaosPerDivine)
            return String.format(Locale.ROOT,"%s！約 %.2f D",name,chaos/chaosPerDivine);
        return String.format(Locale.ROOT,"%s！約 %.1f C",name,chaos);
    }
    static long intervalMs(int amount, boolean hours) {
        if(amount<1||amount> (hours?168:10080)) throw new IllegalArgumentException("提醒間隔超出範圍");
        return amount*(hours?3_600_000L:60_000L);
    }
    /** Elapsed realtime only. Caller persists schedules separately and reconstructs on reboot.
     * Missed repeating reminders coalesce into one; next due remains on the original cadence.
     * Return -1 for a completed one-shot. */
    static long nextDue(long due,long now,long interval,boolean repeat) {
        if(due<0||now<0||interval<=0) throw new IllegalArgumentException("invalid time");
        if(now<due) return due;
        if(!repeat) return -1;
        long wait=interval-(now-due)%interval;
        return now>Long.MAX_VALUE-wait?Long.MAX_VALUE:now+wait;
    }
    private PetCompanionRules(){}

    /**
     * When the companion should look again (ms), or −1 = nothing to wait for (no chat, no reminder on, nothing queued):
     * then it stops polling until {@link PetCompanion#wake}. Not a fixed 20 s tick any more (GPT #7248265048 耗電):
     * the nearest reminder or chat moment, at least 5 s, at most 60 s (handler time stops in deep sleep, so a long wait
     * would make a reminder late after the phone wakes up).
     */
    static long nextTickDelay(boolean chatOn,long msUntilChat,long msUntilReminder,boolean queued) {
        long nearest=Long.MAX_VALUE;
        if (chatOn) nearest=Math.max(0,msUntilChat);
        if (msUntilReminder!=Long.MAX_VALUE) nearest=Math.min(nearest,Math.max(0,msUntilReminder));
        if (queued) nearest=Math.min(nearest,20_000);
        if (nearest==Long.MAX_VALUE) return -1;
        return Math.max(5_000,Math.min(60_000,nearest));
    }
}
