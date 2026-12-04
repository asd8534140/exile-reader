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
 * PoB 筆記「原地純翻譯」：只做忠實直譯，不准 AI 加建議、解釋或總結。
 * PoB 的顏色碼（^xRRGGBB、^0–^9）先換成 ⟦n⟧ 記號交給 AI 原樣保留，翻完再換回去，所以顏色與分段條列留得住。
 * 專有名詞附上本機字庫的「英文＝台服名稱」對照表（只給筆記裡出現的），不把整本字庫丟給 AI。
 * 翻好的結果以筆記內容的 SHA-256 存在手機（同一份筆記只翻一次）。這裡沒有 Android 相依，離線可測。
 */
final class PobNotesTranslator {
    private static final Pattern CODE = Pattern.compile("\\^(x[0-9A-Fa-f]{6}|[0-9])");
    private static final Pattern TOKEN = Pattern.compile("⟦\\s*(\\d+)\\s*⟧");
    private static final Pattern WORD = Pattern.compile("[A-Za-z][A-Za-z'’-]*");
    static final int CHUNK = 2500;

    private PobNotesTranslator() {}

    static final class Encoded {
        final String text;
        final List<String> codes;
        Encoded(String text, List<String> codes) { this.text = text; this.codes = codes; }
    }

    /** 顏色碼換成 ⟦0⟧、⟦1⟧…（記下原本的碼）。 */
    static Encoded encode(String notes) {
        List<String> codes = new ArrayList<>();
        Matcher m = CODE.matcher(notes == null ? "" : notes);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement("⟦" + codes.size() + "⟧"));
            codes.add(m.group());
        }
        m.appendTail(out);
        return new Encoded(out.toString(), codes);
    }

    /** ⟦n⟧ 換回原本的顏色碼；AI 自己多寫、寫錯的記號直接拿掉（不會出現在畫面上）。 */
    static String decode(String text, List<String> codes) {
        Matcher m = TOKEN.matcher(text == null ? "" : text);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            int i;
            try { i = Integer.parseInt(m.group(1)); } catch (NumberFormatException tooBig) { i = -1; }
            m.appendReplacement(out, Matcher.quoteReplacement(i >= 0 && i < codes.size() ? codes.get(i) : ""));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** 切成每段不超過 max 字（在空行或換行切，不切斷句子）；一段就夠時回傳一段。 */
    static List<String> chunks(String text, int max) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String para : text.split("\n\n", -1)) {
            String add = cur.length() == 0 ? para : "\n\n" + para;
            if (cur.length() > 0 && cur.length() + add.length() > max) { out.add(cur.toString()); cur.setLength(0); add = para; }
            if (add.length() > max) {   // 很長的一段：改在換行切
                for (String line : add.split("\n", -1)) {
                    String piece = cur.length() == 0 ? line : "\n" + line;
                    if (cur.length() > 0 && cur.length() + piece.length() > max) { out.add(cur.toString()); cur.setLength(0); piece = line; }
                    cur.append(piece);
                }
            } else cur.append(add);
        }
        if (cur.length() > 0 || out.isEmpty()) out.add(cur.toString());
        return out;
    }

    /** 只翻譯、不加料的規定（每家 AI 都用同一份）。 */
    static String system() {
        return "你是《流亡黯道》（Path of Exile）台服玩家的翻譯員，只做一件事：把使用者給的 Path of Building 筆記忠實直譯成台灣繁體中文。\n"
            + "規則：\n"
            + "1. 只輸出譯文本身。不要開場白、不要說明、不要總結，也不要加任何原文沒有的建議、解釋、評論或流派分析。\n"
            + "2. 逐句翻譯，保留原本的順序、換行、空行、條列符號、縮排與數字；不要合併、刪減或補寫句子。\n"
            + "3. 形如 ⟦數字⟧ 的記號是顏色標記，必須原封不動地留在原本對應的文字前面，不可刪除、改寫、增加或移到別的句子。\n"
            + "4. 裝備、技能、輔助寶石、天賦、昇華、野獸、地圖、通貨等遊戲專有名詞用台服官方中文名稱；對照表裡有的一定照對照表；不確定的專有名詞保留英文原文。\n"
            + "5. 網址、PoB 分享碼、按鍵名稱與數值保留原樣。";
    }

    static String prompt(String chunk, List<String[]> glossary, int part, int parts) {
        StringBuilder b = new StringBuilder();
        if (!glossary.isEmpty()) {
            b.append("對照表（英文 = 台服名稱）：\n");
            for (String[] g : glossary) b.append(g[0]).append(" = ").append(g[1]).append('\n');
            b.append('\n');
        }
        b.append(parts > 1 ? "要翻譯的筆記（第 " + (part + 1) + "／" + parts + " 段，只翻這一段）：\n" : "要翻譯的筆記：\n");
        b.append("<<<\n").append(chunk).append("\n>>>\n只輸出譯文。");
        return b.toString();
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
            return zh.isEmpty() ? null : new String[]{zh, o.optString("by")};
        } catch (Exception broken) {
            f.delete();
            return null;
        }
    }

    static void save(File dir, String notes, String zh, String by) throws Exception {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("沒辦法建立翻譯資料夾");
        File tmp = new File(dir, hash(notes) + ".tmp"), f = new File(dir, hash(notes) + ".json");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(new JSONObject().put("zh", zh).put("by", by == null ? "" : by).put("time", System.currentTimeMillis()).toString().getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw new java.io.IOException("存檔失敗"); }
    }
}
