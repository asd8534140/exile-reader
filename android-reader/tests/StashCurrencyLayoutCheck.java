package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;

public final class StashCurrencyLayoutCheck {
    private static void check(boolean ok,String why) {if (!ok) throw new AssertionError(why);}

    public static void main(String[] args) throws Exception {
        int[] icon=new int[192];
        for (int i=0;i<icon.length;i++) icon[i]=i;
        StashCurrencyLayout first=new StashCurrencyLayout(2400,1080,"tw");
        first.add(170,200,55,55,"Divine Orb",icon);
        try {first.add(174,200,55,55,"Chaos Orb",icon);throw new AssertionError("overlapping slot accepted");}
        catch (IllegalArgumentException expected) {}
        try {first.add(2380,200,55,55,"Chaos Orb",icon);throw new AssertionError("out of bounds accepted");}
        catch (IllegalArgumentException expected) {}
        try {first.add(290,200,55,55,"Chaos Orb",new int[192]);throw new AssertionError("blank icon accepted");}
        catch (IllegalArgumentException expected) {}
        StashCurrencyLayout restored=new StashCurrencyLayout(2400,1080,"tw");
        restored.restore(first.stored());
        check(restored.size()==1 && restored.slot(0).getString("pinned").equals("Divine Orb"),"round trip");
        check(restored.options().getJSONObject("client").getInt("width")==2400,"client dimensions");
        check(!restored.key().equals(new StashCurrencyLayout(2400,1080,"intl").key()),"realm scoped");
        check(!restored.key().equals(new StashCurrencyLayout(1080,2400,"tw").key()),"dimensions scoped");
        restored.remove(0);
        check(restored.size()==0,"delete");
        restored.restore("[{\"x\":-100},{}]");
        check(restored.size()==0,"bad records discarded");
        java.util.Map<String,String> names=StashFlowRules.currencyNames(Files.newInputStream(Path.of(args[0])));
        check("混沌石".equals(names.get("Chaos Orb")) && "神聖石".equals(names.get("Divine Orb")),"localized catalog");
        check(!names.containsKey("Awakening Fragment"),"fragment catalog is separate");
        check(StashFlowRules.currencyClipboard(names.get("Divine Orb")).contains("稀有度: 通貨"),"currency parser category");
        System.out.println("StashCurrencyLayoutCheck OK, "+names.size()+" currency items");
    }
}
