package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

final class StashFlowRulesCheck {
    private static void check(boolean ok,String detail) {if(!ok) throw new AssertionError(detail);}

    public static void main(String[] args) throws Exception {
        // OCR scale: big screenshots are shrunk under PaddleOcr's 4 M pixel limit, small ones untouched
        check(StashFlowRules.ocrScale(1080,2400)==1.0,"1080x2400 as is");
        double big=StashFlowRules.ocrScale(2000,3000);
        check(big<1 && Math.round(2000*big)*Math.round(3000*big)<=4_000_000L,"large shrinks under the limit "+big);
        // lines map back to screenshot pixels
        JSONArray lines=StashFlowRules.lines(Arrays.asList("一般","  ","綢帶","bad"),
            Arrays.asList(new int[]{50,20,100,30},new int[]{1,1,5,5},new int[]{200,20,100,30},new int[]{1,1,0,5}),0.5);
        check(lines.length()==2 && lines.getJSONObject(0).getInt("x")==100 && lines.getJSONObject(0).getInt("w")==200
            && lines.getJSONObject(1).getString("text").equals("綢帶"),"lines "+lines);
        JSONObject options=StashFlowRules.fragmentOptions(1080,2400,lines);
        check(options.getString("mode").equals("fragments") && options.getString("language").equals("zh")
            && options.getJSONObject("client").getInt("cropX")==0 && options.getJSONObject("client").getInt("height")==2400,"options");
        // item text the price core parses
        String text=StashFlowRules.clipboard("希拉克的碎片");
        check(text.startsWith("物品種類: 地圖碎片\n稀有度: 普通\n希拉克的碎片\n") && StashFlowRules.clipboard("a\nb")==null && StashFlowRules.clipboard(" ")==null,"clipboard");
        // preset choice for the bulk exchange
        JSONObject appraised=new JSONObject("{\"active\":\"p2\",\"presets\":[{\"id\":\"p1\"},{\"id\":\"p2\"}]}");
        check("p2".equals(StashMarketAdapter.presetId(appraised)),"active preset");
        appraised.put("active","gone");
        check("p1".equals(StashMarketAdapter.presetId(appraised)),"first preset when active is missing");
        check(StashMarketAdapter.presetId(new JSONObject("{\"presets\":[]}"))==null && StashMarketAdapter.presetId(new JSONObject())==null,"no presets");
        // status text: every scanner status has plain words, ok has none
        check(StashFlowRules.statusText("ok").isEmpty() && StashFlowRules.statusText("not-fragments").contains("碎片頁")
            && StashFlowRules.statusText("weird").contains("weird") && !StashFlowRules.statusText(null).isEmpty(),"status text");
        // quantity steps stay inside 1..99999
        check(StashFlowRules.step(5,-10)==1 && StashFlowRules.step(null,1)==1 && StashFlowRules.step(99_995,10)==99_999 && StashFlowRules.step(7,10)==17,"steps");
        // pricing order: cells with a quantity first, no duplicates, empty cells skipped
        List<StashGridPrices.Cell> cells=new ArrayList<>();
        cells.add(new StashGridPrices.Cell("a","Fragment B","ok",0,0,32,32,null));
        cells.add(new StashGridPrices.Cell("b","Fragment A","ok",40,0,32,32,12));
        cells.add(new StashGridPrices.Cell("c","Fragment A","ok",80,0,32,32,3));
        cells.add(new StashGridPrices.Cell("d","Fragment C","empty",120,0,32,32,null));
        cells.add(new StashGridPrices.Cell("e",null,"unknown-item",160,0,32,32,null));
        check(StashFlowRules.namesToPrice(cells).equals(Arrays.asList("Fragment A","Fragment B")),"names "+StashFlowRules.namesToPrice(cells));
        // summary: only cells with quantity and quote count; the rest are unknown
        StashGridPrices.Market market=new StashGridPrices.Market(StashGridPrices.Realm.TAIWAN,"巫影密會");
        long now=1_800_000_000_000L;
        java.util.Map<String,StashGridPrices.Quote> quotes=new java.util.HashMap<>();
        quotes.put("Fragment A",new StashGridPrices.Quote(market,StashGridPrices.Source.OFFICIAL_LISTINGS,2.5,now,4));
        List<StashGridPrices.Valuation> shown=StashGridPrices.value(cells,quotes,market,now);
        StashFlowRules.Summary summary=StashFlowRules.summarize(shown);
        check(shown.size()==4 && summary.priced==2 && summary.unknown==2 && Math.abs(summary.known-37.5)<1e-9,"summary "+summary.text());
        check(summary.text().equals("已知小計 37.5 C｜已估 2 格｜未知 2 格") && StashFlowRules.chaos(1234.5).equals("1,235 C"),"text "+summary.text());
        // league: saved wins; the trade site's pick is the only fallback; nothing is invented
        check("A".equals(StashFlowRules.league(" A ","B")) && "B".equals(StashFlowRules.league("","B")) && StashFlowRules.league(null,"")==null,"league");
        System.out.println("PASS: stash flow rules (OCR lines, scanner options, item text, preset, steps, totals, league)");
    }
}
