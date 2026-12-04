package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 截圖查價浮窗裡的「市集價格清單」：把核心 tradeListings 回傳的每一筆掛單排成要顯示的文字。
 * 這裡沒有 Android 相依，離線可測。
 */
final class ShotListing {
    private static final Pattern RELATIVE = Pattern.compile("(?i)^(in\\s+)?(\\d+)\\s*(sec|min|hr|hour|day|wk|week|mo|month|yr|year)s?\\.?(\\s+ago)?$");

    private ShotListing() {}

    /** 上架時間：上游給的是瀏覽器語系的相對時間（英文像「3 hr. ago」）；英文換成中文，其他照原樣。 */
    static String relative(String raw) {
        String s=raw==null?"":raw.trim();
        Matcher m=RELATIVE.matcher(s);
        if (!m.matches()) return s.isEmpty()?"時間不明":s;
        String unit;
        switch (m.group(3).toLowerCase(Locale.ROOT)) {
            case "sec": unit="秒"; break;
            case "min": unit="分鐘"; break;
            case "hr": case "hour": unit="小時"; break;
            case "day": unit="天"; break;
            case "wk": case "week": unit="週"; break;
            case "mo": case "month": unit="個月"; break;
            default: unit="年";
        }
        return m.group(2)+" "+unit+"前";
    }

    static String status(String raw) {
        if (raw==null) return "";
        switch (raw) {
            case "online": return "線上";
            case "afk": return "暫離";
            case "offline": return "離線";
            default: return raw;
        }
    }

    /** 一筆掛單：{第一行（價格・上架時間・賣家狀態）, 第二行（物等、品質、汙染、角色名）, 關鍵數值（可能空）}。 */
    static String[] lines(JSONObject row,int index) {
        double amount=row.optDouble("amount",0);
        String price=amount>0?Appraisal.number(amount)+" "+Appraisal.currencyLabel(row.optString("currency")):"未標價";
        String head=(index+1)+". "+price+" · "+relative(row.optString("relative"));
        String st=status(row.optString("status"));
        if (!st.isEmpty()) head+=" · "+st;
        List<String> extra=new ArrayList<>();
        String ilvl=row.optString("itemLevel","");
        if (!ilvl.isEmpty() && !"undefined".equals(ilvl) && !"0".equals(ilvl)) extra.add("物等 "+ilvl);
        if (row.has("quality") && !row.optString("quality").isEmpty()) extra.add("品質 "+row.optString("quality"));
        if (row.has("level") && !row.optString("level").isEmpty()) extra.add("等級 "+row.optString("level"));
        if (row.optBoolean("corrupted")) extra.add("已汙染");
        if (!row.optString("ign").isEmpty()) extra.add(row.optString("ign"));
        JSONArray keys=row.optJSONArray("keys");
        List<String> k=new ArrayList<>();
        for (int i=0;keys!=null && i<keys.length();i++) if (!keys.optString(i).isEmpty()) k.add(keys.optString(i));
        return new String[]{head,String.join(" · ",extra),String.join("\n",k)};
    }

    /** 清單上方一行：建議價（多數通貨的中位數）＋總筆數。 */
    static String summary(JSONObject result) {
        JSONArray rows=result.optJSONArray("results");
        String all="交易站共 "+result.optInt("total")+" 筆"+(result.optBoolean("inexact")?"以上":"");
        String best=rows==null?"":Appraisal.suggestion(rows);
        return best.isEmpty()?all:best+" · "+all;
    }
}
