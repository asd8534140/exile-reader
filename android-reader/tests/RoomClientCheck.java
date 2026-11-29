package tw.poepocket.reader;

import java.util.Map;

/** 聊天室用戶端的純邏輯檢查（不需 Android、不連網）：網址只收 https 原點；標頭格式固定。 */
public final class RoomClientCheck {
    static int fail = 0;
    static void check(boolean ok, String what) {System.out.println((ok ? "  ok   " : "  FAIL ") + what); if (!ok) fail++;}
    static boolean rejects(String url) {try {RoomClient.normalizeUrl(url); return false;} catch (IllegalArgumentException e) {return true;}}

    public static void main(String[] a) {
        check("https://teach-room.asd8534140.workers.dev".equals(RoomClient.normalizeUrl("  https://teach-room.asd8534140.workers.dev/  ")), "網址去掉空白與結尾斜線");
        check("https://example.com:8443".equals(RoomClient.normalizeUrl("https://example.com:8443")), "可帶連接埠");
        check(rejects("http://teach-room.example.workers.dev"), "http 被拒（密碼不能走明文）");
        check(rejects("https://user:pw@example.com"), "網址內嵌帳密被拒");
        check(rejects("https://example.com/api/rulepack"), "帶路徑被拒（只收原點）");
        check(rejects("https://exa mple.com") && rejects("") && rejects(null) && rejects("javascript:alert(1)") && rejects("file:///sdcard/x"), "空白／空值／其他協定被拒");
        Map<String, String> h = RoomClient.headers("tok", "abcdef0123456789", 1700000000L);
        check("Bearer tok".equals(h.get("Authorization")) && "abcdef0123456789".equals(h.get("X-Nonce")) && "1700000000".equals(h.get("X-Time")), "標頭：Bearer、nonce、秒級時間");
        check(h.get("User-Agent").startsWith("PoeReader-room/"), "帶明確的 User-Agent（Cloudflare 會擋 Java 預設）");
        // 密碼綁定網址：換網址不重填密碼 → 不能存（舊密碼不送新主機）
        check(RoomClient.needsNewToken("https://a.workers.dev", true, "https://b.workers.dev", ""), "換網址沒重填密碼 → 要求重填");
        check(RoomClient.needsNewToken("https://a.workers.dev", true, "https://b.workers.dev", null), "換網址密碼是 null → 要求重填");
        check(!RoomClient.needsNewToken("https://a.workers.dev", true, "https://b.workers.dev", "new"), "換網址有新密碼 → 可存");
        check(!RoomClient.needsNewToken("https://a.workers.dev", true, "https://a.workers.dev", ""), "同網址不重填 → 沿用");
        check(!RoomClient.needsNewToken("", false, "https://b.workers.dev", ""), "第一次設定 → 沒有舊密碼可外洩");
        System.out.println(fail == 0 ? "PASS: room client check" : "FAILED: " + fail);
        if (fail > 0) System.exit(1);
    }
}
