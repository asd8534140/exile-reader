package tw.poepocket.reader;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;

final class AiLookup {
    static final class Connection {
        final URI endpoint;
        final String token;

        Connection(String endpoint,String token) {
            this.endpoint=httpsUrl(endpoint);
            if (this.endpoint==null || this.endpoint.getRawQuery()!=null) {
                throw new IllegalArgumentException("請輸入完整的 HTTPS 伺服器網址。");
            }
            if (!token.matches("[A-Za-z0-9_-]{32,128}") || token.startsWith("sk-")) {
                throw new IllegalArgumentException("請填入伺服器的連線碼，至少 32 個英數字、破折號或底線。");
            }
            this.token=token;
        }
    }

    static final class Source {
        final String title;
        final URI url;

        Source(String title,URI url) {this.title=title;this.url=url;}
    }

    static final class Answer {
        final String text;
        final List<Source> sources;
        final String version;
        final boolean cached;

        Answer(String text,List<Source> sources,String version,boolean cached) {
            this.text=text;this.sources=sources;this.version=version;this.cached=cached;
        }
    }

    static Answer search(Connection connection,String query,SearchEvidence evidence,int budget) throws Exception {
        JSONObject usage=usage(connection,budget);
        if (!usage.optBoolean("enabled")) throw new IOException("伺服器的付費 AI 尚未啟用。");
        JSONObject payload=new JSONObject().put("query",query).put("monthly_usd",budget)
            .put("version",evidence.version).put("requires_current",ReaderTerms.needsCurrentSource(query))
            .put("sources",evidence.sources).put("budget_protocol",1);
        return parse(request(connection,connection.endpoint,payload));
    }

    static JSONObject usage(Connection connection,int budget) throws Exception {
        URI endpoint=connection.endpoint.resolve("usage?monthly_usd="+budget);
        JSONObject result=request(connection,endpoint,null);
        if (result.optInt("budget_protocol")!=1) throw new IOException("請更新成支援預算管控的 AI 伺服器。");
        return result;
    }

    static JSONObject vision(Connection connection,String png,int budget) throws Exception {
        JSONObject usage=usage(connection,budget);
        if (!usage.optBoolean("enabled") || !usage.optBoolean("vision"))
            throw new IOException("請先更新並啟用支援圖片辨識的 AI 伺服器。");
        return request(connection,connection.endpoint.resolve("vision"),new JSONObject().put("image",png)
            .put("confirmed",true).put("monthly_usd",budget).put("budget_protocol",1));
    }

    static JSONObject prices(Connection connection,PriceLookup item,String league) throws Exception {
        return request(connection,connection.endpoint.resolve("price"),new JSONObject()
            .put("type",item.type).put("name",item.english).put("league",league)
            .put("exact",item.itemText).put("corrupted",item.corrupted).put("links",item.links));
    }

    private static JSONObject request(Connection connection,URI url,JSONObject payload) throws Exception {
        HttpsURLConnection http=(HttpsURLConnection)url.toURL().openConnection();
        try {
            http.setConnectTimeout(8000);
            http.setReadTimeout(50000);
            http.setInstanceFollowRedirects(false);
            http.setRequestProperty("Authorization","Bearer "+connection.token);
            http.setRequestProperty("Accept","application/json");
            if (payload!=null) {
                byte[] data=payload.toString().getBytes(StandardCharsets.UTF_8);
                http.setRequestMethod("POST");
                http.setRequestProperty("Content-Type","application/json; charset=utf-8");
                http.setDoOutput(true);
                http.setFixedLengthStreamingMode(data.length);
                try (java.io.OutputStream out=http.getOutputStream()) {out.write(data);}
            }
            int status=http.getResponseCode();
            if (status!=200) {
                if (status==401 || status==403) throw new IOException("AI 伺服器拒絕連線，請確認連線碼與 API 設定。");
                if (status==404) throw new IOException("找不到 AI 查詢端點，請確認網址。");
                if (status==429) throw new IOException("AI 查詢已達預算或頻率限制，可繼續使用免費搜尋。");
                if (status==402) throw new IOException("AI 已達預算上限，免費搜尋仍可使用。");
                if (status==422) throw new IOException("缺少可核對的來源，這次未送出付費查詢。");
                if (status==504) throw new IOException("AI 回答逾時，請稍後重試。");
                if (status==503) throw new IOException("AI 伺服器尚未完成設定。");
                throw new IOException("AI 伺服器暫時無法回答。");
            }
            try (InputStream in=http.getInputStream()) {
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] buffer=new byte[4096];
                int read;
                while ((read=in.read(buffer))!=-1) {
                    if (bytes.size()+read>65536) throw new IOException("AI 回傳的內容太長。");
                    bytes.write(buffer,0,read);
                }
                return new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
            }
        } finally {
            http.disconnect();
        }
    }

    private static Answer parse(JSONObject data) throws Exception {
        String answer=data.optString("answer","").trim();
        if (answer.isEmpty()) throw new IOException("AI 沒有回傳回答。");
        List<Source> sources=new ArrayList<>();
        JSONArray items=data.optJSONArray("sources");
        if (items!=null) for (int i=0;i<Math.min(items.length(),8);i++) {
            JSONObject item=items.optJSONObject(i);
            if (item==null) continue;
            URI url=httpsUrl(item.optString("url",""));
            if (url==null) continue;
            String title=item.optString("title","").trim();
            sources.add(new Source(title.isEmpty()?url.getHost():title,url));
        }
        return new Answer(answer,sources,data.optString("version","版本未核實"),data.optBoolean("cached"));
    }

    private static URI httpsUrl(String value) {
        try {
            URI url=new URI(value);
            if ("https".equalsIgnoreCase(url.getScheme()) && url.getHost()!=null
                && url.getRawUserInfo()==null && url.getRawFragment()==null) return url;
        } catch (java.net.URISyntaxException ignored) {}
        return null;
    }
}
