package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Session-only confirmed loot ledger in chaos equivalents; no screen or stash access. */
final class FarmingLedger {
    static final int MAX_ENTRIES=2000;
    static final class Entry {
        final String id,name;
        final long atMs;
        final double chaos;
        Entry(String id,String name,long atMs,double chaos) {
            this.id=id;this.name=name;this.atMs=atMs;this.chaos=chaos;
        }
    }
    private final Map<String,Entry> entries=new LinkedHashMap<>();
    /** Time is cumulative active farming milliseconds, not wall clock.
     * Unique pickup IDs come from confirmed pickups; a visible ground label is not confirmation. */
    synchronized boolean add(String id,String name,long atMs,double chaos) {
        if(id==null||id.trim().isEmpty()||name==null||name.trim().isEmpty()||atMs<0||
            !Double.isFinite(chaos)||chaos<0) throw new IllegalArgumentException("invalid loot");
        if(entries.containsKey(id)||entries.size()>=MAX_ENTRIES) return false;
        entries.put(id,new Entry(id,name,atMs,chaos));
        return true;
    }
    synchronized double totalChaos(long nowMs) {
        double total=0;
        for(Entry e:entries.values()) if(e.atMs<=nowMs) total+=e.chaos;
        return total;
    }
    /** Display threshold never alters totals. */
    synchronized List<Entry> details(double minimumChaos,long nowMs) {
        List<Entry> out=new ArrayList<>();
        for(Entry e:entries.values()) if(e.chaos>=minimumChaos&&e.atMs<=nowMs) out.add(e);
        return Collections.unmodifiableList(out);
    }
    /** Trailing 60 active minutes, normalized by actual duration until the first hour.
     * Returns NaN before the first minute or when conversion is unknown.
     * Values before a full hour must be labeled provisional in the UI. */
    synchronized double divinePerHour(long nowMs,double chaosPerDivine) {
        if(nowMs<60_000||!Double.isFinite(chaosPerDivine)||chaosPerDivine<=0) return Double.NaN;
        long start=Math.max(0,nowMs-3_600_000L);
        double sum=0;
        for(Entry e:entries.values()) if(e.atMs<=nowMs&&(start==0?e.atMs>=0:e.atMs>start)) sum+=e.chaos;
        return sum/chaosPerDivine*3_600_000.0/(nowMs-start);
    }
}
