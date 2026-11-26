package tw.poepocket.reader;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

public final class PetMotionCheck {
    private static void check(boolean good,String message) {if (!good) throw new AssertionError(message);}

    public static void main(String[] args) {
        PetMotion motion=new PetMotion(new Random(14));
        String last="";
        for (int cycle=0;cycle<40;cycle++) {
            Set<String> clips=new HashSet<>();
            for (int action=0;action<9;action++) {
                String next=motion.next();
                check(!last.equals(next) && clips.add(next),"no consecutive or cycle repeats");
                last=next;
            }
            check(clips.contains("walk_in_place") && clips.contains("wave") && clips.contains("tea"),"all rotation clips");
        }
        check(PetMotion.normalize(0)==12 && PetMotion.normalize(180)==90,"frequency range");
        for (int i=0;i<100;i++) {
            long duration=motion.gapMillis(28);
            check(duration>=23_800 && duration<=32_200,"gap jitter");
        }
        PetMotion.Placement top=PetMotion.place(320,240,80,90,228,145,400,720,3);
        check(top.side.equals("above") && top.x+228<=400 && top.y+145<240,"anchored above at right edge");
        PetMotion.Placement bottom=PetMotion.place(0,30,80,90,228,145,400,720,3);
        check(bottom.side.equals("below") && bottom.x==0 && bottom.y>=120,"top edge falls below");
        PetMotion.Placement side=PetMotion.place(680,105,80,90,228,145,760,285,3);
        check(side.side.equals("left") && side.x+228<680 && side.y+145<285,"short landscape keeps pet tappable");
        System.out.println("PASS: rotation order, frequency, above/below and landscape placement");
    }
}
