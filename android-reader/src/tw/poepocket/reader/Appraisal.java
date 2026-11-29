package tw.poepocket.reader;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.*;

/**
 * Editable view of one ExileAppraiser parse.  The upstream preset decides which stats exist,
 * their trade IDs and the default checkbox/range; this class only adds tier bands and the
 * reader's rare rule: natural T1/T2 prefixes and suffixes are checked and searched from the
 * T2 lower bound with no upper limit.
 */
final class Appraisal {
    static final class Row {
        final int index;
        final Integer child;
        final String text, tag, generation, affixName, statRef;
        final boolean negated;
        /** Value outside the legal range (probably misread by the AI): "" when fine. */
        String suspect="";
        /** true = clearly impossible (red); false = unusual but possible (e.g. two mods merged). */
        boolean impossible;
        double sourceMin=Double.NaN, sourceMax=Double.NaN;
        final List<String> tradeIds=new ArrayList<>();
        final List<AffixFilter.Band> bands=new ArrayList<>();
        final boolean hasRoll, decimals, ladder;
        boolean fixed;
        final String observed;
        int tier;
        boolean inferred;
        final ItemReadout.Range range;
        boolean enabled, edited;
        String note="";

        Row(int index,Integer child,JSONObject stat) throws JSONException {
            this.index=index;this.child=child;
            text=stat.optString("text");
            tag=stat.optString("tag");
            statRef=stat.optString("statRef");
            JSONArray ids=stat.optJSONArray("tradeId");
            if (ids!=null) for (int i=0;i<ids.length();i++) tradeIds.add(ids.getString(i));
            enabled=!stat.optBoolean("disabled",true);
            JSONObject roll=stat.optJSONObject("roll");
            hasRoll=roll!=null;
            decimals=roll!=null && roll.optBoolean("dp");
            negated=roll!=null && roll.optBoolean("negated");
            observed=roll==null?"":number(roll.opt("value"));
            range=new ItemReadout.Range(observed);
            if (roll!=null) {range.min=number(roll.opt("min"));range.max=number(roll.opt("max"));}
            JSONArray sources=stat.optJSONArray("sources");
            JSONObject only=sources!=null && sources.length()==1?sources.getJSONObject(0):null;
            tier=only==null?0:only.optInt("tier",0);
            generation=only==null?"":only.optString("generation");
            affixName=only==null?"":only.optString("name");
            boolean single=only!=null && only.optInt("statCount",1)<=1;
            boolean sourceRange=only!=null && only.has("min") && only.has("max");
            fixed=sourceRange && only.optDouble("min")==only.optDouble("max");
            if (sourceRange) {sourceMin=Math.min(only.optDouble("min"),only.optDouble("max"));sourceMax=Math.max(only.optDouble("min"),only.optDouble("max"));}
            ladder=single && sourceRange && tier>0 && (generation.equals("prefix")||generation.equals("suffix"));
            if (sourceRange && !fixed) {
                int low=(int)Math.floor(Math.min(only.optDouble("min"),only.optDouble("max")));
                int high=(int)Math.ceil(Math.max(only.optDouble("min"),only.optDouble("max")));
                bands.add(new AffixFilter.Band(tier>0 && single?tier:0,low,high,0));
            }
        }

        boolean natural() {return tag.equals("explicit") || tag.equals("fractured");}

        AffixFilter.Band band(int wanted) {
            for (AffixFilter.Band band:bands) if (band.tier==wanted) return band;
            return null;
        }
    }

    final JSONObject raw;
    final JSONObject item;
    final List<String> presetIds=new ArrayList<>();
    final List<Row> rows=new ArrayList<>();
    final String rarity, baseRef, language;
    String presetId;
    JSONObject filters;
    boolean itemLevelEnabled, gemLevelEnabled, qualityEnabled, linksEnabled, onlineOnly=true;
    /** 穢生傳奇：核心原本會勾選、但這裡預設不送的詞綴條件數（交易站穢生詞綴的 stat id 尚未核實）。 */
    int foulbornHeld;

