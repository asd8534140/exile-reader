package tw.poepocket.reader;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.nodes.Element;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class SearchEvidence {
    private static final java.util.regex.Pattern PATCH=java.util.regex.Pattern.compile("(?i)^Version_(3\\.\\d{2}\\.\\d+[a-z]?)$");
    private static final java.util.regex.Pattern REQUESTED=java.util.regex.Pattern.compile("(?i)\\b(3\\.\\d{2}\\.\\d+[a-z]?)\\b");
    final JSONArray sources=new JSONArray();
    String version="";
    boolean patchFound;
    boolean itemFound;
    boolean requestedVerified=true;

    boolean current() {return patchFound && itemFound && requestedVerified;}

    static SearchEvidence load(String query,List<Poedb.Entry> candidates) throws Exception {
        SearchEvidence evidence=new SearchEvidence();
        Map<String,Poedb.Entry> approved=new LinkedHashMap<>();
        for (Poedb.Entry entry : candidates) {
            if (entry.noteId!=null) continue;
            String slug=entry.slug;
            if (PlayerTerms.FIRE_CLUSTER.equals(slug)) slug="Large_Cluster_Jewel";
            BossCatalog.Encounter encounter=BossCatalog.encounter(slug);
            if (encounter!=null) {
                if (encounter.arena!=null && !encounter.arena.startsWith("mapname:")) {
                    approved.putIfAbsent(encounter.arena,entry);
                }
                slug=encounter.source;
            }
            if (slug.contains(":") || Poedb.slugFromLink(Poedb.canonical(slug),Poedb.ROOT)==null) continue;
            if (!ReaderTerms.close(entry.searchableName,Poedb.norm(query)) || ReaderTerms.exact(entry,Poedb.norm(query))) {
                approved.putIfAbsent(slug,entry);
            }
        }
        for (String slug : approved.keySet()) {
            if (evidence.sources.length()>=2 || Thread.currentThread().isInterrupted()) break;
            if (evidence.addPage(slug,680)) evidence.itemFound=true;
        }
        if (ReaderTerms.needsCurrentSource(query) && evidence.itemFound) {
            evidence.readPatchNotes(query);
        }
        return evidence;
    }

    private void readPatchNotes(String query) throws Exception {
        String latest="";
        try {
            for (Element link : Poedb.fetch(Poedb.ROOT).select("a[href*=Version_]")) {
                String slug=Poedb.slugFromLink(link.attr("href"),Poedb.ROOT);
                if (slug!=null && PATCH.matcher(slug).matches()) {latest=slug;break;}
            }
        } catch (java.io.IOException ignored) {}
        if (latest.isEmpty()) return;
        version=latest.substring("Version_".length()).toLowerCase(java.util.Locale.ROOT);
        patchFound=addPage(latest,380);
        java.util.regex.Matcher requested=REQUESTED.matcher(query);
        while(requested.find()) {
            String requestedVersion=requested.group(1);
            if (!requestedVersion.equalsIgnoreCase(version)) {
                if (sources.length()>=4 || !addPage("Version_"+requestedVersion.toUpperCase(java.util.Locale.ROOT),380)) {
                    requestedVerified=false;
                }
            }
        }
    }

    private boolean addPage(String slug,int limit) throws Exception {
        try {
            Poedb.Page page=Poedb.page(slug);
            if (!page.entry.slug.equalsIgnoreCase(slug)) return false;
            StringBuilder excerpt=new StringBuilder();
            for (String line : page.stats) append(excerpt,line,limit);
            for (Poedb.Section section : page.sections) {
                if (excerpt.length()>=limit) break;
                append(excerpt,section.title,limit);
                for (String line : section.lines) append(excerpt,line,limit);
            }
            if (excerpt.length()<14) return false;
            sources.put(new JSONObject().put("title",page.entry.name).put("url",Poedb.canonical(slug))
                .put("excerpt",excerpt.toString()).put("retrieved_at",page.loadedAt));
            return true;
        } catch (java.io.IOException ignored) {return false;}
    }

    private static void append(StringBuilder buffer,String text,int limit) {
        int available=limit-buffer.length();
        if (available<2 || text.isEmpty()) return;
        int end=Math.min(text.length(),available-1);
        if (Character.isHighSurrogate(text.charAt(end-1))) end--;
        buffer.append(text,0,end).append('\n');
    }
}
