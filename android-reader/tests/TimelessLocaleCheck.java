package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONArray;
import org.json.JSONObject;

public final class TimelessLocaleCheck {
    private static void check(boolean ok,String why) {if (!ok) throw new AssertionError(why);}

    public static void main(String[] args) throws Exception {
        TimelessLocale names=TimelessLocale.load(Files.newInputStream(Path.of(args[0])));
        JSONArray tables=new JSONObject(Files.readString(Path.of(args[1]))).getJSONArray("codes");
        int matches=0;
        for (int i=0;i<tables.length();i++) {
            JSONArray table=tables.getJSONArray(i);
            for (int j=0;j<table.length();j++) {
                int code=table.getJSONArray(j).getInt(1);
                TimelessLocale.Effect entry=names.effect(code);
                check(entry!=null && entry.lines.stream().allMatch(text->text.matches(".*[一-龥].*")),"localized effect "+code);
                matches++;
            }
        }
        check(matches==278,"complete six-type code coverage");
        check(names.effect(337).label().equals("神聖血肉"),"official keystone");
        check(names.effect(437).lines.get(0).contains("150") && names.effect(437).lines.get(0).contains("5%"),"real PoB Militant Faith effect id");
        check(names.effect(497).lines.get(1).contains("保護未破損"),"Heroic Ward condition follows pinned PoB");
        check(names.effect(65)!=null && names.effect(65).code!=names.effect(337).code,"code namespaces stay distinct");
        check(names.search("奉獻").stream().anyMatch(e->e.code==437) && names.search("Martyr's Might").stream().anyMatch(e->e.code==437),"bilingual reverse input");
        check(names.effect(999)==null && names.search("").isEmpty(),"unknown IDs stay unknown");
        check(names.jewelName(TimelessLut.Jewel.HEROIC_TRAGEDY).equals("英勇的悲劇")
            && names.conquerors(TimelessLut.Jewel.ELEGANT_HUBRIS).get(445).equals("卡斯皮羅"),"localized title and conqueror");
        System.out.println("TimelessLocaleCheck OK, "+matches+" localized codes");
    }
}
