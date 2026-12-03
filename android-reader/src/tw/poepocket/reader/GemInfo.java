package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** 寶石基本資料（assets/itemdb/gem-info.tsv，PoB Gems.lua 產生）：顏色、主動／輔助、標籤、最高等級。沒有的寶石回 null，不編造。 */
final class GemInfo {
    final String name;
    final char color;          // R G B W
    final boolean support;
    final String tags;         // 中文標籤（逗號）
    final int maxLevel;
    private GemInfo(String name,char color,boolean support,String tags,int maxLevel) {
        this.name=name;this.color=color;this.support=support;this.tags=tags;this.maxLevel=maxLevel;
    }

    private static final String[][] TAGS={
        {"Spell","法術"},{"Attack","攻擊"},{"AoE","範圍"},{"Projectile","投射物"},{"Fire","火焰"},{"Cold","冰冷"},{"Lightning","閃電"},
        {"Chaos","混沌"},{"Physical","物理"},{"Minion","召喚物"},{"Duration","持續時間"},{"Aura","光環"},{"Curse","詛咒"},{"Mark","印記"},
        {"Movement","移動"},{"Warcry","戰吼"},{"Support","輔助"},{"Melee","近戰"},{"Bow","弓"},{"Strike","打擊"},{"Channelling","吟唱"},
        {"Trigger","觸發"},{"Guard","守衛"},{"Totem","圖騰"},{"Trap","陷阱"},{"Mine","地雷"},{"Critical","暴擊"},{"Brand","烙印"},
        {"Vaal","瓦爾"},{"Herald","預兆"},{"Banner","旗幟"},{"Orb","球體"},{"Slam","重擊"},{"Stance","姿態"},{"Nova","新星"},
        {"Travel","旅行"},{"Link","連結"},{"Blessing","祝福"},{"Golem","魔像"},{"Chaining","連鎖"},{"Meta","複合"},{"Exceptional","特殊"},
        {"Nova","新星"},{"Arcane","奧術"},{"Detonator","引爆"},{"Remote Mine","遠端地雷"},{"Sustained","持續"},{"Cascadable","連續"},
        {"Retaliation","反擊"},{"Offering","祭品"},{"Aura","光環"},{"Totem","圖騰"},{"Lightning","閃電"},{"Blessing","祝福"}};

    private static Map<String,GemInfo> byName;

    static synchronized GemInfo find(android.content.Context context,String english) {
        if (byName==null) {
            byName=new HashMap<>();
            try (BufferedReader in=new BufferedReader(new InputStreamReader(AssetStreams.text(context.getAssets().open("itemdb/gem-info.tsv")),StandardCharsets.UTF_8))) {
                for (String line;(line=in.readLine())!=null;) {
                    if (line.startsWith("#")) continue;
                    String[] c=line.split("\t",-1);
                    if (c.length<5) continue;
                    int max=20;
                    try {max=Integer.parseInt(c[4].trim());} catch (NumberFormatException ignored) {}
                    byName.put(c[0].toLowerCase(Locale.ROOT),new GemInfo(c[0],c[1].isEmpty()?'W':c[1].charAt(0),"S".equals(c[2]),zhTags(c[3]),max));
                }
            } catch (IOException | RuntimeException ignored) {}
        }
        return english==null?null:byName.get(english.toLowerCase(Locale.ROOT).trim());
    }

    private static String zhTags(String english) {
        StringBuilder out=new StringBuilder();
        for (String tag:english.split(",")) {
            String zh=tag.trim();
            for (String[] pair:TAGS) if (pair[0].equalsIgnoreCase(zh)) {zh=pair[1];break;}
            if (zh.isEmpty()) continue;
            out.append(out.length()==0?"":"、").append(zh);
        }
        return out.toString();
    }

    int argb() {
        switch (color) {
            case 'R': return 0xFFFF7A7A;
            case 'G': return 0xFF86E07A;
            case 'B': return 0xFF7DB4FF;
            default: return 0xFFE9E3D4;
        }
    }

    String colorName() {
        switch (color) {
            case 'R': return "紅（力量）";
            case 'G': return "綠（敏捷）";
            case 'B': return "藍（智慧）";
            default: return "白";
        }
    }
}