    private final UniqueRanges uniques;

    Appraisal(JSONObject result,TierLadders ladders) throws JSONException {this(result,ladders,null);}

    Appraisal(JSONObject result,TierLadders ladders,UniqueRanges uniques) throws JSONException {
        this.uniques=uniques;
        raw=result;
        item=result.getJSONObject("item");
        rarity=item.optString("rarity");
        baseRef=item.optString("baseRef");
        language=result.optString("language");
        JSONArray presets=result.getJSONArray("presets");
        String active=result.optString("active");
        JSONObject chosen=presets.getJSONObject(0);
        for (int i=0;i<presets.length();i++) {
            JSONObject preset=presets.getJSONObject(i);
            presetIds.add(preset.getString("id"));
            if (preset.getString("id").equals(active)) chosen=preset;
        }
        select(chosen,ladders);
    }

    void select(JSONObject preset,TierLadders ladders) throws JSONException {
        presetId=preset.getString("id");
        filters=preset.optJSONObject("filters");
        if (filters==null) filters=new JSONObject();
        itemLevelEnabled=enabled(filters.optJSONObject("itemLevel"));
        gemLevelEnabled=enabled(filters.optJSONObject("gemLevel"));
        qualityEnabled=enabled(filters.optJSONObject("quality"));
        linksEnabled=enabled(filters.optJSONObject("linkedSockets"));
        rows.clear();
        JSONArray stats=preset.getJSONArray("stats");
        for (int i=0;i<stats.length();i++) {
            JSONObject stat=stats.getJSONObject(i);
            JSONArray children=stat.optJSONArray("children");
            if (children!=null) {
                for (int c=0;c<children.length();c++) rows.add(new Row(i,c,children.getJSONObject(c)));
            } else rows.add(new Row(i,null,stat));
        }
        for (Row row:rows) {
            // Only a unique's printed roll range can show a fixed value; plain Ctrl+C / AI text
            // reports min==max==value for every stat, which is not "fixed".
            if (!rarity.equals("Unique")) row.fixed=false;
            applyRareRule(row,ladders);
            checkRange(row,ladders);
        }
        holdFoulbornStats();
    }

    /**
     * 穢生（Foulborn）傳奇：核心會把它的詞綴全勾上送出，但穢生換上的詞綴在交易站的 stat id 還沒核實（GPT #7246914655 Q2），
     * 勾錯一條就可能 0 筆。預設只用名稱＋基底＋穢生篩選（mutated）查，詞綴條件全部列出但不勾，玩家要再自己勾。
     */
    private void holdFoulbornStats() {
        foulbornHeld=0;
        if (!rarity.equals("Unique") || !item.optBoolean("foulborn")) return;
        for (Row row:rows) if (row.enabled) {
            row.enabled=false;
            row.note="穢生：預設未套用，要的話自己勾";
            foulbornHeld++;
        }
    }

