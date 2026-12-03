package tw.poepocket.reader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Display names and effects keyed by the pinned LUT's zero-based global effect identifiers. */
final class TimelessLocale {
    static final String ASSET="timeless/effects-330-cmn-Hant.json";

    static final class Effect {
        final int code;
        final String key,english,name;
        final List<String> lines;
        Effect(int code,String key,String english,String name,List<String> lines) {
            this.code=code;this.key=key;this.english=english;this.name=name;this.lines=Collections.unmodifiableList(lines);
        }
        String label() {return name.isEmpty()?lines.get(0):name;}
    }

    private static final class JewelNames {
        final String name;
        final Map<Integer,String> conquerors;
        JewelNames(String name,Map<Integer,String> conquerors) {this.name=name;this.conquerors=conquerors;}
    }

    private final Map<Integer,Effect> effects=new LinkedHashMap<>();
    private final Map<TimelessLut.Jewel,JewelNames> jewels=new EnumMap<>(TimelessLut.Jewel.class);

    private TimelessLocale(JSONObject data) throws JSONException,IOException {
        if (data.getInt("schema")!=1 || !TimelessLut.REVISION.equals(data.getString("revision"))
            || !"cmn-Hant".equals(data.getString("locale"))) throw new IOException("永恆珠寶譯名版本不符");
        JSONArray rows=data.getJSONArray("effects");
        if (rows.length()!=278) throw new IOException("永恆珠寶效果資料不完整");
        for (int i=0;i<rows.length();i++) {
            JSONArray row=rows.getJSONArray(i);
            int code=row.getInt(0);
            JSONArray texts=row.getJSONArray(4);
            List<String> description=new ArrayList<>();
            for (int j=0;j<texts.length();j++) description.add(texts.getString(j));
            if (code<0 || description.isEmpty() || effects.put(code,new Effect(code,row.getString(1),row.getString(2),
                    row.getString(3),description))!=null) throw new IOException("永恆珠寶效果資料格式不符");
        }
        JSONObject metadata=data.getJSONObject("jewels");
        for (TimelessLut.Jewel jewel:TimelessLut.Jewel.values()) {
            JSONArray row=metadata.getJSONArray(jewel.name());
            JSONArray people=row.getJSONArray(1);
            if (people.length()!=3) throw new IOException("永恆珠寶人物資料不完整");
            Map<Integer,String> conquerors=new LinkedHashMap<>();
            for (int i=0;i<people.length();i++) {
                JSONArray person=people.getJSONArray(i);
                int code=person.getInt(0);
                if (!effects.containsKey(code) || conquerors.put(code,person.getString(1))!=null) {
                    throw new IOException("永恆珠寶人物資料格式不符");
                }
            }
            jewels.put(jewel,new JewelNames(row.getString(0),Collections.unmodifiableMap(conquerors)));
        }
    }

    static TimelessLocale load(InputStream input) throws IOException {
        try (InputStream in=input; ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] chunk=new byte[4096];
            for (int n;(n=in.read(chunk))!=-1;) {
                if (bytes.size()+n>128_000) throw new IOException("永恆珠寶資料太大");
                bytes.write(chunk,0,n);
            }
            return new TimelessLocale(new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8)));
        } catch (JSONException bad) {throw new IOException("永恆珠寶資料格式不符",bad);}
    }

    Effect effect(int globalCode) {return effects.get(globalCode);}
    String jewelName(TimelessLut.Jewel jewel) {return jewels.get(jewel).name;}
    Map<Integer,String> conquerors(TimelessLut.Jewel jewel) {return jewels.get(jewel).conquerors;}

    /** Keep every matching code. A localized term can represent both an addition and a replacement. */
    List<Effect> search(String text) {
        String term=fold(text);
        List<Effect> matches=new ArrayList<>();
        if (term.isEmpty()) return matches;
        for (Effect effect:effects.values()) {
            if (fold(effect.label()).contains(term) || fold(effect.english).contains(term)
                || fold(effect.key).contains(term) || effect.lines.stream().anyMatch(line->fold(line).contains(term))) {
                matches.add(effect);
            }
        }
        return matches;
    }

    private static String fold(String value) {
        return value==null?"":Normalizer.normalize(value,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("\\s+","");
    }
}
