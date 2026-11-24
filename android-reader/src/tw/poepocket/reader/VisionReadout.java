package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

final class VisionReadout {
    static ItemEvidence.Result read(Context context,AiLookup.Connection connection,Bitmap crop,int budget) throws Exception {
        long start=android.os.SystemClock.elapsedRealtime();
        float scale=Math.min(1f,1024f/Math.max(crop.getWidth(),crop.getHeight()));
        Bitmap image=Bitmap.createScaledBitmap(crop,Math.max(8,Math.round(scale*crop.getWidth())),
            Math.max(8,Math.round(scale*crop.getHeight())),true);
        String png;
        try {
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();
            if (!image.compress(Bitmap.CompressFormat.PNG,100,buffer)||buffer.size()>1_050_000)
                throw new IOException("裁圖檔案太大，請縮小框選範圍再試。");
            png=Base64.encodeToString(buffer.toByteArray(),Base64.NO_WRAP);
        } finally {if (image!=crop) image.recycle();}
        ItemEvidence catalog=new ItemEvidence(context.getAssets().open("itemdb/poe1-330.tsv.gz"));
        JSONObject reply=AiLookup.vision(connection,png,budget);
        ItemEvidence.Result result=verify(catalog,reply.getJSONObject("item"));
        result.diagnostics="AI 精準辨識 · 已比對 POE1 3.30 本機資料 · "+
            (android.os.SystemClock.elapsedRealtime()-start)+" ms。模型讀出的數值仍需核對。";
        return result;
    }

    static ItemEvidence.Result verify(ItemEvidence catalog,JSONObject item) {
        List<String> lines=new ArrayList<>();
        append(lines,item,"name");
        append(lines,item,"base");
        String rarity=item.optString("rarity","");
        if (rarity.matches("normal|magic|rare|unique")) lines.add("Rarity: "+rarity);
        java.util.Map<String,JSONArray> reported=new java.util.HashMap<>();
        JSONArray affixes=item.optJSONArray("affixes");
        if (affixes!=null) for (int i=0;i<Math.min(affixes.length(),32);i++) {
            JSONObject affix=affixes.optJSONObject(i);
            if (affix!=null) {
                int before=lines.size();
                append(lines,affix,"text");
                if (lines.size()>before) reported.put(lines.get(before),affix.optJSONArray("values"));
            }
        }
        ItemEvidence.Result result=catalog.inspect(lines);
        // Model outputs are transcriptions. Bounds checks alone do not prove a visible roll.
        for (ItemEvidence.Affix affix:result.affixes) {
            affix.verifiedRoll=false;
            JSONArray values=reported.get(affix.original);
            if (consistent(values,affix.observed)) affix.modelValuesAgree=true;
        }
        if (result.nameRef.isEmpty() && !result.name.isEmpty()) result.name="";
        if (result.nameRef.isEmpty() && result.rarity.equals("傳奇")) result.rarity="傳奇（待確認）";
        return result;
    }

    private static boolean consistent(JSONArray values,List<String> visible) {
        if (values==null || values.length()==0 || values.length()!=visible.size()) return false;
        for (int i=0;i<values.length();i++) {
            Object reported=values.opt(i);
            if (!(reported instanceof Number)) return false;
            try {
                double read=Double.parseDouble(visible.get(i).replace('−','-'));
                if (!Double.isFinite(read)||read!=((Number)reported).doubleValue()) return false;
            } catch (NumberFormatException invalid) {return false;}
        }
        return true;
    }

    private static void append(List<String> lines,JSONObject row,String key) {
        Object value=row.opt(key);
        if (value instanceof String) {
            String line=((String)value).trim();
            if (!line.isEmpty() && line.length()<=240 && line.indexOf('\n')<0 && line.indexOf('\r')<0)
                lines.add(line);
        }
    }
}
