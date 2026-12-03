package tw.poepocket.reader;

import java.net.URI;
import java.net.URLDecoder;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local reading model. A site link is opened in its original browser view; only user-pasted text is parsed. */
final class GuideDocument {
    enum Provider {
        MOBALYTICS("Mobalytics"), MAXROLL("Maxroll"), POHX("Pohx"), POBBIN("pobb.in");
        final String label;
        Provider(String label) {this.label=label;}
    }

    static final class Source {
        final Provider provider;
        final String url, variant;
        private Source(Provider provider,String url,String variant) {
            this.provider=provider;
            this.url=url;
            this.variant=variant;
        }
    }

    static final class Stage {
        final String heading, original, translation, pob;
        Stage(String heading,String original,String translation,String pob) {
            this.heading=bounded(heading,160);
            this.original=bounded(original,MAX_TEXT);
            this.translation=bounded(translation,MAX_TEXT);
            this.pob=boundPob(pob);
        }
    }

    static final int MAX_TEXT=96_000;
    private static final int MAX_STAGES=32;
    private static final Pattern HEADING=Pattern.compile("(?m)^##[ \t]+([^\r\n]+)\r?$");
    private static final Pattern VARIANT=Pattern.compile(
        "activeVariantId,([a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12})");

    final Source source;
    final String title, author, gameVersion;
    final LocalDate updated;
    final List<Stage> stages;

    GuideDocument(Source source,String title,String author,String gameVersion,LocalDate updated,List<Stage> stages) {
        if (stages.size()>MAX_STAGES) throw new IllegalArgumentException("攻略階段太多");
        int size=0;
        for (Stage stage:stages) size+=stage.original.length()+stage.translation.length();
        if (size>MAX_TEXT) throw new IllegalArgumentException("攻略文字太長");
        this.source=source;
        this.title=bounded(title,200);
        this.author=bounded(author,100);
        this.gameVersion=bounded(gameVersion,60);
        this.updated=updated;
        this.stages=Collections.unmodifiableList(new ArrayList<>(stages));
    }

    static Source source(String input) {
        if (input==null || input.length()>4_000) return null;
        final URI parsed;
        String url=input.trim();
        try {parsed=URI.create(url);}
        catch (IllegalArgumentException malformed) {return null;}
        if (!"https".equalsIgnoreCase(parsed.getScheme()) || parsed.getHost()==null
            || parsed.getRawUserInfo()!=null || parsed.getPort()!=-1) return null;
        String host=parsed.getHost().toLowerCase(Locale.ROOT);
        if (host.startsWith("www.")) host=host.substring(4);
        String path=parsed.getRawPath();
        if (path==null || !path.equals(parsed.normalize().getRawPath())) return null;
        if ("mobalytics.gg".equals(host) && path.matches("^/poe/(?:builds|build-guides)/[a-zA-Z0-9_-]+/?$")) {
            return new Source(Provider.MOBALYTICS,url,variant(parsed.getRawQuery()));
        }
        if ("maxroll.gg".equals(host) && path.matches("^/poe/build-guides/[a-zA-Z0-9_-]+/?$")) {
            return new Source(Provider.MAXROLL,url,null);
        }
        if ("pohx.net".equals(host)) return new Source(Provider.POHX,url,null);
        if ("pobb.in".equals(host) && PobSources.rawUrl(url)!=null) return new Source(Provider.POBBIN,url,null);
        return null;
    }

    private static String variant(String rawQuery) {
        if (rawQuery==null) return null;
        String candidate=null;
        for (String param:rawQuery.split("&")) {
            String[] parts=param.split("=",2);
            if (parts.length!=2 || !parts[0].startsWith("ws-")) continue;
            final String decoded;
            try {decoded=URLDecoder.decode(parts[1],"UTF-8");}
            catch (java.io.UnsupportedEncodingException | IllegalArgumentException malformed) {continue;}
            Matcher id=VARIANT.matcher(decoded);
            if (!id.matches()) continue;
            if (candidate!=null && !candidate.equalsIgnoreCase(id.group(1))) return null;
            candidate=id.group(1);
        }
        return candidate;
    }

    /** ## headings declare stages. Other headings, prose and values remain as pasted. */
    static GuideDocument fromPaste(Source source,String title,String author,String version,LocalDate updated,String text) {
        List<Stage> stages=new ArrayList<>();
        String body=bounded(text,MAX_TEXT);
        Matcher headings=HEADING.matcher(body);
        String name="原文";
        int start=0;
        while (headings.find()) {
            if (stages.size()==MAX_STAGES) throw new IllegalArgumentException("攻略階段太多");
            if (start>0 || !body.substring(start,headings.start()).trim().isEmpty()) {
                stages.add(new Stage(name,body.substring(start,headings.start()),"",""));
            }
            name=headings.group(1).trim();
            start=headings.end();
        }
        if (start>0 || !body.trim().isEmpty()) stages.add(new Stage(name,body.substring(start),"",""));
        return new GuideDocument(source,title,author,version,updated,stages);
    }

    GuideDocument withStageDetails(int index,String translation,String explicitPob) {
        List<Stage> copy=new ArrayList<>(stages);
        Stage before=copy.get(index);
        copy.set(index,new Stage(before.heading,before.original,translation,explicitPob));
        return new GuideDocument(source,title,author,gameVersion,updated,copy);
    }

    String confirmedPob(int stage) {
        String value=stages.get(stage).pob;
        if (value.isEmpty() && source!=null && source.provider==Provider.POBBIN) return source.url;
        return value.isEmpty()?null:value;
    }

    private static String boundPob(String input) {
        String value=bounded(input,640_000).trim();
        if (value.isEmpty() || PobSources.rawUrl(value)!=null) return value;
        if (PobCode.looksLikeCode(value)) {
            try {PobCode.parse(value);return value;}
            catch (java.io.IOException unreadable) {/* reply with the same input guidance */}
        }
        throw new IllegalArgumentException("請貼上可匯入的 PoB 連結或完整分享碼");
    }

    private static String bounded(String text,int limit) {
        if (text==null) return "";
        if (text.length()>limit) throw new IllegalArgumentException("欄位超過長度上限");
        return text;
    }
}
