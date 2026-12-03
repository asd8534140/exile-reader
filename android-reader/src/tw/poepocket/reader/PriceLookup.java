package tw.poepocket.reader;

import org.json.JSONObject;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

final class PriceLookup {
    static final String CURRENT_LEAGUE="Covens";

    final String name;
    final String english;
    final String type;
    final int links;
    final boolean corrupted;
    final boolean itemText;

    private PriceLookup(String name,String english,String type,int links,boolean corrupted,boolean itemText) {
        this.name=name;this.english=english;this.type=type;
        this.links=links;this.corrupted=corrupted;this.itemText=itemText;
    }

    static PriceLookup detected(String name,String english,String type,int links,boolean corrupted) {
        return new PriceLookup(name,english,type,links,corrupted,false);
    }

    android.os.Bundle resultData() {
        android.os.Bundle data=new android.os.Bundle();
        data.putString("name",name);
        data.putString("english",english);
        data.putString("type",type);
        data.putInt("links",links);
        data.putBoolean("corrupted",corrupted);
        return data;
    }

    static PriceLookup fromBundle(android.os.Bundle data) {
        return detected(data.getString("name",""),data.getString("english",""),data.getString("type",""),
            data.getInt("links"),data.getBoolean("corrupted"));
    }

    static PriceLookup from(String input) {
        String[] lines=input.trim().split("\\r?\\n");
        String name=lines[0];
        String base="";
        String rarity="";
        for (int i=0;i<lines.length;i++) {
            String row=lines[i].trim();
            if (row.matches("(?i)^(?:rarity|稀有度|稀有性)\\s*[:：].*") && i+1<lines.length) {
                rarity=row.replaceFirst("^.*?[:：]\\s*","");
                name=lines[i+1].trim();
                if (i+2<lines.length && !lines[i+2].startsWith("---")) base=lines[i+2].trim();
                break;
            }
        }
        if (rarity.matches("(?i)rare|magic|稀有|魔法") && !base.isEmpty()) name=base;
        name=name.replaceAll("(?i)查價|查价|物價|物价|多少錢|多少钱|值多少|報價|报价|售價|售价|market price","")
            .replaceAll("[?？!！]","").trim();
        boolean corrupted=input.matches("(?ims).*(?:^|\\n)\\s*(?:已腐化|已汙染|已污染|corrupted)\\s*(?:\\n|$).*");
        int links=0;
        for (String line : lines) {
            if (!line.matches("(?i)^\\s*(?:Sockets|插槽|洞)\\s*[:：].*")) continue;
            for (String group : line.replaceFirst("^.*?[:：]","").trim().split("\\s+")) {
                links=Math.max(links,group.split("-").length);
            }
        }
        String wanted=Poedb.norm(name);
        if (wanted.matches("火袍|火衣|烈炎之袍|烈焰之袍|cloakofflame")) {
            return new PriceLookup("烈炎之袍","Cloak of Flame","UniqueArmour",links,corrupted,!rarity.isEmpty());
        }
        String english=name.matches("(?i)[a-z0-9 .’'\\-]{2,120}")?name:"";
        String type="";
        for (Poedb.Entry entry : Poedb.localCatalog(name)) {
            if (!ReaderTerms.exact(entry,wanted) || entry.slug.contains(":")) continue;
            if (entry.category.equals("命運卡")) type="DivinationCard";
            if (entry.category.equals("傳奇飾品")) type="UniqueAccessory";
            if (entry.slug.matches("[A-Za-z][A-Za-z0-9_'\\-]*(?:_[A-Za-z0-9_'\\-]+)*")) {
                english=entry.slug.replace('_',' ');
                name=entry.name;
            }
            break;
        }
        if (type.isEmpty() && input.matches("(?is).*(body armou?r|胸甲|身體護甲|身體防具|頭盔|鞋子|手套).*")
            && rarity.matches("(?i)unique|傳奇")) type="UniqueArmour";
        return new PriceLookup(name,english,type,links,corrupted,!rarity.isEmpty());
    }

    String officialUrl(boolean taiwan,String league) {
        try {return official(taiwan,league);}
        catch (org.json.JSONException error) {throw new IllegalArgumentException(error);}
    }

    private String official(boolean taiwan,String league) throws org.json.JSONException {
        JSONObject filters=new JSONObject();
        if (links>=5) filters.put("socket_filters",new JSONObject().put("filters",
            new JSONObject().put("links",new JSONObject().put("min",links).put("max",links))));
        JSONObject misc=new JSONObject();
        if (itemText) misc.put("corrupted",new JSONObject().put("option",Boolean.toString(corrupted)));
        // 傳奇：只查普通版（交易站穢生欄位 mutated，見 TradeStatus.foulborn）
        if (type.startsWith("Unique")) misc.put("mutated",new JSONObject().put("option","false"));
        if (misc.length()>0) filters.put("misc_filters",new JSONObject().put("filters",misc));
        String item=taiwan||english.isEmpty()?name:english;
        JSONObject query=new JSONObject().put("status",new JSONObject().put("option",TradeStatus.option()))
            .put("term",item);
        if (!type.isEmpty()) query.put("name",item).remove("term");
        if (filters.length()>0) query.put("filters",filters);
        JSONObject body=new JSONObject().put("query",query).put("sort",new JSONObject().put("price","asc"));
        return "https://"+(taiwan?"pathofexile.tw":"www.pathofexile.com")+"/trade/search/"
            +encode(league)+"?q="+encode(body.toString());
    }

    String ninja(String league) {
        String url="https://poe.ninja/zh-tw/poe1/economy/"+encode(league.toLowerCase(java.util.Locale.ROOT));
        if ("Cloak of Flame".equals(english) && (links==5 || links==6) && !corrupted) {
            return url+"/unique-armours/cloak-of-flame-scholars-robe-"+links+"l";
        }
        if ("Cloak of Flame".equals(english)) return url+"/unique-armours?name="+encode(english);
        if ("DivinationCard".equals(type)) return url+"/divination-cards?name="+encode(english);
        if ("UniqueAccessory".equals(type)) return url+"/unique-accessories?name="+encode(english);
        return url+"?name="+encode(english.isEmpty()?name:english);
    }

    private static String encode(String value) {
        try {return URLEncoder.encode(value,StandardCharsets.UTF_8.name()).replace("+","%20");}
        catch (java.io.UnsupportedEncodingException impossible) {throw new AssertionError(impossible);}
    }
}
