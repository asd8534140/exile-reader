package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class EquipmentHints {
    final Map<String,List<int[]>> rareBands=new HashMap<>();
    final Map<String,String> gems=new HashMap<>(),gemChinese=new HashMap<>();
    final Map<String,String> categories=new HashMap<>();
    final Map<String,List<Mod>> signatures=new HashMap<>();
    private static final Map<String,String> TYPES=new HashMap<>();
    static {
        TYPES.put("長杖","Staff"); TYPES.put("staff","Staff");
        TYPES.put("戰杖","Warstaff"); TYPES.put("warstaff","Warstaff");
        TYPES.put("胸甲","Body Armour"); TYPES.put("bodyarmour","Body Armour");
        TYPES.put("戒指","Ring"); TYPES.put("ring","Ring");
        TYPES.put("弓","Bow"); TYPES.put("bow","Bow");
        TYPES.put("盾牌","Shield"); TYPES.put("shield","Shield");
    }

    EquipmentHints() {}

    EquipmentHints(InputStream bases,InputStream uniques) throws IOException {
        try (BufferedReader input=reader(bases)) {
            for (String row;(row=input.readLine())!=null;) {
                String[] fields=row.split("\t",-1);
                if (fields.length==2) categories.put(fields[0],fields[1]);
            }
        }
        try (BufferedReader input=reader(uniques)) {
            for (String row;(row=input.readLine())!=null;) {
                String[] fields=row.split("\t",-1);
                if (fields.length>=5) signatures.computeIfAbsent(fields[0],key->new ArrayList<>()).add(new Mod(fields));
            }
        }
    }

    EquipmentHints loadGems(InputStream data) throws IOException {
        try (BufferedReader input=reader(data)) {
            for (String row;(row=input.readLine())!=null;) {
                String[] fields=row.split("\t",-1);
                if (fields.length!=3) continue;
                gems.put(fields[1],fields[2]);
                if (fields[0].equals("cmn-Hant")) gemChinese.put(fields[2],fields[1]);
            }
        }
        return this;
    }

    EquipmentHints loadRare(InputStream bands) throws IOException {
        try (BufferedReader input=reader(bands)) {
            for (String row;(row=input.readLine())!=null;) {
                String[] fields=row.split("\t",-1);
                if (fields.length==5) rareBands.computeIfAbsent(fields[0]+"\t"+fields[1],key->new ArrayList<>())
                    .add(new int[]{Integer.parseInt(fields[2]),Integer.parseInt(fields[3]),Integer.parseInt(fields[4])});
            }
        }
        return this;
    }

    void assessRare(String category,String level,ItemEvidence.Affix affix) {
        boolean natural=affix.ids.stream().anyMatch(id->id.startsWith("explicit."));
        if (!natural || affix.category.equals("fractured") || affix.observed.size()!=1) return;
        int limit;
        try {limit=Integer.parseInt(level);} catch (NumberFormatException ignored) {return;}
        double value=Double.parseDouble(affix.observed.get(0).replace('−','-'));
        boolean known=false, allowed=false;
        for (String id:affix.ids) {
            List<int[]> bands=rareBands.get(category+"\t"+id);
            if (bands==null) continue;
            known=true;
            for (int[] band:bands) if (limit>=band[0] && value>=band[1] && value<=band[2]) allowed=true;
        }
        if (known) affix.rangeNote=allowed?"符合已收錄自然詞綴範圍 · 仍需核對":"超出已收錄自然詞綴範圍 · 檢查物等、特殊來源或原圖";
    }

    private static BufferedReader reader(InputStream stream) {
        return new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8));
    }

    boolean isType(String key) {return !categories.isEmpty() && TYPES.containsKey(key);}

    String category(List<String> lines) {
        Set<String> found=new HashSet<>();
        for (String line:lines) {
            String label=line.trim().toLowerCase(Locale.ROOT).replaceFirst("^(?:item class|物品種類)\\s*[:：]\\s*","")
                .replaceAll("\\s+","");
            if (TYPES.containsKey(label)) found.add(TYPES.get(label));
        }
        return found.size()==1?found.iterator().next():"";
    }

    static final class Mod {
        final String ref, label, source;
        final Integer min,max;
        Mod(String[] fields) {
            ref=fields[1]; label=fields[2];
            source=fields.length>5?fields[5]:"";
            min=fields[3].equals("-")?null:Integer.valueOf(fields[3]);
            max=fields[4].equals("-")?null:Integer.valueOf(fields[4]);
        }
        String display() {
            if (min==null) return label+"（資料庫詞綴，數值依原圖）";
            return !min.equals(max)?label+"（資料庫範圍 "+min+"～"+max+"，實際數值待核對）":
                label+"（一般版本固定）";
        }
    }
}