    /**
     * Flag values that cannot be on this item: outside the unique's roll range, or outside every
     * tier of the base's ladder for rare/magic items. A misread digit (88 → 8) usually lands here.
     */
    private void checkRange(Row row,TierLadders ladders) {
        if (!row.hasRoll || row.observed.isEmpty() || row.negated || !row.natural()) return;
        double value;
        try {value=Double.parseDouble(row.observed);} catch (NumberFormatException bad) {return;}
        // Advanced text prints the roll's own range: a value inside it is what the game shows.
        if (!Double.isNaN(row.sourceMin) && row.sourceMin!=row.sourceMax && value>=row.sourceMin && value<=row.sourceMax) return;
        double low=Double.NaN,high=Double.NaN;
        String what;
        if (rarity.equals("Unique")) {
            double[] known=uniques==null?null:uniques.range(item.optString("refName"),row.statRef);
            if (known!=null) {low=known[0];high=known[1];}
            else if (!Double.isNaN(row.sourceMin) && row.sourceMin!=row.sourceMax) {low=row.sourceMin;high=row.sourceMax;}
            what="這件傳奇的範圍";
        } else if (rarity.equals("Rare")||rarity.equals("Magic")) {
            List<AffixFilter.Band> known=ladders==null?Collections.<AffixFilter.Band>emptyList():ladders.bands(baseRef,row.tradeIds);
            for (AffixFilter.Band band:known) {
                low=Double.isNaN(low)?band.min:Math.min(low,band.min);
                high=Double.isNaN(high)?band.max:Math.max(high,band.max);
            }
            what="所有階級範圍";
        } else return;
        if (Double.isNaN(low)) return;
        String span=number(low)+"~"+number(high);
        if (value<low) {
            row.suspect="⚠ "+row.observed+" 低於"+what+" "+span+"，可能讀錯";
            row.impossible=true;
        } else if (value>high) {
            boolean unique=rarity.equals("Unique");
            row.suspect="⚠ "+row.observed+" 高於"+what+" "+span+(unique?"，可能讀錯":"（可能讀錯，或兩條詞綴合併）");
            row.impossible=unique;
        }
    }

    private static boolean enabled(JSONObject filter) {return filter!=null && !filter.optBoolean("disabled",true);}

    private void applyRareRule(Row row,TierLadders ladders) {
        if ((rarity.equals("Rare")||rarity.equals("Magic")) && !row.ladder && row.natural() && row.tier==0 && row.hasRoll && !row.observed.isEmpty() && ladders!=null) inferTier(row,ladders);
        if (!row.ladder && !row.inferred || !row.natural()) return;
        if (row.inferred) {applyFloor(row);return;}
        List<AffixFilter.Band> known=ladders==null?Collections.emptyList():ladders.bands(baseRef,row.tradeIds);
        if (!known.isEmpty()) {
            AffixFilter.Band own=row.bands.isEmpty()?null:row.bands.get(0);
            AffixFilter.Band same=null;
            for (AffixFilter.Band band:known) if (band.tier==row.tier) same=band;
            // Use the base ladder only when it agrees with the tier and range printed in the item text.
            if (own==null || (same!=null && same.min==own.min && same.max==own.max)) {
                row.bands.clear();
                row.bands.addAll(known);
            } else row.note="物品文字的階級區間與資料庫不同，只使用物品文字區間";
        }
        applyFloor(row);
    }

    /**
     * Plain Ctrl+C text has no "(Tier: N)". Infer the tier from the base's ladder when exactly one
     * natural band contains the value (hybrid mods cannot be told apart, so the note says it is inferred).
     */
    private void inferTier(Row row,TierLadders ladders) {
        double value;
        try {value=Double.parseDouble(row.observed);} catch (NumberFormatException bad) {return;}
        List<AffixFilter.Band> known=ladders.bands(baseRef,row.tradeIds);
        AffixFilter.Band hit=null;
        for (AffixFilter.Band band:known) {
            if (value>=band.min && value<=band.max) {
                if (hit!=null) return; // ambiguous
                hit=band;
            }
        }
        if (hit==null) return;
        row.bands.clear();
        row.bands.addAll(known);
        row.tier=hit.tier;
        row.inferred=true;
        row.note="依數值推算為 T"+hit.tier+"（物品文字沒有階級；用 Ctrl+Alt+C 可取得確定階級）";
    }

    private void applyFloor(Row row) {
        if (!rarity.equals("Rare") || row.tier<1 || row.tier>2) return;
        AffixFilter.Band t2=row.band(2);
        row.enabled=true;
        if (t2!=null) {
            row.range.min=Integer.toString(t2.min);
            row.range.max="";
            String floor="預設 T2 下限 "+t2.min+" 以上";
            row.note=row.note.isEmpty()?"T"+row.tier+" · "+floor:row.note+"；"+floor;
        } else {
            row.range.max="";
            row.note="T1 · 資料庫未收錄 T2 區間，下限沿用流亡鑑價預設";
        }
    }

