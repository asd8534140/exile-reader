package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONArray;
import org.json.JSONObject;

public final class BuildShoppingCheck {
    private static void check(boolean ok,String why) {if (!ok) throw new AssertionError(why);}

    public static void main(String[] args) throws Exception {
        BuildShopping shop=BuildShopping.load(Files.newInputStream(Path.of(args[0])));
        check(shop.match("我要買正火頭").options.size()==3,"generic RF helmet offers a choice");
        check(shop.match("正火畢業頭").options.size()==2,"endgame separates two socket plans");
        BuildShopping.Match excluded=shop.match("正火頭不要集中");
        check(excluded.options.size()==3,"exclusion keeps preset selection");
        TradeFinder.Plan trap=excluded.options.get(1).plan;
        check(trap.conditions.stream().noneMatch(c->c.id.endsWith("_98") && !c.not),"positive concentrated support removed");
        for (String realm:new String[]{"tw","intl"}) {
            JSONObject query=TradeFinder.request(trap,realm).getJSONObject("query");
            JSONArray stats=query.getJSONArray("stats");
            check(stats.getJSONObject(1).getString("type").equals("not")
                && stats.getJSONObject(1).getJSONArray("filters").getJSONObject(0).getString("id")
                    .equals("explicit.indexable_support_98"),"correct negative trade group on "+realm);
            check(query.getJSONObject("filters").getJSONObject("socket_filters").getJSONObject("filters")
                .getJSONObject("links").getInt("min")==4,"four sockets linked on "+realm);
        }
        BuildShopping.Match cheap=shop.match("台服便宜的正火頭留一後");
        check(cheap.question.isEmpty() && cheap.options.size()==1 && cheap.options.get(0).id.equals("transition"),"cheap transition");
        TradeFinder.Plan plan=cheap.options.get(0).plan;
        check("tw".equals(plan.realm) && plan.conditions.stream().anyMatch(c->c.id.endsWith("empty_suffix_mods") && c.min==1),"same realm and open suffix");
        check(shop.match("international budget RF helmet").options.get(0).plan.realm.equals("intl"),"international English");
        check(shop.match("正火頭 10C 以下").question.contains("10c"),"budget number stays visible for clarification");
        check(shop.match("我要買召喚頭")==null,"other builds fall through");
        BuildShopping.Match shield=shop.match("正火盾");   // round-001: a non-helmet slot is explained, never searched as a plain item
        check(shield!=null && shield.options.isEmpty() && !shield.question.isEmpty(),"other slots get an explanation, no preset");
        System.out.println("BuildShoppingCheck OK");
    }
}
