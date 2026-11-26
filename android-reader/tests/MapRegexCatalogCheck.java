package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

final class MapRegexCatalogCheck {
    private static void check(boolean ok,String msg) {if (!ok) throw new AssertionError(msg);}
    public static void main(String[] args) throws Exception {
        MapRegexCatalog c=new MapRegexCatalog(Files.newInputStream(Path.of(args[0])));
        check(c.mods.size()==127 && c.find("thorns",MapRegexCatalog.MapType.ALL).size()>=2,"data and English search");
        check(c.find("翠綠荒林",MapRegexCatalog.MapType.ALL).size()==1,"Covens suffix");
        check(!c.find("荊棘",MapRegexCatalog.MapType.ALL).isEmpty(),"Traditional Chinese search");
        check(c.find("",MapRegexCatalog.MapType.NIGHTMARE).stream().allMatch(m->m.nightmare),"nightmare filter");
        check(c.mods.stream().filter(m->m.zhPattern.length()>0 && m.zhPattern.length()<=2).count()>=70,"short CJK codes");
        Map<Integer,MapRegexCatalog.Mode> selection=new LinkedHashMap<>();
        for (MapRegexCatalog.Mod m:c.mods) {
            if (m.enPattern.isEmpty() || m.zhPattern.isEmpty()) continue;
            selection.put(m.id,selection.isEmpty()?MapRegexCatalog.Mode.KEEP:MapRegexCatalog.Mode.EXCLUDE);
            if (selection.size()==2) break;
        }
        check(c.compile(selection,Collections.emptyMap(),false).contains(" !\""),"keep and exclude combined");
        check(!c.compile(selection,Collections.emptyMap(),true).equals(c.compile(selection,Collections.emptyMap(),false)),"language independent");
        for (int minimum:new int[]{0,1,9,10,75,100,142,250,998,999}) {
            Pattern pattern=Pattern.compile("^(?:"+MapRegexCatalog.from(minimum)+")$");
            for (int value=0;value<1000;value++) check(pattern.matcher(Integer.toString(value)).matches()==(value>=minimum),"range "+minimum+" "+value);
        }
        selection.clear();
        for (MapRegexCatalog.Mod m:c.mods) if (!m.zhPattern.isEmpty()) selection.put(m.id,MapRegexCatalog.Mode.KEEP);
        try {
            c.compile(selection,java.util.Collections.singletonMap(MapRegexCatalog.Stat.PACK,300),false);
            throw new AssertionError("oversize regex was accepted");
        } catch (IllegalArgumentException expected) {check(expected.getMessage().contains("250"),"marks limit");}
        System.out.println("PASS: bilingual map catalog, compact codes, numeric ranges and 250-character guard");
    }
}
