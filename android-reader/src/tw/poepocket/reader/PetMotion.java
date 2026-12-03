package tw.poepocket.reader;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Local animation schedule. A full shuffled set is used before any special action repeats. */
final class PetMotion {
    static final int MIN_SECONDS=12, MAX_SECONDS=90, DEFAULT_SECONDS=28;
    private final Random random;
    private static final List<String> MAID=Arrays.asList("breathe","blink","wave","tea",
        "stretch","look_around","reading","yawn");
    private final List<String> actions=new java.util.ArrayList<>(MAID);
    private int cursor=actions.size();
    private String last;

    PetMotion(Random random) {this.random=random;}

    void setExtras(List<String> clips) {
        actions.clear();
        actions.addAll(clips.isEmpty()?MAID:clips);
        cursor=actions.size();
        last=null;
    }

    String next() {
        if (cursor>=actions.size()) {
            Collections.shuffle(actions,random);
            if (actions.size()>1 && actions.get(0).equals(last)) Collections.swap(actions,0,1);
            cursor=0;
        }
        last=actions.get(cursor++);
        return last;
    }

    long gapMillis(int seconds) {
        return Math.round(normalize(seconds)*1000*(0.85+0.30*random.nextDouble()));
    }

    static final class Placement {
        final int x,y,pointer;
        final String side;
        Placement(int x,int y,int pointer,String side) {this.x=x;this.y=y;this.pointer=pointer;this.side=side;}
    }

    /** Coordinates are relative to the safe screen area. Side placement keeps the pet tappable on short screens. */
    static Placement place(int x,int head,int petWidth,int petHeight,int width,int height,
                           int safeWidth,int safeHeight,int gap) {
        int center=x+petWidth/2;
        int left=PetMath.clamp(center-width/2,0,Math.max(0,safeWidth-width));
        int above=head-height-gap, below=head+petHeight+gap;
        int pointer=PetMath.clamp((center-left)*100/width,5,95);
        if (above>=0) return new Placement(left,above,pointer,"above");
        if (below+height<=safeHeight) return new Placement(left,below,pointer,"below");
        int top=PetMath.clamp(head+petHeight/2-height/2,0,Math.max(0,safeHeight-height));
        int vertical=PetMath.clamp((head+petHeight/2-top)*100/height,8,92);
        if (x-width-gap>=0) return new Placement(x-width-gap,top,vertical,"left");
        if (x+petWidth+gap+width<=safeWidth) return new Placement(x+petWidth+gap,top,vertical,"right");
        return new Placement(left,PetMath.clamp(below,0,Math.max(0,safeHeight-height)),pointer,"below");
    }

    static int normalize(int seconds) {return Math.max(MIN_SECONDS,Math.min(MAX_SECONDS,seconds));}
}
