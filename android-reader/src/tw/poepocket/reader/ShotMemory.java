package tw.poepocket.reader;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 「上次的截圖查價」存在手機：AI 看圖的原文（JSON）、AI 從候選補救的回覆、使用者調過的勾選與數值。
 * 關掉重開 App 後用同一套核心重建結果卡片（不再叫看圖 AI，也不再問補救），再把勾選與數值放回去。
 * 只給截圖查價用，和「幫我買」的紀錄分開存。這裡沒有 Android 相依，離線可測。
 */
final class ShotMemory {
    static final String FILE = "last-shot.json";
    private static final int VERSION = 1;

    private ShotMemory() {}

    static JSONObject toJson(ScreenshotPrice.Result r) throws JSONException {
        ScreenshotVision.Reading reading = r.reading;
        JSONObject o = new JSONObject().put("v", VERSION)
            .put("raw", reading.raw).put("provider", reading.provider).put("model", reading.model).put("millis", reading.millis)
            .put("saved", System.currentTimeMillis());
        if (r.aiAnswer != null) o.put("ai", r.aiAnswer);
        o.put("notes", new JSONArray(r.notes));
        o.put("typeOn", r.typeOn).put("linksOn", r.linksOn).put("gemLevelOn", r.gemLevelOn).put("qualityOn", r.qualityOn)
            .put("mapTierOn", r.mapTierOn).put("itemLevelOn", r.itemLevelOn).put("influencesOn", r.influencesOn)
            .put("corruptedOn", r.corruptedOn).put("blighted", r.blighted).put("blightRavaged", r.blightRavaged);
        JSONArray rows = new JSONArray();
        for (ScreenshotPrice.Row row : r.rows) {
            JSONObject x = new JSONObject().put("id", row.condition.id).put("on", row.on);
            if (row.condition.min != null) x.put("min", row.condition.min);
            if (row.condition.max != null) x.put("max", row.condition.max);
            rows.put(x);
        }
        return o.put("rows", rows);
    }

    /** 從存檔重建（同一套核心）；存檔壞掉或沒有 AI 原文就丟出例外。 */
    static ScreenshotPrice.Result fromJson(JSONObject o, OfficialTerms zh, OfficialTerms en, ShotTiers tiers) throws JSONException {
        if (o.optInt("v") != VERSION || o.optString("raw").isEmpty()) throw new JSONException("沒有可以還原的截圖查價");
        ScreenshotVision.Reading reading = ScreenshotVision.parse(o.getString("raw"));
        reading.provider = o.optString("provider");
        reading.model = o.optString("model");
        reading.millis = o.optLong("millis");
        ScreenshotPrice.Result r = ScreenshotPrice.build(reading, zh, en, new ArrayList<>(), tiers);
        String ai = o.has("ai") ? o.optString("ai") : null;
        if (!r.missing.isEmpty() && ai != null) ScreenshotMods.applyPicks(r.missing, ai, zh);
        r.aiAnswer = ai;
        ScreenshotPrice.settle(r);
        JSONArray notes = o.optJSONArray("notes");
        if (notes != null) {
            r.notes.clear();
            for (int i = 0; i < notes.length(); i++) r.notes.add(notes.optString(i));
        }
        r.typeOn = o.optBoolean("typeOn", r.typeOn);
        r.linksOn = o.optBoolean("linksOn", r.linksOn);
        r.gemLevelOn = o.optBoolean("gemLevelOn", r.gemLevelOn);
        r.qualityOn = o.optBoolean("qualityOn", r.qualityOn);
        r.mapTierOn = o.optBoolean("mapTierOn", r.mapTierOn);
        r.itemLevelOn = o.optBoolean("itemLevelOn", r.itemLevelOn);
        r.influencesOn = o.optBoolean("influencesOn", r.influencesOn);
        r.corruptedOn = o.optBoolean("corruptedOn", r.corruptedOn);
        r.blighted = o.optBoolean("blighted", r.blighted);
        r.blightRavaged = o.optBoolean("blightRavaged", r.blightRavaged);
        JSONArray rows = o.optJSONArray("rows");
        List<ScreenshotPrice.Row> left = new ArrayList<>(r.rows);
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject x = rows.getJSONObject(i);
            for (ScreenshotPrice.Row row : left) {
                if (!row.condition.id.equals(x.optString("id"))) continue;
                row.on = x.optBoolean("on", row.on);
                row.condition.min = x.has("min") ? Integer.valueOf(x.getInt("min")) : null;
                row.condition.max = x.has("max") ? Integer.valueOf(x.getInt("max")) : null;
                left.remove(row);
                break;
            }
        }
        return r;
    }

    static void save(File dir, ScreenshotPrice.Result r) throws Exception {
        if (r == null || r.reading == null || r.reading.raw == null || r.reading.raw.isEmpty()) return;
        File tmp = new File(dir, FILE + ".tmp"), f = new File(dir, FILE);
        try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(toJson(r).toString().getBytes(StandardCharsets.UTF_8)); }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw new java.io.IOException("存檔失敗"); }
    }

    /** 讀存檔；沒有或壞掉回 null（壞掉的順便刪掉）。 */
    static JSONObject load(File dir) {
        File f = new File(dir, FILE);
        if (!f.isFile()) return null;
        try {
            return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (Exception broken) {
            f.delete();
            return null;
        }
    }
}
