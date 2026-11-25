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
        System.out.println("PetCompanionRulesCheck OK");
    }
}
