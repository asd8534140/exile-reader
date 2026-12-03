package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Pure rules of the stash grid flow (no Android): OCR lines → scanner options, item text, totals, status text. */
final class StashFlowRules {
    private StashFlowRules() {}

    /** PaddleOcr refuses images over 4 million pixels; a larger screenshot is read at this scale (1 = as is). */
    static double ocrScale(int width,int height) {
        long pixels=(long)width*height;
        if (pixels<=3_900_000L) return 1.0;
        return Math.sqrt(3_900_000.0/pixels);
    }

    /**
     * OCR lines in the (possibly down-scaled) OCR image → the scanner's TextLine list in screenshot pixels.
     * boxes[i] = {x, y, w, h}. Lines without a usable box are dropped, never guessed.
     */
    static JSONArray lines(List<String> texts,List<int[]> boxes,double scale) throws JSONException {
        JSONArray out=new JSONArray();
        for (int i=0;i<texts.size() && i<boxes.size();i++) {
            int[] b=boxes.get(i);
            if (b==null || b.length<4 || b[2]<=0 || b[3]<=0 || texts.get(i)==null || texts.get(i).trim().isEmpty()) continue;
            out.put(new JSONObject().put("text",texts.get(i).trim())
                .put("x",Math.round(b[0]/scale)).put("y",Math.round(b[1]/scale))
                .put("w",Math.max(1,Math.round(b[2]/scale))).put("h",Math.max(1,Math.round(b[3]/scale))));
        }
        return out;
    }

    /** Scanner options for the fragments page on a screenshot that IS the whole client (no crop). */
    static JSONObject fragmentOptions(int width,int height,JSONArray lines) throws JSONException {
        return new JSONObject().put("mode","fragments").put("language","zh").put("lines",lines)
            .put("client",new JSONObject().put("width",width).put("height",height).put("cropX",0).put("cropY",0));
    }

    /** In-game Ctrl+C text the price core parses back to the same item (checked on all 62 fragments in 3.30). */
    static String clipboard(String zhName) {
        if (zhName==null || zhName.trim().isEmpty() || zhName.indexOf('\n')>=0) return null;
        return "物品種類: 地圖碎片\n稀有度: 普通\n"+zhName.trim()+"\n--------\n堆疊數量: 1/10\n";
    }

    /** The same local parser used for Ctrl+C, for a visually selected currency. */
    static String currencyClipboard(String zhName) {
        if (zhName==null || zhName.trim().isEmpty() || zhName.indexOf('\n')>=0) return null;
        return "物品種類: 可堆疊通貨\n稀有度: 通貨\n"+zhName.trim()+"\n--------\n堆疊數量: 1/20\n";
    }

    /** Tradeable PoE1 items whose game icon lives in the Currency directory. No icon is fetched. */
    static java.util.Map<String,String> currencyNames(java.io.InputStream ndjson) throws java.io.IOException {
        java.util.Map<String,String> names=new java.util.HashMap<>();
        try (java.io.BufferedReader input=new java.io.BufferedReader(
            new java.io.InputStreamReader(ndjson,java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line;(line=input.readLine())!=null;) {
                try {
                    JSONObject row=new JSONObject(line);
                    if (!"ITEM".equals(row.optString("namespace")) || !row.optBoolean("exchangeable")) continue;
                    String icon=row.optString("icon");
                    int start=icon.indexOf("/gen/image/");
                    if (start<0) continue;
                    start+="/gen/image/".length();
                    int end=icon.indexOf('/',start);
                    if (end<0) continue;
                    byte[] data=java.util.Base64.getUrlDecoder().decode(icon.substring(start,end));
                    if (!new String(data,java.nio.charset.StandardCharsets.UTF_8).contains("2DItems/Currency/")) continue;
                    String ref=row.optString("refName"),name=row.optString("name");
                    if (!ref.isEmpty() && !name.isEmpty()) names.putIfAbsent(ref,name);
                } catch (JSONException | IllegalArgumentException ignored) {}
            }
        }
        return names;
    }

    /** Why a scan gave nothing, in words the player can act on. */
    static String statusText(String status) {
        if (status==null) return "沒有掃描結果。";
        switch (status) {
            case "ok": return "";
            case "not-fragments": return "畫面上沒找到碎片頁的子頁按鈕（一般／綢帶／異能）。請打開倉庫的碎片頁，讓整頁完整露出再按一次。";
            case "unknown-subtab": return "找到了碎片頁，但看不出現在是哪個子頁。請點一下「一般」或「綢帶」再試。";
            case "timeout": return "辨識逾時。請再試一次。";
            case "busy": return "上一次還在處理中。";
            case "invalid-capture": case "invalid-settings": case "invalid-response": return "截圖無法辨識（尺寸或格式不符）。";
            case "cancelled": return "已取消。";
            default: return "掃描失敗（"+status+"）。";
        }
    }

    /** Known subtotal (cells with both a quantity and a quote), and how many shown cells are still unknown. */
    static final class Summary {
        final double known;
        final int priced,unknown;
        Summary(double known,int priced,int unknown) {this.known=known;this.priced=priced;this.unknown=unknown;}
        String text() {
            return String.format(Locale.ROOT,"已知小計 %s｜已估 %d 格｜未知 %d 格",chaos(known),priced,unknown);
        }
    }

    static Summary summarize(List<StashGridPrices.Valuation> entries) {
        int priced=0,unknown=0;
        for (StashGridPrices.Valuation v:entries) {
            if (v.subtotal()!=null) priced++; else unknown++;
        }
        return new Summary(StashGridPrices.knownTotal(entries),priced,unknown);
    }

    static String chaos(double value) {
        return String.format(Locale.ROOT,value>=100?"%,.0f C":"%.1f C",value);
    }

    /** Quantity after a ± step, never below 1 or above the scanner's limit; null stays null unless a step is given from 0. */
    static int step(Integer quantity,int delta) {
        long next=(quantity==null?0L:quantity)+delta;
        return (int)Math.max(1,Math.min(StashGridPrices.MAX_QUANTITY,next));
    }

    /** Item names (English refNames) to price: cells with a quantity first, then the rest, no duplicates. */
    static List<String> namesToPrice(List<StashGridPrices.Cell> cells) {
        Set<String> first=new LinkedHashSet<>(),rest=new LinkedHashSet<>();
        for (StashGridPrices.Cell c:cells) {
            if (c.hidden() || c.refName==null) continue;
            (c.quantity!=null?first:rest).add(c.refName);
        }
        List<String> out=new ArrayList<>(first);
        for (String name:rest) if (!first.contains(name)) out.add(name);
        return out;
    }

    /** The league to use: the saved one, else the one the trade site picked, else null (never invented). */
    static String league(String saved,String picked) {
        if (saved!=null && !saved.trim().isEmpty()) return saved.trim();
        return picked==null || picked.trim().isEmpty()?null:picked.trim();
    }
}
