package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** PoE1 stash highlighting. Each preset uses the same ID in both client languages. */
final class MapRegex {
    static final int LIMIT = 250;
    static final String VERSION = "3.30";

    static final class Mod {
        final String id, name, zh, en;
        Mod(String id, String name, String zh, String en) {
            this.id=id;
            this.name=name;
            this.zh=zh;
            this.en=en;
        }
        String text(boolean english) {return english ? en : zh;}
    }

    // Minimal identifying segments, deliberately independent of tier-dependent numeric rolls.
    static final List<Mod> MODS = Collections.unmodifiableList(Arrays.asList(
        new Mod("no_regeneration","無法自然回復","不能回復生命","cannot Regenerate Life"),
        new Mod("no_leech","無法偷取","無法被偷取","cannot be Leeched"),
        new Mod("physical_thorns","物理棘刺","物理棘刺","Physical Thorns"),
        new Mod("elemental_thorns","元素棘刺","元素棘刺","Elemental Thorns"),
        new Mod("no_attack_block","無法格擋攻擊","不能格擋攻擊傷害","cannot Block Attack Damage")
    ));

    /**
     * Included terms must all match. An excluded term matching any alternative rejects the item.
     * User phrases are always literal, so a number range or parentheses cannot change the pattern.
     */
    static String build(List<String> include,List<String> exclude) {
        Set<String> yes=patterns(include), no=patterns(exclude);
        if (!Collections.disjoint(yes,no)) throw new IllegalArgumentException("同一個詞綴同時要保留和排除。");
        List<String> parts=new ArrayList<>();
        for (String word:yes) parts.add("\""+word+"\"");
        if (!no.isEmpty()) parts.add("!\""+String.join("|",no)+"\"");
        String result=String.join(" ",parts);
        if (result.length()>LIMIT) {
            throw new IllegalArgumentException("結果有 "+result.length()+" 字元，超過 "+LIMIT+" 字元上限。");
        }
        return result;
    }

    private static Set<String> patterns(List<String> phrases) {
        Set<String> result=new LinkedHashSet<>();
        for (String phrase:phrases) {
            String value=phrase.trim();
            if (value.isEmpty()) continue;
            StringBuilder escaped=new StringBuilder();
            for (int i=0;i<value.length();i++) {
                char ch=value.charAt(i);
                if (ch=='"' || Character.isISOControl(ch)) {
                    throw new IllegalArgumentException("詞綴文字不可含雙引號或控制字元。");
                }
                if ("\\.^$|?*+()[]{}".indexOf(ch)>=0) escaped.append('\\');
                escaped.append(ch);
            }
            result.add(escaped.toString());
        }
        return result;
    }

    private MapRegex() {}
}
