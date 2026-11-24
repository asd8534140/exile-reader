package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ItemReadout {
    private static final Pattern NUMBER=Pattern.compile("(?<![0-9.])[-+−]?[0-9]+(?:\\.[0-9]+)?");
    private static final Pattern DETAIL=Pattern.compile(
        "(?i)^(?:物品種類|物品类别|稀有度|稀有性|物品等級|物品等级|道具等級|道具等级|插槽|插孔|洞|品質|品质|"
        +"需要|需求|已汙染|已污染|已腐化|能量護盾|能量护盾|護甲|护甲|閃避|闪避|格擋率|物理傷害|元素傷害|"
        +"暴擊率|每秒攻擊次數|武器範圍|item class|rarity|item level|sockets|quality|"
        +"requirements|requires|corrupted|armour|armour rating|evasion|energy shield|"
        +"chance to block|physical damage|elemental damage|critical strike chance|attacks per second|weapon range)"
        +"(?:\\s*[:：]|\\s+|$)");
    private static final Pattern MODIFIER=Pattern.compile(
        "(?i)(增加|減少|减少|附加|獲得|获得|抗性|傷害|伤害|命中|攻擊|攻击|法術|法术|機率|机率|"
        +"迴避|閃避|闪避|穿透|回復|回覆|恢復|恢复|持續|持续|召喚|召唤|天賦|天赋|核心|賦予|赋予|"
        +"increased|reduced|damage|resistance|chance|penetrates|grants|passives|adds|regen|armour|evasion|notable)");

    static final class Range {
        final String observed;
        String min="",max="";
        Range(String observed) {this.observed=observed;}
    }

    static final class Line {
        final String text;
        final List<Range> values;
        boolean checked;

        Line(String text) {
            this.text=text;
            values=new ArrayList<>();
            String normalized=text.replaceAll("(?<=\\d)[-–—](?=\\d)","～");
            Matcher numbers=NUMBER.matcher(normalized);
            while (numbers.find() && values.size()<6) values.add(new Range(numbers.group()));
        }
    }

    final List<String> titles=new ArrayList<>();
    final List<String> details=new ArrayList<>();
    final List<Line> mods=new ArrayList<>();

    static ItemReadout parse(List<String> lines) {
        ItemReadout item=new ItemReadout();
        boolean expectTitle=false;
        boolean bodyStarted=false;
        for (String line : lines) {
            String value=line.trim();
            if (value.isEmpty() || value.matches("[-–—_=·.]+")) continue;
            String classification=value.replaceAll("(?<=\\p{IsHan})\\s+(?=\\p{IsHan})","");
            if (DETAIL.matcher(classification).find()) {
                item.details.add(value);
                expectTitle=classification.matches("(?i)^(?:rarity|稀有度|稀有性).*");
                if (!expectTitle) bodyStarted=true;
            } else if ((expectTitle||!bodyStarted) && item.titles.size()<2 && value.length()<=56
                && !MODIFIER.matcher(classification).find() && !NUMBER.matcher(value).find()
                && value.matches(".*\\p{L}.*")) {
                item.titles.add(value);
                if (item.titles.size()==2) {expectTitle=false;bodyStarted=true;}
            } else {
                bodyStarted=true;
                item.mods.add(new Line(value));
            }
        }
        return item;
    }

    boolean empty() {return titles.isEmpty()&&details.isEmpty()&&mods.isEmpty();}
}
