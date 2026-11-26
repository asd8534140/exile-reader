package tw.poepocket.reader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Reads the public page selected by the user. It keeps article text in memory for this view. */
final class GuideAutoReader {
    private static final String UUID="[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}";
    private static final String VARIANTS="[data-testid=document-ug-build-variants-widget]";
    private static final int MAX_BYTES=2_500_000;
    private static final Pattern LOADOUT_MARK=Pattern.compile("\\{([0-9]{1,3})\\}");

    static final class Variant {
        final String title;
        final GuideDocument.Source target;
        final boolean selected;
        Variant(String title,GuideDocument.Source target,boolean selected) {
            this.title=title;this.target=target;this.selected=selected;
        }
    }

    static final class Read {
        final GuideDocument document;
        final List<Variant> variants;
        Read(GuideDocument document,List<Variant> variants) {
            this.document=document;
            this.variants=Collections.unmodifiableList(new ArrayList<>(variants));
        }
    }

    static final class PobSelection {
        final int tree,skills,items;
        PobSelection(int tree,int skills,int items) {this.tree=tree;this.skills=skills;this.items=items;}
    }

    /** Authors sometimes publish one code for every stage, with matching labels in each set. */
    static PobSelection matchingLoadout(String stage,PobCode.Build build) {
        String mark=loadoutMark(stage);
        if (mark==null) return new PobSelection(-1,-1,-1);
        List<String> trees=new ArrayList<>(),skills=new ArrayList<>(),items=new ArrayList<>();
        for (PobCode.Spec spec:build.specs) trees.add(spec.title);
        for (PobCode.Named<PobCode.SkillGroup> set:build.skillSets) skills.add(set.title);
        for (PobCode.Named<PobCode.Item> set:build.itemSets) items.add(set.title);
        return new PobSelection(match(trees,mark),match(skills,mark),match(items,mark));
    }

    private static int match(List<String> titles,String mark) {
        int found=-1;
        for (int i=0;i<titles.size();i++) {
            if (!mark.equals(loadoutMark(titles.get(i)))) continue;
            if (found!=-1) return -1;
            found=i;
        }
        return found;
    }

    private static String loadoutMark(String title) {
        Matcher matches=LOADOUT_MARK.matcher(title.replaceAll("\\^(?:x[0-9a-fA-F]{6}|[0-9])",""));
        if (!matches.find()) return null;
        String first=matches.group(1);
        return matches.find()?null:first;
    }

    /** Use on a worker; 403, redirects and unsupported markup fall back to original-site reading. */
    static Read fetch(GuideDocument.Source source) throws IOException {
        if (source==null || source.provider!=GuideDocument.Provider.MOBALYTICS) throw new IOException("Source reader unavailable");
        HttpURLConnection get=(HttpURLConnection)URI.create(source.url).toURL().openConnection();
        get.setRequestProperty("User-Agent",AppraiserEngine.APP_AGENT);
        get.setRequestProperty("Accept","text/html");
        get.setInstanceFollowRedirects(false);
        get.setConnectTimeout(7000);
        get.setReadTimeout(10000);
        try {
            if (get.getResponseCode()!=200 || get.getContentType()==null || !get.getContentType().contains("text/html")) {
                throw new IOException("Use the original guide page");
            }
            try (InputStream stream=get.getInputStream();ByteArrayOutputStream buf=new ByteArrayOutputStream()) {
                byte[] block=new byte[16384];
                for (int n;(n=stream.read(block))!=-1;) {
                    if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
                    if (buf.size()+n>MAX_BYTES) throw new IOException("Guide page too large");
                    buf.write(block,0,n);
                }
                return parse(source,Jsoup.parse(buf.toString("UTF-8"),source.url));
            }
        } finally {get.disconnect();}
    }

