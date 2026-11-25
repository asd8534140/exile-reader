package tw.poepocket.reader;

import org.json.JSONObject;
import java.util.HashMap;
import java.util.Map;

/** Pairing www.pathofexile.com and pathofexile.tw /api/trade/data/* by id (shapes of the official API). */
public final class TradeZhCheck {
    public static void main(String[] args) throws Exception {
        JSONObject intlStats=new JSONObject("{result:[{id:'pseudo',label:'Pseudo',entries:[{id:'pseudo.pseudo_total_life',text:'+# total maximum Life',type:'pseudo'}]},"
            +"{id:'explicit',label:'Explicit',entries:[{id:'explicit.stat_3299347043',text:'+# to maximum Life',type:'explicit'},{id:'explicit.only_intl',text:'Only on intl',type:'explicit'}]}]}");
        JSONObject twStats=new JSONObject("{result:[{id:'pseudo',label:'偽屬性',entries:[{id:'pseudo.pseudo_total_life',text:'+# 最大生命',type:'pseudo'}]},"
            +"{id:'explicit',label:'外顯',entries:[{id:'explicit.stat_3299347043',text:'+# 最大生命',type:'explicit'}]}]}");
        JSONObject intlStatic=new JSONObject("{result:[{id:'Currency',label:'Currency',entries:[{id:'divine',text:'Divine Orb'},{id:'chaos',text:'Chaos Orb'}]}]}");
        JSONObject twStatic=new JSONObject("{result:[{id:'Currency',label:'通貨',entries:[{id:'divine',text:'神聖石'},{id:'chaos',text:'混沌石'}]}]}");
        JSONObject intlFilters=new JSONObject("{result:[{id:'type_filters',title:'Type Filters',filters:[{id:'rarity',text:'Item Rarity',option:{options:[{id:null,text:'Any'},{id:'unique',text:'Unique'}]}}]}]}");
        JSONObject twFilters=new JSONObject("{result:[{id:'type_filters',title:'類型篩選',filters:[{id:'rarity',text:'物品稀有度',option:{options:[{id:null,text:'任何'},{id:'unique',text:'傳奇'}]}}]}]}");
        Map<String,String> exact=new HashMap<>(), pattern=new HashMap<>();
        TradeZh.pairStats(intlStats,twStats,exact,pattern);
        TradeZh.pairStatic(intlStatic,twStatic,exact);
        TradeZh.pairFilters(intlFilters,twFilters,exact);
        expect("+# 最大生命".equals(pattern.get("+# to maximum Life")),"stat by id "+pattern);
        expect("+# 最大生命".equals(pattern.get("+# total maximum Life")),"pseudo stat");
        expect("偽屬性".equals(exact.get("Pseudo")) && "外顯".equals(exact.get("Explicit")),"stat group labels");
        expect(!exact.containsKey("Only on intl") && !pattern.containsKey("Only on intl"),"id missing on 台服 → stays English");
        expect("神聖石".equals(exact.get("Divine Orb")) && "通貨".equals(exact.get("Currency")),"currency");
        expect("類型篩選".equals(exact.get("Type Filters")) && "物品稀有度".equals(exact.get("Item Rarity")),"filter titles");
        expect("傳奇".equals(exact.get("Unique")) && "任何".equals(exact.get("Any")),"filter options");
        System.out.println("PASS: trade 中文化 dictionary pairs both official APIs by id");
    }

    private static void expect(boolean ok,String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok  "+what.split(" ")[0]);
    }
}