    /** Edits for `ExileCore.search`: checkbox and min/max for every row. */
    JSONArray statEdits() throws JSONException {
        JSONArray out=new JSONArray();
        for (Row row:rows) {
            JSONObject edit=new JSONObject().put("index",row.index).put("disabled",!row.enabled);
            if (row.child!=null) edit.put("child",row.child);
            if (row.hasRoll) {
                edit.put("min",parse(row.range.min));
                edit.put("max",parse(row.range.max));
            }
            out.put(edit);
        }
        return out;
    }

    JSONObject filterEdits() throws JSONException {
        return new JSONObject()
            .put("itemLevel",new JSONObject().put("disabled",!itemLevelEnabled))
            .put("gemLevel",new JSONObject().put("disabled",!gemLevelEnabled))
            .put("quality",new JSONObject().put("disabled",!qualityEnabled))
            .put("linkedSockets",new JSONObject().put("disabled",!linksEnabled))
            .put("online",onlineOnly);
    }

    private static Object parse(String value) {
        if (value==null || value.isEmpty()) return JSONObject.NULL;
        try {return Double.valueOf(value);} catch (NumberFormatException ignored) {return JSONObject.NULL;}
    }

    static String number(Object value) {
        if (!(value instanceof Number)) return "";
        double d=((Number)value).doubleValue();
        if (d==Math.rint(d) && Math.abs(d)<1e15) return Long.toString((long)d);
        return Double.toString(Math.round(d*100)/100.0);
    }

    static String tagLabel(String tag) {
        switch (tag) {
            case "explicit": return "顯性詞綴";
            case "implicit": return "隱性詞綴";
            case "crafted": return "工藝詞綴";
            case "fractured": return "破裂詞綴";
            case "enchant": return "附魔";
            case "corrupted": return "腐化詞綴";
            case "pseudo": return "合計（偽屬性）";
            case "scourge": return "天災詞綴";
            case "synthesised": return "追憶詞綴";
            case "eldritch": return "異界詞綴";
            case "foulborn": return "穢生詞綴";
            case "vestigial": return "殘存詞綴";
            case "property": return "物品屬性";
            case "variant": return "版本";
            default:
                if (tag.startsWith("explicit-")) return "特殊顯性詞綴";
                if (tag.startsWith("mercenary")) return "傭兵";
                return tag.isEmpty()?"其他":tag;
        }
    }

    static String rarityLabel(String rarity) {
        switch (rarity) {
            case "Unique": return "傳奇";
            case "Rare": return "稀有";
            case "Magic": return "魔法";
            case "Normal": return "普通";
            default: return rarity.isEmpty()?"—":rarity;
        }
    }

    /**
     * 掛單錯誤分列（#7241484951）：哪一關出事就說哪一關，零筆不是錯誤、也不會自動放寬。
     * 連線（斷網／逾時）→ 限流（429／retry after）→ 被拒（403 驗證）→ 查詢不被接受（條件、聯盟、太複雜）→ 其他。
     */
    static String friendlyTradeError(String error) {
        if (error==null) return "查價失敗（沒有錯誤訊息）";
        String lower=error.toLowerCase(java.util.Locale.ROOT);
        if (error.contains("查價核心")) return "【核心】"+error;
        if (error.contains("尚未解析")) return "【解析】這件物品還沒解析成功，請重新複製物品文字。";
        if (error.contains("無法連線") || error.contains("連線失敗") || lower.contains("unknownhost") || lower.contains("network") || lower.contains("failed to fetch"))
            return "【連線】連不到交易站：請確認手機網路，GFN 開著時也要有網路。";
        if (error.contains("逾時") || lower.contains("timeout") || lower.contains("timed out"))
            return "【連線】交易站回應逾時，請稍後再查（條件沒有被放寬）。";
        java.util.regex.Matcher wait=java.util.regex.Pattern.compile("(?i)retry after (\\d+)").matcher(error);
        if (wait.find()) return "【限流】交易站限流中，請 "+wait.group(1)+" 秒後再查。";
        if (error.contains("429")) return "【限流】交易站限流（HTTP 429），請稍後再查。";
        if (error.contains("403")) return "【被拒】交易站拒絕連線（HTTP 403），可能需要 Cloudflare 驗證。可按下方按鈕開啟驗證頁後再查。";
        if (lower.contains("complex")) return "【查詢】條件太多，交易站不接受；請取消部分詞綴後再查。";
        if (lower.contains("league") || error.contains("聯盟")) return "【查詢】交易站不認得這個聯盟，請按上方聯盟改選。";
        if (error.contains("400") || lower.contains("invalid") || lower.contains("unknown")) return "【查詢】交易站不接受這個查詢："+error;
        return "【其他】查價失敗："+error;
    }

