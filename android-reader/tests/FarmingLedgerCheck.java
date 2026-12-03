package tw.poepocket.reader;
final class FarmingLedgerCheck {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static void near(double a,double b){check(Math.abs(a-b)<0.000001);}
    public static void main(String[] args){
        FarmingLedger l=new FarmingLedger();
        check(l.add("a","神聖石",0,200));
        check(!l.add("a","神聖石",1000,200));
        check(l.add("b","通貨",1_800_000,10));
        near(l.totalChaos(1_800_000),210);
        check(l.details(20,1_800_000).size()==1);
        near(l.divinePerHour(1_800_000,200),2.1);
        near(l.divinePerHour(3_600_001,200),0.05);
        check(Double.isNaN(l.divinePerHour(1000,200)));
        check(Double.isNaN(l.divinePerHour(1_800_000,0)));
        System.out.println("FarmingLedgerCheck OK");
    }
}
