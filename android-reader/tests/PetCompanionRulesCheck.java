package tw.poepocket.reader;
final class PetCompanionRulesCheck {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        check(PetCompanionRules.intervalMs(2,true)==7200000);
        check(PetCompanionRules.intervalMs(30,false)==1800000);
        check(PetCompanionRules.nextDue(100,350,100,true)==400);
        check(PetCompanionRules.nextDue(100,99,100,false)==100);
        check(PetCompanionRules.nextDue(100,100,100,false)==-1);
        check(PetCompanionRules.loot("神聖石",200,200).contains("1.00 D"));
        check(PetCompanionRules.loot("物品",Double.NaN,200).contains("待確認"));
        check(PetCompanionRules.loot("物品",50,0).contains("50.0 C"));
        check(PetCompanionRules.chatter(-1).length()>0);
        check(PetCompanionRules.priority(PetCompanionRules.Kind.REMINDER)>PetCompanionRules.priority(PetCompanionRules.Kind.CHAT));
        // 耗電（GPT #7248265048）：沒有聊天、沒有開著的提醒、沒有待說的話 → 不再輪詢；其他情況等到最近的那件事（5～60 秒）
        check(PetCompanionRules.nextTickDelay(false,0,Long.MAX_VALUE,false)==-1);
        check(PetCompanionRules.nextTickDelay(true,30*60_000L,Long.MAX_VALUE,false)==60_000);
        check(PetCompanionRules.nextTickDelay(false,0,12_000,false)==12_000);
        check(PetCompanionRules.nextTickDelay(false,0,-5_000,false)==5_000);
        check(PetCompanionRules.nextTickDelay(false,0,Long.MAX_VALUE,true)==20_000);
        check(PetCompanionRules.nextTickDelay(true,1_000,90_000,false)==5_000);
        java.util.List<PetReminders.Reminder> rs=new java.util.ArrayList<>();
        check(PetReminders.nextDue(rs)==Long.MAX_VALUE);
        rs.add(new PetReminders.Reminder("a","x",5,false,false,false,1000));
        rs.add(new PetReminders.Reminder("b","y",5,false,true,true,5000));
        check(PetReminders.nextDue(rs)==5000);
        System.out.println("PetCompanionRulesCheck OK");
    }
}