    /** The diagnostics code for a trade error, by the same stages as {@link #friendlyTradeError} (the message itself is never logged). */
    static DiagnosticLog.Code tradeErrorCode(String error) {
        String shown=friendlyTradeError(error);
        if (shown.contains("逾時")) return DiagnosticLog.Code.TIMEOUT;
        if (shown.startsWith("【連線】")) return DiagnosticLog.Code.NETWORK;
        if (shown.startsWith("【限流】")) return DiagnosticLog.Code.RATE_LIMITED;
        if (shown.startsWith("【被拒】")) return DiagnosticLog.Code.REFUSED;
        if (shown.startsWith("【查詢】")) return DiagnosticLog.Code.QUERY_REJECTED;
        if (shown.startsWith("【解析】")) return DiagnosticLog.Code.INVALID_DATA;
        return DiagnosticLog.Code.UNKNOWN;
    }

    /** One line for ids the realm did not know and the trade client left out (the search was wider than asked). */
    static String droppedNote(java.util.List<String> dropped) {
        if (dropped==null || dropped.isEmpty()) return "";
        StringBuilder names=new StringBuilder();
        for (String id:dropped) {
            String[] known=SearchKnowledge.stat(id);
            names.append(names.length()==0?"":"、").append(known!=null && known.length>1 && !known[1].isEmpty()?known[1]:id);
            if (names.length()>80) {names.append("…");break;}
        }
        return "⚠ 這個伺服器的交易站不認得 "+dropped.size()+" 個條件，已略過（結果比你要求的寬）："+names;
    }


    /**
     * "建議 20 神聖石 · 最低 18": the currency most listings use, then the median of its cheapest
     * five listings (one very cheap listing alone does not set the price).
     */
    static String suggestion(JSONArray rows) {
        java.util.Map<String,java.util.List<Double>> byCurrency=new java.util.LinkedHashMap<>();
        for (int i=0;i<rows.length();i++) {
            org.json.JSONObject row=rows.optJSONObject(i);
            if (row==null || !row.has("amount")) continue;
            byCurrency.computeIfAbsent(row.optString("currency"),k->new java.util.ArrayList<>()).add(row.optDouble("amount"));
        }
        String best=null;
        for (java.util.Map.Entry<String,java.util.List<Double>> e:byCurrency.entrySet())
            if (best==null || e.getValue().size()>byCurrency.get(best).size()) best=e.getKey();
        if (best==null) return "";
        java.util.List<Double> values=byCurrency.get(best);
        java.util.Collections.sort(values);
        int cheap=Math.min(5,values.size());
        double suggested=values.get(cheap/2);
        String unit=currencyLabel(best);
        String text="建議 "+Appraisal.number(suggested)+" "+unit;
        if (values.get(0)<suggested) text+=" · 最低 "+Appraisal.number(values.get(0));
        return text;
    }

    static String currencyLabel(String id) {
        switch (id) {
            case "chaos": return "混沌石";
            case "divine": return "神聖石";
            case "exalted": return "崇高石";
            case "alch": return "點金石";
            case "mirror": return "卡蘭德的魔鏡";
            default: return id;
        }
    }

}
