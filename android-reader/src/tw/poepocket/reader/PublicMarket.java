package tw.poepocket.reader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

final class PublicMarket {
    private static final String ROOT="https://poe.ninja/poe1/api/economy/";
    private static final long FRESH=15*60*1000L;
    private static final String[] SECTIONS={"UniqueArmour","UniqueWeapon","UniqueAccessory","UniqueFlask",
        "UniqueJewel","ForbiddenJewel","UniqueTincture","UniqueRelic","UniqueMap"};
    private static final Map<String,Cache> CACHE=new LinkedHashMap<>();

    private static final class Cache {
        final JSONArray rows;
        final String etag;
        final long checked;
        Cache(JSONArray rows,String etag,long checked) {this.rows=rows;this.etag=etag;this.checked=checked;}
    }

    static boolean supports(String type) {
        for (String section : SECTIONS) if (section.equals(type)) return true;
        return false;
    }

    static JSONArray prices(PriceLookup item,String league) throws Exception {
        if (!supports(item.type) || item.english.isEmpty() || !league.matches("[A-Za-z0-9 -]{1,60}")) {
            return new JSONArray();
        }
        String encodedLeague=java.net.URLEncoder.encode(league,"UTF-8");
        String url=ROOT+"stash/current/item/overview?league="+encodedLeague+"&type="+item.type;
        return matching(lookup(url),item);
    }

    private static synchronized JSONArray lookup(String address) throws Exception {
        long now=System.currentTimeMillis();
        Cache existing=CACHE.get(address);
        if (existing!=null && now-existing.checked<FRESH) return existing.rows;
        HttpsURLConnection http=(HttpsURLConnection)new URL(address).openConnection();
        try {
            http.setConnectTimeout(6000);
            http.setReadTimeout(9000);
            http.setInstanceFollowRedirects(false);
            http.setRequestProperty("Accept","application/json");
            http.setRequestProperty("User-Agent","POE-Pocket-Reader/1.5 Android personal client");
            if (existing!=null && existing.etag!=null) http.setRequestProperty("If-None-Match",existing.etag);
            int status=http.getResponseCode();
            if (status==304 && existing!=null) {
                CACHE.put(address,new Cache(existing.rows,existing.etag,System.currentTimeMillis()));
                return existing.rows;
            }
            if (status==429) throw new IOException("行情來源目前限制查詢頻率，請稍後再試。");
            if (status!=200) throw new IOException("poe.ninja 行情暫時無法連線。");
            JSONObject data;
            try (InputStream in=http.getInputStream()) {
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] chunk=new byte[8192];
                int count;
                while ((count=in.read(chunk))!=-1) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    if (bytes.size()+count>6_000_000) throw new IOException("行情資料過大。");
                    bytes.write(chunk,0,count);
                }
                data=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
            }
            JSONArray rows=data.optJSONArray("lines");
            if (rows==null) throw new IOException("行情來源回傳的格式有誤。");
            if (CACHE.size()>=8 && !CACHE.containsKey(address)) CACHE.remove(CACHE.keySet().iterator().next());
            CACHE.put(address,new Cache(rows,http.getHeaderField("ETag"),System.currentTimeMillis()));
            return rows;
        } finally {http.disconnect();}
    }

    static JSONArray matching(JSONArray rows,PriceLookup item) throws Exception {
        JSONArray prices=new JSONArray();
        for (int i=0;i<rows.length() && prices.length()<16;i++) {
            JSONObject row=rows.optJSONObject(i);
            if (row==null || !Poedb.norm(row.optString("name")).equals(Poedb.norm(item.english))) continue;
            int links=row.optInt("links");
            boolean corrupted=row.optBoolean("corrupted");
            if ((item.links>=5 && item.links!=links) || (item.corrupted && !corrupted)
                || (item.itemText && item.corrupted!=corrupted)) continue;
            double chaos=row.optDouble("chaosValue");
            if (!Double.isFinite(chaos) || chaos<0) continue;
            prices.put(new JSONObject().put("chaos",chaos).put("links",links).put("corrupted",corrupted)
                .put("variant",row.optString("variant")).put("count",row.optInt("listingCount"))
                .put("relic",row.optInt("itemClass")==9));
        }
        return prices;
    }
}
