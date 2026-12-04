package tw.poepocket.reader;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * PoB 筆記「原地純翻譯」：只做逐行忠實直譯，不准 AI 加建議、解釋或總結。
 * 1.29.15 起：送出前先清掉行內顏色碼（^xRRGGBB、^0–^9），只保留換行與排版——寧可譯文沒顏色，也不要因為
 * 顏色記號害 AI 整排漏翻；長筆記每批約 {@link #BATCH_LINES} 行依序送出、照順序接回；某批回來還殘留大量英文就自動重翻一次。
 * 專有名詞附上本機字庫的「英文＝台服名稱」對照表（只給筆記裡出現的），不把整本字庫丟給 AI。
 * 翻好的結果以筆記內容的 SHA-256 存在手機（同一份筆記只翻一次；「重翻」會先刪掉）。這裡沒有 Android 相依，離線可測。
 */
final class PobNotesTranslator {
    private static final Pattern CODE = Pattern.compile("\\^(x[0-9A-Fa-f]{6}|[0-9])");
    private static final Pattern WORD = Pattern.compile("[A-Za-z][A-Za-z'’-]*");
    /** 每批大約幾行（到 25 行後遇到空行就切，最多 30 行）。 */
    static final int BATCH_LINES = 28, BATCH_MIN = 25, BATCH_MAX = 30;
    /** 一批的字數上限（極長的單行時保護用）。 */
    static final int BATCH_CHARS = 3000;
    /** 存檔格式版本：舊版（帶顏色記號、整大段送出）翻的存檔不再沿用，免得留著漏翻的結果。 */
    static final int FORMAT = 2;

    private PobNotesTranslator() {}

    /** 清掉行內顏色碼、統一換行、去掉行尾空白；換行與空行全部保留。 */
    static String clean(String notes) {
        String s = CODE.matcher(notes == null ? "" : notes).replaceAll("");
        s = s.replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder out = new StringBuilder();
        String[] lines = s.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            out.append(lines[i].replaceAll("[ \t]+$", ""));
        }
        return out.toString().replaceAll("^\n+", "").replaceAll("\n+$", "");
    }

    /**
     * 按行切批：滿 {@link #BATCH_MIN} 行後遇到空行就切（段落不拆開），最多 {@link #BATCH_MAX} 行或 {@link #BATCH_CHARS} 字。
     * 每批用 "\n" 接回去就是原文。
     */
    static List<String> batches(String text) {
        List<String> out = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        int chars = 0;
        for (String line : (text == null ? "" : text).split("\n", -1)) {
            boolean full = cur.size() >= BATCH_MAX || (!cur.isEmpty() && chars + line.length() > BATCH_CHARS)
                || (cur.size() >= BATCH_MIN && line.trim().isEmpty());
            if (full) { out.add(String.join("\n", cur)); cur.clear(); chars = 0; }
            cur.add(line);
            chars += line.length() + 1;
        }
        if (!cur.isEmpty() || out.isEmpty()) out.add(String.join("\n", cur));
        return out;
    }

    /** 只翻譯、不加料的規定（每家 AI 都用同一份）。 */
    static String system() {
        return "你是《流亡黯道》（Path of Exile）台服玩家的翻譯員，只做一件事：把使用者給的 Path of Building 筆記逐行忠實直譯成台灣繁體中文（流亡黯道台服用語）。\n"
            + "規則：\n"
            + "1. 只輸出譯文本身。不要開場白、不要說明、不要總結，也不要加任何原文沒有的建議、解釋、評論或流派分析。\n"
            + "2. 逐行翻譯：原文每一行都要有對應的一行譯文，行數、順序、空行、條列符號、縮排與數字都和原文一樣；不可跳過、合併、刪減或補寫任何一行。\n"
            + "3. 每一句英文說明都要翻成中文，不可整句保留英文；只有查不到台服名稱的專有名詞可以保留英文。\n"
            + "4. 裝備、技能、輔助寶石、天賦、昇華、野獸、地圖、通貨等遊戲專有名詞用台服官方中文名稱；對照表裡有的一定照對照表。\n"
            + "5. 網址、PoB 分享碼、按鍵名稱與數值保留原樣。";
    }

    static String prompt(String batch, List<String[]> glossary, int part, int parts) {
        StringBuilder b = new StringBuilder();
        if (!glossary.isEmpty()) {
            b.append("對照表（英文 = 台服名稱）：\n");
            for (String[] g : glossary) b.append(g[0]).append(" = ").append(g[1]).append('\n');
            b.append('\n');
        }
        int lines = batch.split("\n", -1).length;
        b.append(parts > 1 ? "要翻譯的筆記（第 " + (part + 1) + "／" + parts + " 批，只翻這一批）" : "要翻譯的筆記");
        b.append("，共 ").append(lines).append(" 行，譯文也要剛好 ").append(lines).append(" 行、一行對一行：\n");
        b.append("<<<\n").append(batch).append("\n>>>\n只輸出譯文，逐行直譯，不可跳過任何一行英文。");
        return b.toString();
    }

    /** 第一次回來還殘留大量英文時，重翻那一批用的加強提醒。 */
    static String retryPrompt(String batch, List<String[]> glossary, int part, int parts) {
        return prompt(batch, glossary, part, parts)
            + "\n（上一次的譯文漏翻了很多英文句子。這次請每一行都翻成中文，只有查不到台服名稱的專有名詞才保留英文。）";
    }

    /**
     * 這一批譯文是不是還殘留大量英文（漏翻）：原文英文字母很多，譯文裡的英文字母還剩四成以上，
     * 或中文行數明顯比原文少，就算漏翻。
     */
    static boolean untranslated(String source, String reply) {
        int src = latin(source), out = latin(reply);
        if (reply == null || reply.trim().isEmpty()) return true;
        if (src >= 40 && out * 10 >= src * 4) return true;
        int srcLines = 0, outLines = 0;
        for (String l : source.split("\n")) if (latin(l) >= 8) srcLines++;
        for (String l : reply.split("\n")) if (!l.trim().isEmpty()) outLines++;
        return srcLines >= 4 && outLines * 10 < srcLines * 6;
    }

    private static int latin(String s) {
        int n = 0;
        for (int i = 0; s != null && i < s.length(); i++) {
            char ch = s.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')) n++;
        }
        return n;
    }

    /** 拿掉 AI 偶爾多加的外框（``` 、<<< >>>、「以下是翻譯：」這種開頭）。 */
    static String cleanReply(String reply) {
        String s = reply == null ? "" : reply.replace("\r\n", "\n").trim();
        if (s.startsWith("```")) {
            int nl = s.indexOf('\n');
            s = nl < 0 ? "" : s.substring(nl + 1);
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
            s = s.trim();
        }
        s = s.replaceFirst("^<<<\\s*\n?", "").replaceFirst("\n?\\s*>>>$", "");
        s = s.replaceFirst("^(以下是|以下為|這是)?[^\n]{0,12}(翻譯|譯文)[^\n]{0,12}[:：]\\s*\n", "");
        return s.trim();
    }

    /**
     * 筆記裡出現的遊戲名稱（1～5 個英文字的片語，用本機字庫查台服名稱；長的優先），最多 limit 條。
     * zhOf：英文 → 台服名稱（查不到回 null）。
     */
    static List<String[]> glossary(String plain, Function<String, String> zhOf, int limit) {
        Map<String, String> found = new LinkedHashMap<>();
        if (plain == null || zhOf == null) return new ArrayList<>();
        for (String line : plain.split("\n")) {
            List<String> words = new ArrayList<>();
            for (Matcher m = WORD.matcher(line); m.find(); ) words.add(m.group());
            for (int i = 0; i < words.size() && found.size() < limit; ) {
                int used = 1;
                if (Character.isUpperCase(words.get(i).charAt(0))) {
                    for (int n = Math.min(5, words.size() - i); n >= 1; n--) {
                        String phrase = String.join(" ", words.subList(i, i + n));
                        if (phrase.length() < 4) continue;
                        if (found.containsKey(phrase)) { used = n; break; }
                        String zh;
                        try { zh = zhOf.apply(phrase); } catch (RuntimeException bad) { zh = null; }
                        if (zh != null && !zh.isEmpty() && !zh.equalsIgnoreCase(phrase)) { found.put(phrase, zh); used = n; break; }
                    }
                }
                i += used;
            }
        }
        List<String[]> out = new ArrayList<>();
        for (Map.Entry<String, String> e : found.entrySet()) out.add(new String[]{e.getKey(), e.getValue()});
        return out;
    }

    /** 英文作者的筆記（拉丁字母遠多於中文字）：才提供翻譯。 */
    static boolean english(String notes) {
        int latin = 0, han = 0;
        for (int i = 0; notes != null && i < notes.length(); i++) {
            char ch = notes.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')) latin++;
            else if (ch >= 0x4E00 && ch <= 0x9FFF) han++;
        }
        return latin > han * 2 && latin > 40;
    }

    static String hash(String notes) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest((notes == null ? "" : notes).getBytes(StandardCharsets.UTF_8));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 16; i++) s.append(String.format(Locale.ROOT, "%02x", d[i]));
            return s.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            return Integer.toHexString((notes == null ? "" : notes).hashCode());
        }
    }

    /** 存好的翻譯：{譯文, 用哪家 AI}；沒翻過回 null。 */
    static String[] load(File dir, String notes) {
        File f = new File(dir, hash(notes) + ".json");
        if (!f.isFile()) return null;
        try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            String zh = o.optString("zh");
            if (o.optInt("v") < FORMAT) { f.delete(); return null; }   // 舊版翻的（可能漏翻）：不再沿用
            return zh.isEmpty() ? null : new String[]{zh, o.optString("by")};
        } catch (Exception broken) {
            f.delete();
            return null;
        }
    }

    /** 「重翻」：先刪掉這份筆記的舊翻譯，再重新翻。 */
    static void forget(File dir, String notes) {
        new File(dir, hash(notes) + ".json").delete();
        new File(dir, hash(notes) + ".tmp").delete();
    }

    static void save(File dir, String notes, String zh, String by) throws Exception {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("沒辦法建立翻譯資料夾");
        File tmp = new File(dir, hash(notes) + ".tmp"), f = new File(dir, hash(notes) + ".json");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(new JSONObject().put("zh", zh).put("by", by == null ? "" : by).put("v", FORMAT).put("time", System.currentTimeMillis()).toString().getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw new java.io.IOException("存檔失敗"); }
    }
}
