package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;

/** Reminders: limits, one-shot vs repeat, missed ones fire once, JSON round trip with bad data skipped. */
public final class PetRemindersCheck {
    private static void expect(boolean ok,String what) {if (!ok) throw new AssertionError(what);System.out.println("  ok  "+what);}

    public static void main(String[] args) {
        long t0=1_000_000_000L;
        List<PetReminders.Reminder> list=new ArrayList<>();
        PetReminders.Reminder tea=PetReminders.create("  喝水  ",30,false,true,t0,list);
        list.add(tea);
        PetReminders.Reminder once=PetReminders.create("看倉庫",2,true,false,t0,list);
        list.add(once);
        expect(tea.text.equals("喝水") && tea.dueWall==t0+30*60_000L && once.dueWall==t0+2*3_600_000L,"created with trimmed text and due times");
        for (int[] bad:new int[][]{{0,0},{10081,0},{169,1}}) {
            try {PetReminders.create("x",bad[0],bad[1]==1,false,t0,list);expect(false,"range "+bad[0]);}
            catch (IllegalArgumentException expected) {}
        }
        try {PetReminders.create("",5,false,false,t0,list);expect(false,"empty text");} catch (IllegalArgumentException expected) {}
        try {PetReminders.create("字".repeat(81),5,false,false,t0,list);expect(false,"81 chars");} catch (IllegalArgumentException expected) {}
        expect(true,"bad amounts / empty / too long text refused");
        PetReminders.Tick early=PetReminders.tick(list,t0+10*60_000L);
        expect(early.fired.isEmpty() && early.next.size()==2,"nothing due after 10 minutes");
        // the app was off for 3 hours: the repeat fires ONCE (not 6 times), continues on its 30-minute cadence; the one-shot fires and switches off
        PetReminders.Tick late=PetReminders.tick(list,t0+3*3_600_000L+5*60_000L);
        expect(late.fired.size()==2,"both fire once after a long gap");
        PetReminders.Reminder next=late.next.get(0), done=late.next.get(1);
        expect(next.enabled && next.dueWall>t0+3*3_600_000L+5*60_000L && (next.dueWall-t0)%(30*60_000L)==0,"repeat continues on its original cadence");
        expect(!done.enabled,"one-shot switches itself off");
        expect(PetReminders.tick(late.next,t0+3*3_600_000L+6*60_000L).fired.isEmpty(),"no second firing right after");
        PetReminders.Reminder back=PetReminders.toggled(done,true,t0+4*3_600_000L);
        expect(back.enabled && back.dueWall==t0+6*3_600_000L,"switching on restarts the countdown");
        PetReminders.Reminder renamed=PetReminders.edited(next,"喝點水",30,false,false,t0);
        expect(renamed.id.equals(next.id) && renamed.dueWall==next.dueWall && !renamed.repeat,"text and repeat edits preserve next due time");
        PetReminders.Reminder changed=PetReminders.edited(next,"喝點水",1,true,true,t0);
        expect(changed.dueWall==t0+3_600_000L,"interval changes restart enabled reminders");
        PetReminders.Reminder editedOff=PetReminders.edited(done,"收倉",3,true,true,t0);
        expect(!editedOff.enabled && editedOff.dueWall==done.dueWall,"editing a disabled reminder keeps it disabled");
        expect(!PetReminders.create("another",5,false,false,t0,new ArrayList<>()).id.equals(
            PetReminders.create("another",5,false,false,t0,new ArrayList<>()).id),"IDs remain distinct even in the same millisecond");
        List<PetReminders.Reminder> reread=PetReminders.parse(PetReminders.toJson(late.next));
        expect(reread.size()==2 && reread.get(0).text.equals("喝水") && reread.get(0).repeat && !reread.get(1).enabled,"JSON round trip");
        expect(PetReminders.parse("garbage").isEmpty() && PetReminders.parse("[{\"t\":\"x\",\"n\":0,\"d\":5}]").isEmpty(),"bad data skipped");
        List<PetReminders.Reminder> full=new ArrayList<>();
        for (int i=0;i<PetCompanionRules.MAX_REMINDERS;i++) full.add(PetReminders.create("r"+i,5,false,false,t0,full));
        try {PetReminders.create("one more",5,false,false,t0,full);expect(false,"21st");} catch (IllegalArgumentException expected) {}
        System.out.println("PASS: pet reminders");
    }
}
