package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Currency tab calibration is tied to the capture dimensions and realm. Stored data has no image. */
final class StashCurrencyLayout {
    static final int MAX_SLOTS=128;
    private static final int FINGERPRINT_LENGTH=8*8*3;
    final int width,height;
    final String realm;
    private final List<JSONObject> slots=new ArrayList<>();

    StashCurrencyLayout(int width,int height,String realm) {
        this.width=width;this.height=height;this.realm=realm;
    }

    String key() {return "currency-v1."+realm+"."+width+"x"+height;}
    int size() {return slots.size();}
    JSONObject slot(int index) {return slots.get(index);}
    void remove(int index) {slots.remove(index);}

    void add(int x,int y,int w,int h,String refName,int[] fingerprint) throws JSONException {
        if (slots.size()>=MAX_SLOTS) throw new IllegalArgumentException("最多 128 格");
        if (x<0 || y<0 || w<12 || h<12 || (long)x+w>width || (long)y+h>height || w>height/6 || h>height/6) {
            throw new IllegalArgumentException("請框選單一通貨格的完整邊界");
        }
        if (refName==null || refName.trim().isEmpty() || refName.length()>128 || fingerprint.length!=FINGERPRINT_LENGTH) {
            throw new IllegalArgumentException("請選擇有效的通貨品項");
        }
        for (JSONObject slot:slots) {
            int sx=slot.optInt("x"), sy=slot.optInt("y"), sw=slot.optInt("w"), sh=slot.optInt("h");
            long overlap=(long)Math.max(0,Math.min(x+w,sx+sw)-Math.max(x,sx))*Math.max(0,Math.min(y+h,sy+sh)-Math.max(y,sy));
            if (overlap*2>=Math.min((long)w*h,(long)sw*sh)) throw new IllegalArgumentException("這一格已校正，請先刪除舊格位");
        }
        JSONArray color=new JSONArray();
        int min=255,max=0;
        for (int v:fingerprint) {
            if (v<0 || v>255) throw new IllegalArgumentException("圖示樣本無效");
            color.put(v);min=Math.min(min,v);max=Math.max(max,v);
        }
        if (max-min<16) throw new IllegalArgumentException("找不到清楚的圖示，請放入通貨後再框選");
        slots.add(new JSONObject().put("id","currency-"+x+"-"+y).put("pinned",refName)
            .put("x",x).put("y",y).put("w",w).put("h",h).put("fingerprint",color));
    }

    /** Ignore malformed records independently. A different screenshot size uses a different key. */
    void restore(String stored) {
        slots.clear();
        if (stored==null || stored.length()>160_000) return;
        try {
            JSONArray list=new JSONArray(stored);
            for (int i=0;i<Math.min(MAX_SLOTS,list.length());i++) {
                try {
                    JSONObject slot=list.getJSONObject(i);
                    JSONArray colors=slot.getJSONArray("fingerprint");
                    if (colors.length()!=FINGERPRINT_LENGTH) continue;
                    int[] values=new int[FINGERPRINT_LENGTH];
                    for (int j=0;j<values.length;j++) values[j]=colors.getInt(j);
                    add(slot.getInt("x"),slot.getInt("y"),slot.getInt("w"),slot.getInt("h"),slot.getString("pinned"),values);
                } catch (JSONException | IllegalArgumentException ignored) {}
            }
        } catch (JSONException ignored) {}
    }

    String stored() {return new JSONArray(slots).toString();}

    JSONObject options() throws JSONException {
        return new JSONObject().put("mode","currency").put("slots",new JSONArray(slots))
            .put("client",new JSONObject().put("width",width).put("height",height).put("cropX",0).put("cropY",0));
    }
}
