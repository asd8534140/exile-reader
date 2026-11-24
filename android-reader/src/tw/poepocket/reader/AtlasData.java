package tw.poepocket.reader;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AtlasData {
    private static final Pattern TIER_LINE = Pattern.compile("^階級[:：]\\s*(\\d{1,2})$");
    private static final Pattern TIER_QUERY = Pattern.compile("^(?:t|tier|階級)(\\d{1,2})$");
    private static final long CACHE_MS = 45 * 60 * 1000L;
    private static AtlasData cached;

    static final class Node {
        final String name;
        final String slug;
        final String type;
        final float x;
        final float y;
        final int tier;
        private final String normalizedName;
        private final String normalizedSlug;

        Node(String name,String slug,String type,float x,float y,int tier) {
            this.name=name;
            this.slug=slug;
            this.type=type;
            this.x=x;
            this.y=y;
            this.tier=tier;
            normalizedName=Poedb.norm(name);
            normalizedSlug=Poedb.norm(slug);
        }

        String subtitle() {
            if (tier>0) return "T"+tier+" · 基礎階級";
            if ("unique".equals(type)) return "傳奇地圖";
            if ("anomaly".equals(type)) return "輿圖異常";
            if ("magicitem".equals(type)) return "特殊區域";
            return "輿圖地圖";
        }

        int score(String wanted,int tierFilter) {
            if (tierFilter>0) return tier==tierFilter?100:0;
            if (normalizedName.equals(wanted)||normalizedSlug.equals(wanted)) return 100;
            if (normalizedName.startsWith(wanted)||normalizedSlug.startsWith(wanted)) return 80;
            return normalizedName.contains(wanted)||normalizedSlug.contains(wanted)?60:0;
        }
    }

    static final class Edge {
        final float x1;
        final float y1;
        final float x2;
        final float y2;
        Edge(float x1,float y1,float x2,float y2) {
            this.x1=x1;
            this.y1=y1;
            this.x2=x2;
            this.y2=y2;
        }
    }

    final List<Node> nodes;
    final List<Edge> edges;
    final float left;
    final float top;
    final float width;
    final float height;
    private final long loadedAt = System.currentTimeMillis();

    private AtlasData(List<Node> nodes,List<Edge> edges,float[] bounds) {
        this.nodes=nodes;
        this.edges=edges;
        left=bounds[0];
        top=bounds[1];
        width=bounds[2];
        height=bounds[3];
    }

    static synchronized AtlasData load() throws IOException {
        if (cached!=null && System.currentTimeMillis()-cached.loadedAt<CACHE_MS) return cached;
        AtlasData data=parse(Poedb.fetch(Poedb.canonical(PlayerTerms.ATLAS)));
        cached=data;
        return data;
    }

    static AtlasData parse(Document document) throws IOException {
        Element svg=document.selectFirst("#AtlasNodeSVG svg");
        if (svg==null) throw new IOException("編年史目前沒有提供輿圖座標。");
        try {
            String[] viewBox=svg.attr("viewBox").trim().split("[\\s,]+");
            if (viewBox.length!=4) throw new IOException("無法讀取輿圖範圍。");
            float[] bounds=new float[4];
            for(int i=0;i<bounds.length;i++) bounds[i]=Float.parseFloat(viewBox[i]);
            for(float dim:bounds) if(!Float.isFinite(dim)) throw new IOException("輿圖範圍無效。");
            if (bounds[2]<=0 || bounds[3]<=0) throw new IOException("輿圖範圍無效。");

            Map<String,Integer> tiers=new HashMap<>();
            for (Element property:document.select(".page-content .d-flex.border-top.rounded .property")) {
                Matcher match=TIER_LINE.matcher(property.text().trim());
                if (!match.matches()||property.parent()==null||property.parent().children().isEmpty()) continue;
                String name=property.parent().child(0).text().trim();
                int tier=Integer.parseInt(match.group(1));
                if (!name.isEmpty()&&tier>=1&&tier<=16) tiers.put(name,tier);
            }

            List<Node> nodes=new ArrayList<>();
            for (Element link:svg.select("g.texts a[href]")) {
                Element text=link.selectFirst("text[x][y]");
                if (text==null) continue;
                String slug=Poedb.slugFromLink(link.attr("href"),Poedb.ROOT);
                String title=text.text().trim();
                if (slug==null||title.isEmpty()) continue;
                String type=text.className();
                int tier=type.startsWith("tier")?tiers.getOrDefault(title,0):0;
                nodes.add(new Node(title,slug,type,number(text,"x"),number(text,"y"),tier));
            }

            Map<String,Edge> edges=new LinkedHashMap<>();
            for (Element link:svg.select("g.connections line[x1][y1][x2][y2]")) {
                float x1=number(link,"x1"),y1=number(link,"y1"),x2=number(link,"x2"),y2=number(link,"y2");
                String from=x1+","+y1,to=x2+","+y2;
                String key=from.compareTo(to)<0?from+"/"+to:to+"/"+from;
                edges.putIfAbsent(key,new Edge(x1,y1,x2,y2));
            }
            if (nodes.isEmpty()||edges.isEmpty()) throw new IOException("編年史的輿圖節點暫時無法讀取。");
            return new AtlasData(nodes,new ArrayList<>(edges.values()),bounds);
        } catch (IllegalArgumentException error) {
            throw new IOException("編年史的輿圖座標格式已變更。",error);
        }
    }

    private static float number(Element element,String attribute) {
        float value=Float.parseFloat(element.attr(attribute));
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite Atlas coordinate");
        return value;
    }

    Node bySlug(String slug) {
        if (slug==null) return null;
        for (Node node:nodes) if (node.slug.equalsIgnoreCase(slug)) return node;
        return null;
    }

    List<Node> find(String term) {
        String wanted=Poedb.norm(term);
        List<Node> matches=new ArrayList<>();
        if (wanted.isEmpty()) return matches;
        Matcher matcher=TIER_QUERY.matcher(wanted);
        int tier=matcher.matches()?Integer.parseInt(matcher.group(1)):0;
        for (Node node:nodes) if (node.score(wanted,tier)>0) matches.add(node);
        matches.sort(Comparator.<Node>comparingInt(n->-n.score(wanted,tier)).thenComparing(n->n.name));
        return matches;
    }
}
