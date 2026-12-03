package tw.poepocket.reader;

import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Raw POE1 item text (in-game Ctrl+C / Ctrl+Alt+C) arriving from Steam chat notifications,
 * Android share, the clipboard or a manual paste.  Nothing here is persisted or uploaded.
 */
final class ItemText {
    static final int MAX_LENGTH=20000;
    /** First item header, even when a chat prefix ("12:00 小號: ") precedes it on the same line. */
    private static final Pattern HEADER=Pattern.compile(
        "(?:Item Class|物品種類|物品类别|Rarity|稀有度)\\s*[:：]");
    private static final Pattern RARITY=Pattern.compile("(?m)^\\s*(?:Rarity|稀有度)\\s*[:：]");
    private static final Pattern SEPARATOR=Pattern.compile("(?m)^\\s*-{6,}\\s*$");

    interface Listener {void received(Entry entry);}

    static final class Entry {
        final String text, origin;
        final long at;
        final boolean complete;
        Entry(String text,String origin,boolean complete) {
            this.text=text;this.origin=origin;this.complete=complete;at=System.currentTimeMillis();
        }
    }

    private static final List<Listener> listeners=new ArrayList<>();
    private static Handler ui;
    private static Entry latest;

    private ItemText() {}

    /** Normalise line breaks and strip chat decorations that Steam may add around a pasted block. */
    static String clean(String raw) {
        if (raw==null) return "";
        String text=raw.replace("\r\n","\n").replace('\r','\n').replace(' ',' ');
        Matcher start=HEADER.matcher(text);
        if (start.find()) text=text.substring(start.start());
        if (text.length()>MAX_LENGTH) text=text.substring(0,MAX_LENGTH);
        return text.trim();
    }

    /** True for text that the upstream parser can attempt: a rarity header plus at least one separator. */
    static boolean looksLikeItem(String raw) {
        String text=clean(raw);
        return RARITY.matcher(text).find() && SEPARATOR.matcher(text).find();
    }

    /**
     * Heuristic completeness check used for notification text, which Android or Steam may cut short.
     * A complete copy has a header, a separator and at least one line after the last separator.
     */
    static boolean looksComplete(String raw) {
        String text=clean(raw);
        if (!looksLikeItem(text) || text.endsWith("…") || text.endsWith("...")) return false;
        String[] blocks=SEPARATOR.split(text);
        return blocks.length>=2 && !blocks[blocks.length-1].trim().isEmpty();
    }

    static void offer(String raw,String origin) {
        if (!looksLikeItem(raw)) return;
        Entry entry=new Entry(clean(raw),origin,looksComplete(raw));
        synchronized (ItemText.class) {if (ui==null) ui=new Handler(Looper.getMainLooper());}
        ui.post(()->{
            latest=entry;
            for (Listener listener:new ArrayList<>(listeners)) listener.received(entry);
        });
    }

    static Entry latest() {return latest;}

    static void listen(Listener listener) {if (!listeners.contains(listener)) listeners.add(listener);}

    static void unlisten(Listener listener) {listeners.remove(listener);}
}
