package tw.poepocket.reader;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where PoB share codes can be fetched from: the same sites and raw-code URLs Path of Building
 * itself imports from (src/Modules/BuildSiteTools.lua, buildSites.websiteList, PoB Community
 * 2026-11-24). Only these fixed URL shapes are fetched; a pasted link is never fetched as-is.
 * Build guide sites without a raw endpoint (mobalytics, Cloudflare-protected) open in the
 * overlay web view instead, where pressing the page's 「Copy PoB」 hands the code to the app.
 */
final class PobSources {
    private PobSources() {}

    /** {label, link pattern (group 1 = id), raw URL with %s}. */
    static final String[][] SITES = {
        {"Maxroll", "^https?://(?:www\\.)?maxroll\\.gg/poe/pob/([^\\s?#]+)", "https://maxroll.gg/poe/api/pob/%s"},
        {"pob.codes", "^https?://pob\\.codes/b/([^?\\s#]+)", "https://api.pob.codes/%s/raw"},
        {"pobb.in", "^https?://pobb\\.in/(?:u/[^/\\s]+/)?([A-Za-z0-9_-]+)/?(?:raw)?/?$", "https://pobb.in/pob/%s"},
        {"poe.ninja", "^https?://poe\\.ninja/(?:poe1/)?pob/(\\w+)/?$", "https://poe.ninja/poe1/pob/raw/%s"},
        {"Pastebin", "^https?://pastebin\\.com/(?:raw/)?(\\w+)/?$", "https://pastebin.com/raw/%s"},
        {"PastebinP", "^https?://pastebinp\\.com/(?:raw/)?(\\w+)/?$", "https://pastebinp.com/raw/%s"},
        {"Rentry", "^https?://rentry\\.co/(\\w+)/?$", "https://rentry.co/paste/%s/raw"},
        {"poedb.tw", "^https?://poedb\\.tw/pob/([A-Za-z0-9_-]{1,80})(?:/raw)?/?$", "https://poedb.tw/pob/%s/raw"},
        {"poedb.tw", "^https://poedb\\.tw/(?:tw|us|en|cn)/PathOfBuilding\\?id=([A-Za-z0-9_-]{1,80})(?:#[^\\s]*)?$", "https://poedb.tw/pob/%s/raw"},
    };

    /** Build guide sites opened in the overlay web view (copy the code there). */
    static final String[] PAGE_HOSTS = {"mobalytics.gg", "www.mobalytics.gg", "maxroll.gg", "www.maxroll.gg", "pobb.in", "poe.ninja", "pohx.net", "www.pohx.net"};

    /** Raw-code URL for a supported share link, or null. */
    static String rawUrl(String link) {
        if (link == null) return null;
        String t = link.trim();
        for (String[] site : SITES) {
            Matcher m = Pattern.compile(site[1], Pattern.CASE_INSENSITIVE).matcher(t);
            if (m.find()) return String.format(site[2], m.group(1));
        }
        return null;
    }

    static String label(String link) {
        for (String[] site : SITES) if (Pattern.compile(site[1], Pattern.CASE_INSENSITIVE).matcher(link.trim()).find()) return site[0];
        return "";
    }

    /** A build guide page to open in the overlay (not a raw-code link). */
    static boolean pageHost(String url) {
        try {
            java.net.URI uri = java.net.URI.create(url.trim());
            if (!"https".equals(uri.getScheme())) return false;
            for (String host : PAGE_HOSTS) if (host.equals(uri.getHost())) return true;
        } catch (RuntimeException ignored) {}
        return false;
    }

    /** Downloads the code from a raw URL produced by {@link #rawUrl} (background thread). */
    static String fetch(String raw) throws java.io.IOException {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(raw).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", AppraiserEngine.APP_AGENT);
        try {
            int status = c.getResponseCode();
            if (status == 404) throw new java.io.IOException("這個分享連結找不到（可能已刪除）");
            if (status != 200) throw new java.io.IOException("分享網站暫時無法讀取（HTTP " + status + "）");
            try (java.io.InputStream in = c.getInputStream()) {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) != -1; ) {
                    out.write(buf, 0, n);
                    if (out.size() > 4_000_000) throw new java.io.IOException("分享內容太大");
                }
                return extractCode(out.toString("UTF-8"));
            }
        } finally {c.disconnect();}
    }

    /** The code itself, also when a site wraps it (JSON {"code"/"pobCode"/"buildCode": …} or whitespace). */
    static String extractCode(String body) {
        String t = body.trim();
        if (t.startsWith("{")) {
            Matcher m = Pattern.compile("\"(?:code|pobCode|buildCode|pob)\"\\s*:\\s*\"([A-Za-z0-9_\\-+/=]+)\"").matcher(t);
            if (m.find()) return m.group(1);
        }
        return t.replaceAll("\\s+", "");
    }
}
