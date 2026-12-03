package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.json.JSONArray;
import org.json.JSONObject;

/** Coordinate-preserving scan results and quotes for one explicitly selected market. */
final class StashGridPrices {
    enum Realm {TAIWAN, INTERNATIONAL}
    enum Source {OFFICIAL_LISTINGS, NINJA_REFERENCE, CHAOS_UNIT}
    static final long TTL_MS=15*60_000L;
    static final int MAX_QUANTITY=99_999;

    static final class Market {
        final Realm realm;
        final String league;
        Market(Realm realm,String league) {
            this.realm=Objects.requireNonNull(realm);
            if (league==null || league.trim().isEmpty()) throw new IllegalArgumentException("Select a league");
            this.league=league.trim();
        }
        String engineRealm() {return realm==Realm.TAIWAN?"tw":"intl";}
        boolean same(Market other) {return realm==other.realm && league.equals(other.league);}
    }

    static final class Quote {
        final Market market;
        final Source source;
        final double unit;
        final long at;
        final int samples;
        Quote(Market market,Source source,double unit,long at,int samples) {
            if (!Double.isFinite(unit) || unit<=0 || unit>1e12 || at<=0 || samples<0
                || (market.realm==Realm.TAIWAN && source==Source.NINJA_REFERENCE)) {
                throw new IllegalArgumentException("Invalid stash quote");
            }
            this.market=market;
            this.source=Objects.requireNonNull(source);
            this.unit=unit;
            this.at=at;
            this.samples=samples;
        }
        boolean fresh(Market expected,long now) {
            return market.same(expected) && now>=at && now-at<TTL_MS;
        }
    }

    static final class Cell {
        final String id, refName, status;
        final int x,y,w,h;
        final Integer quantity;
        Cell(String id,String refName,String status,int x,int y,int w,int h,Integer quantity) {
            if (id==null || id.isEmpty() || w<=0 || h<=0 || quantity!=null && (quantity<=0 || quantity>MAX_QUANTITY)) {
                throw new IllegalArgumentException("Invalid stash cell");
            }
            this.id=id;
            this.refName=refName;
            this.status=status;
            this.x=x;
            this.y=y;
            this.w=w;
            this.h=h;
            this.quantity=quantity;
        }
        Cell corrected(String name,Integer count) {return new Cell(id,name,"confirmed",x,y,w,h,count);}
        boolean hidden() {return "empty".equals(status) || "outside".equals(status);}
    }

    static final class Valuation {
        final Cell cell;
        final Quote quote;
        Valuation(Cell cell,Quote quote) {this.cell=cell;this.quote=quote;}
        Double subtotal() {return cell.quantity==null || quote==null?null:cell.quantity*quote.unit;}
        String badge(boolean unitMode) {
            if (cell.refName==null || (!unitMode && cell.quantity==null)) return "? 數量／品項";
            if (quote==null) return "? 價格";
            double value=unitMode?quote.unit:subtotal();
            return String.format(Locale.ROOT,value>=100?"%,.0f C":"%.1f C",value);
        }
    }

    static double knownTotal(List<Valuation> entries) {
        double total=0;
        for (Valuation entry:entries) {
            Double price=entry.subtotal();
            if (price!=null) total+=price;
        }
        return total;
    }

    static List<Cell> cells(JSONObject scan) throws org.json.JSONException {
        if (!"ok".equals(scan.optString("status"))) return Collections.emptyList();
        JSONArray list=scan.getJSONArray("cells");
        if (list.length()>128) throw new IllegalArgumentException("Too many stash cells");
        List<Cell> result=new ArrayList<>();
        for (int i=0;i<list.length();i++) {
            JSONObject c=list.getJSONObject(i), box=c.getJSONObject("rect");
            Integer count=c.isNull("qty")?null:c.getInt("qty");
            String name=c.isNull("refName")?null:c.getString("refName");
            result.add(new Cell(c.getString("id"),name,c.getString("status"),box.getInt("x"),box.getInt("y"),
                box.getInt("w"),box.getInt("h"),count));
        }
        return result;
    }

    static List<Valuation> value(List<Cell> cells,Map<String,Quote> quotes,Market market,long now) {
        List<Valuation> result=new ArrayList<>();
        for (Cell cell:cells) {
            if (cell.hidden()) continue;
            Quote quote="Chaos Orb".equals(cell.refName) && now>0
                ?new Quote(market,Source.CHAOS_UNIT,1,now,0):quotes.get(cell.refName);
            if (quote!=null && !quote.fresh(market,now)) quote=null;
            result.add(new Valuation(cell,quote));
        }
        return result;
    }

    /** Ignore a response for another league, a Taiwan request redirected to international, or a bad batch. */
    static Map<String,Quote> ninja(Market market,List<String> names,JSONObject response,long receivedAt) {
        Map<String,Quote> quotes=new HashMap<>();
        if (market.realm!=Realm.INTERNATIONAL || !response.optBoolean("ok") || response.optBoolean("intl")
            || !market.league.equals(response.optString("league"))) return quotes;
        JSONArray rows=response.optJSONArray("prices");
        if (rows==null || rows.length()!=names.size()) return quotes;
        for (int i=0;i<names.size();i++) {
            JSONObject row=rows.optJSONObject(i);
            if (row==null || row.optBoolean("lowConfidence")) continue;
            double price=row.optDouble("chaos",Double.NaN);
            if (Double.isFinite(price) && price>0 && price<=1e12) {
                quotes.put(names.get(i),new Quote(market,Source.NINJA_REFERENCE,price,receivedAt,0));
            }
        }
        return quotes;
    }

    /** Lower median of up to nine of the cheapest valid normalized asking prices. */
    static Quote listings(Market market,List<Double> chaosPerItem,long receivedAt) {
        List<Double> valid=new ArrayList<>();
        for (Double price:chaosPerItem) if (price!=null && Double.isFinite(price) && price>0 && price<=1e12) valid.add(price);
        if (valid.isEmpty()) return null;
        Collections.sort(valid);
        int samples=Math.min(9,valid.size());
        return new Quote(market,Source.OFFICIAL_LISTINGS,valid.get((samples-1)/2),receivedAt,samples);
    }

    private StashGridPrices() {}
}
