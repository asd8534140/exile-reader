package tw.poepocket.reader;

import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;

/**
 * 刷圖收益 session (Issue #16): manual start / pause / next map / end, time counted only while running, loot added
 * ONLY when the player confirms a pickup (the price screen's 「記入收益」). Gross value in chaos from the player's
 * own price checks; no stash differences, no screen watching. Lives for the app process (history and cost / net
 * profit are later work). The maths is FarmingLedger's (tested separately).
 */
final class FarmingSession {
    private static final FarmingSession INSTANCE=new FarmingSession();
    static FarmingSession get() {return INSTANCE;}

    FarmingLedger ledger=new FarmingLedger();
    private long activeBefore, runningSince=-1, mapStartedAt;
    private final List<Long> mapMillis=new ArrayList<>();
    private int pickups;
    /** Chaos per divine and where it came from (realm, league, time); NaN = unknown. */
    double chaosPerDivine=Double.NaN;
    String rateLabel="";
    long rateAtWall;

    private FarmingSession() {}

    synchronized boolean running() {return runningSince>=0;}
    synchronized boolean started() {return activeBefore>0 || runningSince>=0 || pickups>0;}
    synchronized long activeMs() {return activeBefore+(runningSince>=0?SystemClock.elapsedRealtime()-runningSince:0);}
    synchronized int mapNumber() {return mapMillis.size()+1;}
    synchronized int pickups() {return pickups;}

    synchronized void start() {if (runningSince<0) runningSince=SystemClock.elapsedRealtime();}

    synchronized void pause() {
        if (runningSince>=0) {activeBefore+=SystemClock.elapsedRealtime()-runningSince;runningSince=-1;}
    }

    /** Closes the current map (its active time) and starts the next one. */
    synchronized void nextMap() {
        long now=activeMs();
        mapMillis.add(Math.max(0,now-mapStartedAt));
        mapStartedAt=now;
    }

    synchronized long currentMapMs() {return Math.max(0,activeMs()-mapStartedAt);}
    synchronized List<Long> finishedMaps() {return new ArrayList<>(mapMillis);}

    /** Ends and clears the session (the totals were shown to the player first). */
    synchronized void reset() {
        ledger=new FarmingLedger();
        activeBefore=0;runningSince=-1;mapStartedAt=0;mapMillis.clear();pickups=0;
    }

    /** A confirmed pickup, once per tap (unique id). False when the ledger is full. */
    synchronized boolean addLoot(String name,double chaos) {
        boolean added=ledger.add(name+"#"+(++pickups)+"@"+SystemClock.elapsedRealtimeNanos(),name,activeMs(),chaos);
        if (!added) pickups--;
        return added;
    }

    synchronized void setRate(double chaosPerDivine,String label) {
        this.chaosPerDivine=chaosPerDivine;this.rateLabel=label;this.rateAtWall=System.currentTimeMillis();
    }

    synchronized boolean rateFresh(String label) {
        return Double.isFinite(chaosPerDivine) && chaosPerDivine>0 && label.equals(rateLabel) && System.currentTimeMillis()-rateAtWall<3_600_000L;
    }

    /** Divine per hour over the trailing 60 active minutes at each of the last (up to 120) minute marks; NaN where unknown. */
    synchronized double[] curve() {
        long now=activeMs();
        int minutes=(int)Math.min(120,now/60_000L);
        double[] out=new double[minutes];
        for (int i=0;i<minutes;i++) out[i]=ledger.divinePerHour(now-(long)(minutes-1-i)*60_000L,chaosPerDivine);
        return out;
    }
}