    static Read parse(GuideDocument.Source source,Document html) throws IOException {
        JSONObject info=creativeWork(html);
        String title=shorten(info.optString("name"),200);
        if (title.isEmpty()) title=shorten(html.title(),200);
        JSONObject authorObject=info.optJSONObject("author");
        String author=authorObject==null?"":shorten(authorObject.optString("name"),100);
        LocalDate updated=null;
        String date=info.optString("dateModified");
        if (date.length()>=10) {
            try {updated=LocalDate.parse(date.substring(0,10));} catch (java.time.DateTimeException ignored) {}
        }
        List<Variant> variants=variants(source,html);
        Variant active=null;
        for (Variant variant:variants) if (variant.selected) {
            if (active!=null) throw new IOException("Ambiguous guide variant");
            active=variant;
        }
        if (source.variant!=null && (active==null || !source.variant.equalsIgnoreCase(active.target.variant))) {
            throw new IOException("Guide server did not return the selected variant");
        }
        StringBuilder text=new StringBuilder();
        for (Element section:html.select("section[data-widgetid]")) {
            Element headline=section.selectFirst("header h2");
            if (headline==null) continue;
            List<String> paragraphs=new ArrayList<>();
            for (Element p:section.select("p,li")) {
                if (p.closest("blockquote,[hidden],[aria-hidden=true]")!=null) continue;
                String line=p.text().trim();
                if (!line.isEmpty() && !paragraphs.contains(line)) paragraphs.add(line);
            }
            if (!paragraphs.isEmpty()) {
                String block=headline.text()+"\n"+String.join("\n\n",paragraphs)+"\n\n";
                if (text.length()+block.length()>GuideDocument.MAX_TEXT) break;
                text.append(block);
            }
        }
        Set<String> pobs=new LinkedHashSet<>();
        for (Element input:html.select("input[readonly][value][placeholder*=Building]")) {
            String value=input.attr("value").trim();
            if (PobSources.rawUrl(value)!=null || PobCode.looksLikeCode(value)) pobs.add(value);
        }
        String pob=pobs.size()==1?pobs.iterator().next():"";
        List<GuideDocument.Stage> stages=new ArrayList<>();
        String heading=active==null?"來源頁內容":active.title;
        if (!pob.isEmpty() || text.length()>0) {
            try {stages.add(new GuideDocument.Stage(heading,text.toString(),"",pob));}
            catch (IllegalArgumentException unreadable) {stages.add(new GuideDocument.Stage(heading,text.toString(),"",""));}
        }
        if (variants.isEmpty() && stages.isEmpty()) throw new IOException("No public guide content");
        return new Read(new GuideDocument(source,title,author,"",updated,stages),variants);
    }

    private static List<Variant> variants(GuideDocument.Source source,Document html) {
        Element widget=html.selectFirst(VARIANTS+"[data-widgetid]");
        if (widget==null || !widget.attr("data-widgetid").matches(UUID)) return Collections.emptyList();
        String key="ws-"+widget.attr("data-widgetid");
        Map<String,Variant> found=new LinkedHashMap<>();
        for (Element tab:widget.select("[role=tab][data-key]")) {
            String id=tab.attr("data-key");
            if (!id.matches(UUID) || found.size()>=32) continue;
            GuideDocument.Source target=variantLink(source,key,id);
            String label=shorten(tab.text(),160);
            if (target!=null && !label.isEmpty()) found.putIfAbsent(id,new Variant(label,target,"true".equals(tab.attr("aria-selected"))));
        }
        return new ArrayList<>(found.values());
    }

    static GuideDocument.Source variantLink(GuideDocument.Source source,String key,String id) {
        if (source==null || source.provider!=GuideDocument.Provider.MOBALYTICS ||
            !key.matches("ws-"+UUID) || !id.matches(UUID)) return null;
        URI input=URI.create(source.url);
        List<String> params=new ArrayList<>();
        if (input.getRawQuery()!=null) for (String param:input.getRawQuery().split("&")) {
            if (!param.startsWith(key+"=") && !param.isEmpty()) params.add(param);
        }
        params.add(key+"=activeVariantId%2C"+id);
        return GuideDocument.source(input.getScheme()+"://"+input.getRawAuthority()+input.getRawPath()+"?"+String.join("&",params));
    }

    private static JSONObject creativeWork(Document html) {
        for (Element script:html.select("script[type=application/ld+json]")) {
            if (script.data().length()>100000) continue;
            try {
                JSONObject data=new JSONObject(script.data());
                JSONArray graph=data.optJSONArray("@graph");
                if ("CreativeWork".equals(data.optString("@type"))) return data;
                if (graph==null) continue;
                for (int i=0;i<graph.length();i++) {
                    JSONObject work=graph.optJSONObject(i);
                    if (work!=null && "CreativeWork".equals(work.optString("@type"))) return work;
                }
            } catch (org.json.JSONException ignored) {}
        }
        return new JSONObject();
    }

    private static String shorten(String text,int limit) {
        String plain=text.trim();
        return plain.length()<=limit?plain:plain.substring(0,limit);
    }

    private GuideAutoReader() {}
}
