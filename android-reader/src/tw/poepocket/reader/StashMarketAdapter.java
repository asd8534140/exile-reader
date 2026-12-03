package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Drives the existing price core without overriding any of its trade policies. Use on the UI thread. */
final class StashMarketAdapter {
    interface Done {void result(Map<String,StashGridPrices.Quote> quotes);}

    static final class Item {
        final String refName, clipboard;
        /** clipboard is a known official parseable item description, not OCR guesswork. */
        Item(String refName,String clipboard) {this.refName=refName;this.clipboard=clipboard;}
    }

    // A separate engine prevents changing the active single-item appraisal session.
    private final AppraiserEngine engine;
    private final Map<String,StashGridPrices.Quote> cache=new HashMap<>();
    private final Map<String,Long> lastAttempt=new HashMap<>();
    private static final long RETRY_DELAY=60_000L;
    private int generation;

    StashMarketAdapter(AppraiserEngine dedicatedEngine) {engine=dedicatedEngine;}

    void cancel() {generation++;}

    void quote(StashGridPrices.Market market,List<Item> items,Done done) {
        int token=++generation;
        long now=System.currentTimeMillis();
        cache.values().removeIf(q->now<q.at || now-q.at>=StashGridPrices.TTL_MS);
        lastAttempt.values().removeIf(at->now<at || now-at>=RETRY_DELAY);
        Map<String,StashGridPrices.Quote> prices=new HashMap<>();
        List<Item> missing=new ArrayList<>();
        LinkedHashSet<String> seen=new LinkedHashSet<>();
        for (Item item:items) {
            if (item.refName==null || item.refName.isEmpty() || !seen.add(item.refName)) continue;
            StashGridPrices.Quote saved=cache.get(key(market,item.refName));
            if (saved!=null && saved.fresh(market,now)) prices.put(item.refName,saved);
            else if (!lastAttempt.containsKey(key(market,item.refName))) missing.add(item);
        }
        if (missing.isEmpty()) {done.result(prices); return;}
        if (market.realm==StashGridPrices.Realm.TAIWAN) {
            // Limit one manual action; a later request advances through the unquoted cells.
            taiwan(market,missing.subList(0,Math.min(8,missing.size())),0,token,prices,done);
        } else {
            List<String> names=new ArrayList<>();
            JSONArray batch=new JSONArray();
            for (Item item:missing) {
                names.add(item.refName);
                try {batch.put(new JSONObject().put("ns","ITEM").put("name",item.refName));}
                catch (org.json.JSONException invalid) {throw new IllegalArgumentException(invalid);}
            }
            engine.ninjaMany("intl",market.league,batch,(data,error)->{
                if (token!=generation) return;
                if (error==null && data!=null) prices.putAll(StashGridPrices.ninja(market,names,data,System.currentTimeMillis()));
                finish(market,prices,done);
            });
        }
    }

    private void taiwan(StashGridPrices.Market market,List<Item> missing,int i,int token,
                         Map<String,StashGridPrices.Quote> prices,Done done) {
        if (token!=generation) return;
        if (i>=missing.size()) {finish(market,prices,done); return;}
        Item item=missing.get(i);
        Runnable next=()->taiwan(market,missing,i+1,token,prices,done);
        lastAttempt.put(key(market,item.refName),System.currentTimeMillis());
        if (item.clipboard==null || item.clipboard.isEmpty()) {next.run();return;}
        engine.appraise(item.clipboard,"tw",market.league,(result,error)->{
            if (token!=generation) return;
            if (error!=null) {finish(market,prices,done);return;}
            JSONObject parsed=result==null?null:result.optJSONObject("item");
            if (parsed==null || !"ITEM".equals(parsed.optString("namespace")) ||
                !item.refName.equals(parsed.optString("refName"))) {next.run();return;}
            // Items with a tradeTag (fragments, currency) go to the bulk exchange from search() with whatever
            // preset the core offers; the "bulk" preset id only exists for maps. official() checks api == "bulk".
            String preset=presetId(result);
            if (preset==null) {next.run();return;}
            engine.search(preset,new JSONArray(),new JSONObject(),true,(data,failure)->{
                if (token!=generation) return;
                if (failure!=null) {finish(market,prices,done);return;}
                StashGridPrices.Quote found=data==null?null:official(market,data,System.currentTimeMillis());
                if (found!=null) prices.put(item.refName,found);
                next.run();
            });
        });
    }

    /** The preset the core would use for this item: its "active" one, else the first. null when it offers none. */
    static String presetId(JSONObject appraised) {
        if (appraised==null) return null;
        JSONArray presets=appraised.optJSONArray("presets");
        if (presets==null || presets.length()==0) return null;
        String active=appraised.optString("active");
        if (!active.isEmpty()) for (int i=0;i<presets.length();i++) {
            JSONObject p=presets.optJSONObject(i);
            if (p!=null && active.equals(p.optString("id"))) return active;
        }
        JSONObject first=presets.optJSONObject(0);
        return first==null || first.optString("id").isEmpty()?null:first.optString("id");
    }

    /** Validated response from AppraiserEngine.search after the same-scope appraise. */
    static StashGridPrices.Quote official(StashGridPrices.Market market,JSONObject response,long now) {
        JSONArray bulk=response.optJSONArray("bulk");
        if (!response.optBoolean("ok") || !"bulk".equals(response.optString("api")) || bulk==null) return null;
        List<Double> unitPrices=new ArrayList<>();
        HashSet<String> seen=new HashSet<>();
        for (int i=0;i<bulk.length();i++) {
            JSONObject group=bulk.optJSONObject(i);
            if (group==null || !"chaos".equals(group.optString("haveTag"))) continue;
            JSONArray rows=group.optJSONArray("listed");
            if (rows==null) continue;
            for (int k=0;k<rows.length();k++) {
                JSONObject row=rows.optJSONObject(k);
                if (row==null || !"online".equals(row.optString("accountStatus"))) continue;
                double units=row.optDouble("itemAmount",Double.NaN), cost=row.optDouble("exchangeAmount",Double.NaN);
                String id=row.optString("accountName");
                if (id.isEmpty()) id=row.optString("id");
                if (units>0 && cost>0 && !id.isEmpty() && seen.add(id)) unitPrices.add(cost/units);
            }
        }
        return StashGridPrices.listings(market,unitPrices,now);
    }

    private void finish(StashGridPrices.Market market,Map<String,StashGridPrices.Quote> prices,Done done) {
        prices.forEach((name,quote)->cache.put(key(market,name),quote));
        if (cache.size()>512) cache.clear();
        done.result(prices);
    }

    private static String key(StashGridPrices.Market market,String name) {return market.realm+"\n"+market.league+"\n"+name;}
}
