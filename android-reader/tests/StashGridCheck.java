package tw.poepocket.reader;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

final class StashGridCheck {
    private static void check(boolean ok,String detail) {if(!ok) throw new AssertionError(detail);}

    public static void main(String[] args) throws Exception {
        long now=1_800_000_000_000L;
        StashGridPrices.Market tw=new StashGridPrices.Market(StashGridPrices.Realm.TAIWAN,"巫影密會");
        StashGridPrices.Market intl=new StashGridPrices.Market(StashGridPrices.Realm.INTERNATIONAL,"Covens");
        JSONObject ninja=new JSONObject("{\"ok\":true,\"league\":\"Covens\",\"prices\":[{\"chaos\":3.5},{\"chaos\":2,\"lowConfidence\":true}]}");
        List<String> names=Arrays.asList("Divine Orb","Chaos Orb");
        Map<String,StashGridPrices.Quote> prices=StashGridPrices.ninja(intl,names,ninja,now);
        check(prices.size()==1&&prices.get("Divine Orb").unit==3.5,"quotes only reliable batch positions");
        check(StashGridPrices.ninja(tw,names,ninja,now).isEmpty(),"never mix realms");
        ninja.put("league","Standard");
        check(StashGridPrices.ninja(intl,names,ninja,now).isEmpty(),"never mix league");
        JSONObject scan=new JSONObject("{\"status\":\"ok\",\"cells\":[{\"id\":\"one\",\"rect\":{\"x\":23,\"y\":8,\"w\":32,\"h\":32},"
            +"\"qty\":1371,\"refName\":\"Divine Orb\",\"status\":\"ok\"},{\"id\":\"two\",\"rect\":{\"x\":60,\"y\":8,\"w\":32,\"h\":32},"
            +"\"qty\":null,\"refName\":null,\"status\":\"unknown-item\"}]}");
        List<StashGridPrices.Cell> cells=StashGridPrices.cells(scan);
        check(cells.get(0).x==23&&cells.get(0).quantity==1371,"pixel coordinates and four digit count");
        List<StashGridPrices.Valuation> show=StashGridPrices.value(cells,prices,intl,now);
        check(StashGridPrices.knownTotal(show)==4798.5&&show.get(1).subtotal()==null,"unknown not counted");
        check(StashGridPrices.knownTotal(StashGridPrices.value(cells,prices,intl,now+StashGridPrices.TTL_MS))==0,"expired price dropped");
        JSONObject bulk=new JSONObject("{\"ok\":true,\"api\":\"bulk\",\"bulk\":[{\"haveTag\":\"chaos\",\"listed\":["
            +"{\"id\":\"1\",\"accountName\":\"a\",\"accountStatus\":\"online\",\"itemAmount\":10,\"exchangeAmount\":40},"
            +"{\"id\":\"2\",\"accountName\":\"a\",\"accountStatus\":\"online\",\"itemAmount\":1,\"exchangeAmount\":0.01},"
            +"{\"id\":\"3\",\"accountName\":\"b\",\"accountStatus\":\"online\",\"itemAmount\":2,\"exchangeAmount\":10},"
            +"{\"id\":\"4\",\"accountName\":\"c\",\"accountStatus\":\"offline\",\"itemAmount\":10,\"exchangeAmount\":1}]}]}");
        StashGridPrices.Quote market=StashMarketAdapter.official(tw,bulk,now);
        check(market.unit==4&&market.samples==2&&market.source==StashGridPrices.Source.OFFICIAL_LISTINGS,"TW chaos per unit and dedupe");
        check(StashGridPrices.listings(tw,Collections.emptyList(),now)==null,"empty response unknown");
        System.out.println("PASS: stash coordinates, pricing scopes, online listings, correction and partial totals");
    }
}
