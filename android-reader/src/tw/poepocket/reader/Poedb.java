package tw.poepocket.reader;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

final class Poedb {
    static final String ROOT = "https://poedb.tw/tw/";
    static final String SOURCE = "https://poedb.tw";
    private static final int MAX_BYTES = 14 * 1024 * 1024;
    private static final long CACHE_TIME = 45 * 60 * 1000L;
    static final Entry[] SHORTCUTS = {
        new Entry("Cluster_Jewel", "星團珠寶", "寶珠基底與詞綴"),
        new Entry("Betrayal_league", "密教", "藏匿處獎勵"),
        new Entry("Unique_item", "傳奇裝備", "武器、防具與飾品"),
        new Entry("Skill_Gems", "技能寶石", "技能與等級數值"),
        new Entry("Divination_Cards", "命運卡", "獎勵與掉落資訊"),
        new Entry("Atlas_of_Worlds", "輿圖地圖分佈", "地圖位置、階級與連線"),
        new Entry("Atlas_passive_skill", "輿圖天賦", "天賦與聯盟機制"),
    };
    private static final Entry[] ALIASES = {
        Entry.topic("Cloak_of_Flame", "烈炎之袍", "傳奇防具", "火衣,火袍,烈焰之袍"),
        Entry.topic("Cursed_Words", "髒話", "命運卡", "髒話卡,Cursed Words"),
        Entry.topic("Righteous_Fire", "正義之火", "技能寶石", "正火,RF"),
        Entry.topic("Mageblood", "魔血", "傳奇飾品", "MB,魔血腰帶"),
        Entry.topic("Headhunter", "獵首", "傳奇飾品", "HH,獵頭,獵首腰帶"),
        Entry.topic("Modifiers", "詞綴", "詞綴與品質", "詞墜,詞綴表,詞綴大全,modifiers"),
        Entry.topic("Sanctum_league", "禁忌聖域", "聯盟機制", "聖域,Sanctum,聖所"),
        Entry.topic("Timeless_Jewel", "永恆珠寶", "戰亂珠寶（戰亂之殤聯盟）", "戰亂珠寶,戰亂,軍團珠寶,永恆,timeless,timeless jewel,legion jewel"),
        new Entry("Large_Cluster_Jewel", "巨型星團珠寶", "大星團 全部類型"),
        new Entry("Medium_Cluster_Jewel", "中型星團珠寶", "中星團"),
        new Entry("Small_Cluster_Jewel", "小型星團珠寶", "小星團"),
        new Entry("Betrayal_league", "密教藏匿處獎勵", "西拉克 希拉克 Hillock 調停"),
        new Entry("Betrayal_Thread", "反叛綢帶", "密教綢帶"),
        new Entry("Shrines", "神殿", "神殿詞綴 漆黑神殿"),
        new Entry("Delirium", "譫妄", "譫妄之鏡"),
    };
    private static final String[] INDEX = {"Unique_item","Skill_Gems","Support_Gems",
        "Divination_Cards","Currency","Cluster_Jewel","Transfigured_Gems","Atlas_passive_skill","Maps",
        "Ascendancy","Modifiers","League","EndGame","Pinnacle_boss"};
    private static final String[] TYPES = {"傳奇","技能","輔助","命運卡","通貨","星團","變異","輿圖","地圖","昇華","詞綴","聯盟","頭目","巔峰頭目"};
    private static final Map<String, CachedIndex> INDEX_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Page> PAGE_CACHE = new ConcurrentHashMap<>();
    private static final Executor SUGGESTION_LOADER = Executors.newSingleThreadExecutor();
    private static long nextSuggestionRefresh;

    static final class Entry {
        final String slug;
        final String name;
        final String category;
        final String noteId;
        final String searchableName;
        final String searchableSlug;
        final String searchableTags;
        final String[] exactTags;
        Entry(String slug, String name, String category) {
            this(slug,name,category,null,category);
        }
        private Entry(String slug, String name, String category, String noteId, String keywords) {
            this.slug = slug;
            this.name = name;
            this.category = category;
            this.noteId = noteId;
            searchableName = norm(name);
            searchableSlug = noteId == null ? norm(slug) : "";
            searchableTags = norm(keywords);
            exactTags = Arrays.stream(keywords.split("[,，、;；\n]+")).map(Poedb::norm).toArray(String[]::new);
        }
        static Entry local(String id, String title, String keywords) {
            return new Entry("note:"+id,title,"自訂資料",id,keywords);
        }
        static Entry topic(String slug,String title,String category,String aliases) {
            return new Entry(slug,title,category,null,aliases);
        }
    }
    /** One table row kept as cells (first cell: name + PoEDB tag badges + link). */
    static final class Row {
        final List<String> cells = new ArrayList<>();
        /** {data-tag, badge text} pairs from the first cell. */
        final List<String[]> tags = new ArrayList<>();
        String link;
        boolean header;
        /** Index of the wide cell (name / mod text with the tags). */
        int main;
    }
    /** A PoEDB item card (傳奇／基底 lists): picture, name, base, coloured lines; taps open {@link #slug}. */
    static final class Card {
        String slug, name="", base="", image;
        /** {css class, text}: requirements, property, implicitMod, explicitMod, separator… */
        final List<String[]> lines = new ArrayList<>();
    }

    /** A titled list of links (PoEDB 「itemList」 groups and the top menu). */
    static final class LinkGroup {
        final String title;
        final List<Entry> links = new ArrayList<>();
        LinkGroup(String title) {this.title = title;}
    }

    static final class Section {
        final String title;
        final List<Card> cards = new ArrayList<>();
        final List<String> lines = new ArrayList<>();
        /** Same size as {@link #lines}: the table row behind each line, or null for plain text. */
        final List<Row> rows = new ArrayList<>();
        Section(String title) { this.title = title; }
    }
    static final class Page {
        final Entry entry;
        final List<String> stats;
        final List<Section> sections;
        final List<Entry> links;
        /** 目錄 groups on the page (e.g. 物品 → 單手武器：爪、匕首…) and the site menu (物品／詞綴／任務…). */
        final List<LinkGroup> groups = new ArrayList<>(), menu = new ArrayList<>();
        final long loadedAt = System.currentTimeMillis();
        Page(Entry entry, List<String> stats, List<Section> sections, List<Entry> links) {
            this.entry = entry;
            this.stats = stats;
            this.sections = sections;
            this.links = links;
        }
    }
    static final class SearchResults {
        final List<Entry> entries;
        final boolean limited;
        SearchResults(List<Entry> entries, boolean limited) { this.entries = entries; this.limited = limited; }
    }
    private static final class CachedIndex {
        final List<Entry> entries;
        final long loadedAt = System.currentTimeMillis();
        CachedIndex(List<Entry> entries) { this.entries = entries; }
    }
    private static final class Scored {
        final int score;
        final Entry entry;
        Scored(Entry entry, int score) { this.entry = entry; this.score = score; }
    }

    // ---- tables (ReaderView.tableBlock) ----

    static Row rowAt(Poedb.Section section,int i) {
        return i>=0 && i<section.rows.size()?section.rows.get(i):null;
    }

    /** End (exclusive) of the table run starting at line i: a header and the rows under it; i when line i is not a table row. */
    static int tableBlockEnd(Poedb.Section section,int i) {
        Row row=rowAt(section,i);
        if (row==null) return i;
        int j=row.header?i+1:i;
        while (j<section.lines.size() && rowAt(section,j)!=null && !rowAt(section,j).header) j++;
        return j;
    }

    /** A header one cell short of its rows (empty corner): a row × column matrix such as 密教獎勵. */
    static boolean matrix(Section section,int header,int to) {
        Row head=rowAt(section,header);
        if (head==null || !head.header) return false;
        for (int i=header+1;i<to;i++) {
            Row r=rowAt(section,i);
            if (r!=null && r.cells.size()==head.cells.size()+1) return true;
        }
        return false;
    }

    /** An earlier table in the same section has exactly these column titles. */
    static boolean repeatsHeader(Section section,int header) {
        Row head=rowAt(section,header);
        if (head==null || !head.header) return false;
        for (int j=0;j<header;j++) {
            Row r=rowAt(section,j);
            if (r!=null && r.header && r.cells.equals(head.cells)) return true;
        }
        return false;
    }

    /** The header row of the table that line i belongs to, or -1. */
    static int headerOf(Poedb.Section section,int i) {
        for (int j=i;j>=0;j--) {
            Row row=rowAt(section,j);
            if (row==null) return -1;
            if (row.header) return j;
        }
        return -1;
    }

    /** A row's cells padded to the table width; a header one cell short gets an empty corner first. */
    static List<String> gridCells(Row row,int columns,boolean header) {
        List<String> cells=new ArrayList<>(row.cells);
        if (header) while (cells.size()<columns) cells.add(0,"");
        while (cells.size()<columns) cells.add("");
        return cells;
    }

    static String slugFromLink(String raw, String base) {
        try {
            if (raw.isEmpty() || raw.startsWith("#") || raw.length() > 650) return null;
            URI uri = URI.create(base).resolve(raw);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !"poedb.tw".equalsIgnoreCase(uri.getHost())
                || uri.getPort() != -1 || uri.getRawUserInfo() != null || uri.getRawQuery() != null) return null;
            String[] path = uri.getPath().split("/");
            if (path.length != 3 || !Arrays.asList("tw","us","en","cn").contains(path[1])) return null;
            String slug = path[2];
            if (slug.isEmpty() || slug.length() > 240 || slug.equals(".") || slug.equals("..")
                || slug.matches("(?is)^(search|ajax|login|logout|account|markdown_|poe-api|wiki|terms|privacy|trade|forum|cdn).*")
                || slug.matches("(?s).*[\\\\/?#\\x00-\\x1f].*")) return null;
            return slug;
        } catch (IllegalArgumentException | NullPointerException ignored) { return null; }
    }

    static String canonical(String slug) {
        try { return ROOT + new URI(null, null, "/" + slug, null).toASCIIString().substring(1); }
        catch (Exception e) { throw new IllegalArgumentException("條目網址無效",e); }
    }

    static String publicSlug(String input) {
        if (input == null || input.trim().isEmpty()) return null;
        String value=input.trim();
        if (value.regionMatches(true,0,"https://",0,8)) return slugFromLink(value,ROOT);
        if (value.contains("://") || value.startsWith("//")) return null;
        return slugFromLink(canonical(value),ROOT);
    }

    static String norm(String value) {
        return Normalizer.normalize(ReaderTerms.foldHan(value), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replaceAll("[_\\s'’．·\\-]+", "");
    }

    static Document fetch(String url) throws IOException {
        for (int redirect = 0; redirect < 4; redirect++) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
            URI target = URI.create(url);
            if (!"https".equals(target.getScheme()) || !"poedb.tw".equals(target.getHost())
                || target.getPort() != -1 || target.getUserInfo() != null || !target.getPath().startsWith("/tw/")) {
                throw new IOException("該連結離開了編年史台服資料區。");
            }
            HttpURLConnection connection = (HttpURLConnection) target.toURL().openConnection();
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(9000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            connection.setRequestProperty("Accept-Language", "zh-TW,zh;q=0.9,en;q=0.7");
            try {
                int status = connection.getResponseCode();
                if ("challenge".equalsIgnoreCase(connection.getHeaderField("cf-mitigated"))) {
                    throw new IOException("編年史目前要求驗證，條目暫時無法載入。");
                }
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String next = connection.getHeaderField("Location");
                    if (next == null) throw new IOException("來源回傳了無效的轉址。");
                    url = target.resolve(next).toASCIIString();
                    continue;
                }
                if (status == 404) throw new IOException("編年史找不到這個條目。");
                if (status != 200) throw new IOException("編年史暫時無法讀取（HTTP " + status + "）。");
                String type = connection.getContentType();
                if (type == null || !type.toLowerCase(Locale.ROOT).contains("html")) throw new IOException("來源回傳了未知格式。");
                try (InputStream input = connection.getInputStream();
                     ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] chunk = new byte[16000];
                    int count;
                    while ((count = input.read(chunk)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
                        if (output.size() + count > MAX_BYTES) throw new IOException("這個條目資料太多，請查比較精確的頁面。");
                        output.write(chunk, 0, count);
                    }
                    return Jsoup.parse(new String(output.toByteArray(), StandardCharsets.UTF_8), url);
                }
            } finally { connection.disconnect(); }
        }
        throw new IOException("編年史轉址次數過多。");
    }

    private static List<Entry> links(Element base, String origin, String category, int limit) {
        Map<String, Entry> links = new LinkedHashMap<>();
        for (Element link : base.select("a[href]")) {
            if (links.size() >= limit) break;
            if (link.hasClass("nav-link") || link.hasClass("league_bar_icon")) continue;
            String slug = slugFromLink(link.attr("href"), origin);
            String name = link.text();
            if (slug == null || name.length() < 2 || name.length() > 125
                || name.matches("(?i)^(edit|home|wiki|source|編輯|更多|物品|市集|價格|圖示)$")) continue;
            links.putIfAbsent(slug, new Entry(slug,name,category));
        }
        return new ArrayList<>(links.values());
    }

    private static List<Entry> index(int type) throws IOException {
        String key = INDEX[type];
        CachedIndex existing = INDEX_CACHE.get(key);
        if (existing != null && System.currentTimeMillis() - existing.loadedAt < CACHE_TIME) return existing.entries;
        Document doc = fetch(canonical(key));
        Element body = doc.selectFirst(".page-content");
        if (body == null) throw new IOException("來源索引暫時無法載入。");
        body.select("script, footer, nav, iframe").remove();
        List<Entry> list = links(body, doc.location(), TYPES[type], 4500);
        if (!list.isEmpty()) INDEX_CACHE.put(key, new CachedIndex(list));
        return list;
    }

    private static List<Entry> rank(List<Entry> choices, String term) {
        String wanted = norm(term);
        if (wanted.isEmpty()) return new ArrayList<>();
        Map<String, Scored> unique = new LinkedHashMap<>();
        for (Entry item : choices) {
            String name = item.searchableName;
            String slug = item.searchableSlug;
            String tags = item.searchableTags;
            int score = name.equals(wanted) ? 100 : slug.equals(wanted) ? 96 :
                Arrays.asList(item.exactTags).contains(wanted) ? 92 :
                name.startsWith(wanted) ? 85 : slug.startsWith(wanted) ? 76 :
                name.contains(wanted) ? 70 : slug.contains(wanted) ? 61 : tags.contains(wanted) ? 55 : 0;
            if (score==0 && (ReaderTerms.close(name,wanted) || ReaderTerms.close(slug,wanted))) score=36;
            if (score == 0) continue;
            if (item.noteId != null) score += 30;
            String key = item.slug.toLowerCase(Locale.ROOT);
            if (!unique.containsKey(key) || unique.get(key).score < score) {
                unique.put(key,new Scored(item, score));
            }
        }
        List<Scored> sorted = new ArrayList<>(unique.values());
        sorted.sort(Comparator.<Scored>comparingInt(a -> -a.score).thenComparingInt(a -> a.entry.name.length()));
        List<Entry> matches = new ArrayList<>();
        boolean hasExact=!sorted.isEmpty() && ReaderTerms.exact(sorted.get(0).entry,wanted);
        for (Scored scanned : sorted) {
            if (matches.size() == 45) break;
            if (hasExact && scanned.score==(scanned.entry.noteId==null?36:66)) continue;
            matches.add(scanned.entry);
        }
        return matches;
    }

    static List<Entry> suggestions(String query, List<Entry> personal) {
        List<Entry> choices = withAliasTable(ALIASES);
        choices.addAll(Arrays.asList(PlayerTerms.TOPICS));
        choices.addAll(BossCatalog.entries());
        choices.addAll(Arrays.asList(SHORTCUTS));
        choices.addAll(personal);
        for (String key : INDEX) {
            CachedIndex cached=INDEX_CACHE.get(key);
            if (cached!=null) choices.addAll(cached.entries);
        }
        return prioritizeKnown(rank(choices,query),query);
    }

    static List<Entry> personalMatches(String query, List<Entry> entries) {
        return rank(entries,query);
    }

    static List<Entry> localCatalog(String query) {
        List<Entry> choices=withAliasTable(ALIASES);
        choices.addAll(Arrays.asList(PlayerTerms.TOPICS));
        choices.addAll(Arrays.asList(SHORTCUTS));
        choices.addAll(BossCatalog.entries());
        choices.addAll(Arrays.asList(AffixCatalog.SHORTCUTS));
        List<Entry> found=prioritizeKnown(rank(choices,query),query);
        Entry learned=AliasLearner.learned(query);
        if (learned!=null) {
            found.removeIf(entry->entry.slug.equals(learned.slug));
            found.add(0,learned);
        }
        Entry affix=AffixCatalog.resolve(query);
        if (affix!=null) {
            found.removeIf(entry->entry.slug.equals(affix.slug));
            found.add(0,affix);
        }
        return found;
    }

    /**
     * Loose candidates for the AI to choose from when nothing matched: the normal matches first,
     * then entries sharing the most characters with the query (e.g. 「aa盾」 → every 盾).
     */
    static List<Entry> fuzzyCandidates(String query,int limit) {
        List<Entry> out=new ArrayList<>(localCatalog(query));
        String wanted=norm(query);
        java.util.Set<Integer> chars=new java.util.HashSet<>();
        wanted.codePoints().filter(cp->!Character.isWhitespace(cp)).forEach(chars::add);
        if (chars.isEmpty()) return out.subList(0,Math.min(limit,out.size()));
        List<Entry> choices=withAliasTable(ALIASES);
        choices.addAll(Arrays.asList(SHORTCUTS));
        choices.addAll(Arrays.asList(AffixCatalog.SHORTCUTS));
        List<Scored> scored=new ArrayList<>();
        for (Entry entry:choices) {
            String hay=entry.searchableName+" "+entry.searchableTags;
            int hits=0;
            for (int cp:chars) if (hay.indexOf(new String(Character.toChars(cp)))>=0) hits++;
            if (hits>0) scored.add(new Scored(entry,hits*100-Math.min(99,entry.name.length())));
        }
        scored.sort((a,b)->Integer.compare(b.score,a.score));
        for (Scored item:scored) {
            if (out.size()>=limit) break;
            if (out.stream().noneMatch(e->e.slug.equals(item.entry.slug))) out.add(item.entry);
        }
        return out.size()>limit?new ArrayList<>(out.subList(0,limit)):out;
    }

    private static List<Entry> prioritizeKnown(List<Entry> found,String query) {
        List<Entry> bosses=BossCatalog.matches(query);
        if (!bosses.isEmpty()) {
            found.removeIf(entry->bosses.stream().anyMatch(boss->boss.slug.equals(entry.slug)));
            found.addAll(0,bosses);
            return found;
        }
        Entry topic=PlayerTerms.resolve(query);
        if (topic!=null) {
            found.removeIf(entry->entry.slug.equals(topic.slug));
            found.add(0,topic);
        }
        List<Entry> enchants=PlayerTerms.enchants(query);
        for (int i=enchants.size()-1;i>=1;i--) {
            Entry extra=enchants.get(i);
            found.removeIf(entry->entry.slug.equals(extra.slug));
            found.add(1,extra);
        }
        return found;
    }

    static String retrievalTerm(String query) {
        if (!BossCatalog.matches(query).isEmpty()) return query;
        String normalized=norm(query);
        List<Entry> known=withAliasTable(ALIASES);
        known.addAll(Arrays.asList(SHORTCUTS));
        for (Entry entry : known) {
            if (entry.searchableName.length()>=2 && normalized.contains(entry.searchableName)) return entry.name;
            if (entry.searchableSlug.length()>=4 && normalized.contains(entry.searchableSlug)) return entry.slug;
            for (String alias : entry.exactTags) {
                if (alias.length()>=2 && normalized.contains(alias)) return entry.name;
            }
        }
        return query.replaceFirst("^(?:請問|请问|這季|这季|這版|这版|目前|最新)\\s*","")
            .replaceFirst("(?:要)?(?:在哪裡掉落|在哪里掉落|在哪掉|哪裡掉|哪里掉|怎麼農|怎么农|怎麼取得|怎么取得|是什麼|是什么|值得用嗎|值得用吗)[?？。！!]*$","").trim();
    }

    static synchronized void refreshSuggestionCatalog(Runnable updated) {
        long now=System.currentTimeMillis();
        if (now<nextSuggestionRefresh) return;
        nextSuggestionRefresh=now+CACHE_TIME;
        SUGGESTION_LOADER.execute(()->{
            int failures=0;
            for (int type : new int[]{0,1,2,3,4,5,6,7,8}) {
                try {
                    index(type);
                    updated.run();
                } catch (IOException error) {
                    if (++failures>=2) break;
                }
            }
        });
    }

    static SearchResults search(String query) throws IOException {
        Entry topic=PlayerTerms.resolve(query);
        if (topic!=null || AffixCatalog.resolve(query)!=null) return new SearchResults(suggestions(query,new ArrayList<>()),false);
        List<Entry> choices = withAliasTable(ALIASES);
        choices.addAll(Arrays.asList(SHORTCUTS));
        List<Entry> quick = rank(choices, query);
        String wanted = norm(query);
        if (wanted.isEmpty()) return new SearchResults(new ArrayList<>(),false);
        for (Entry entry : quick) {
            if (ReaderTerms.exact(entry,wanted)) {
                return new SearchResults(quick,false);
            }
        }
        boolean limited = false;
        try {
                Document found = fetch(ROOT + "search?q=" + URLEncoder.encode(query,"UTF-8"));
                String slug = slugFromLink(found.location(),ROOT);
                if (slug != null) {
                    Entry direct=new Entry(slug, found.title().split(" - ")[0], "PoEDB");
                    choices.add(direct);
                    List<Entry> ranked=rank(choices,query);
                    ranked.removeIf(entry->entry.slug.equals(direct.slug));
                    ranked.add(0,direct);
                    return new SearchResults(ranked,false);
                }
                else if (found.selectFirst(".page-content .list-group") != null) {
                    choices.addAll(links(found.selectFirst(".page-content .list-group"),found.location(),"PoEDB",100));
                }
        } catch (IOException ignored) { limited = true; }
        int[] priority;
        if (query.matches("(?is).*(頭目|头目|王|boss|uber|guardian|conqueror).*")) priority = new int[]{12,13,8,11,7,0,1,2,3,4,5,6,9,10};
        else if (query.matches("(?is).*(星團|天賦|輿圖|cluster|atlas).*")) priority = new int[]{5,7,0,1,2,3,4,6,8};
        else if (query.matches("(?is).*(技能|輔助|寶石|gem|support).*")) priority = new int[]{1,2,6,5,0,3,4,7,8};
        else if (query.matches("(?is).*(昇華|升華|守藏者|ascendanc).*")) priority = new int[]{9,1,6,5,7,0,2,3,4,8,10,11};
        else if (query.matches("(?is).*(詞綴|词缀|modifier|affix).*")) priority = new int[]{10,5,0,7,1,2,3,4,6,8,9,11};
        else if (query.matches("(?is).*(聯盟|联盟|賽季|赛季|league).*")) priority = new int[]{11,12,13,8,7,0,1,2,3,4,5,6,9,10};
        else priority = new int[]{0,1,2,3,4,5,6,7,8,9,10,11};
        int bad = 0;
        for (int i = 0; i < priority.length; i++) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("查詢已取消。");
            try { choices.addAll(index(priority[i])); }
            catch (IOException e) { limited = true; bad++; }
            List<Entry> matches = rank(choices,query);
            if (matches.size() >= 8 || (matches.size() > 0 && norm(matches.get(0).name).equals(wanted))) {
                return new SearchResults(matches,limited);
            }
            if (bad >= 2 && choices.size() == ALIASES.length + SHORTCUTS.length) break;
        }
        return new SearchResults(rank(choices,query), limited);
    }

    static Page page(String input) throws IOException {
        String slug = publicSlug(input);
        if (slug == null) throw new IOException("請貼上 PoEDB 的 POE1 條目連結。");
        Page cached = PAGE_CACHE.get(slug);
        if (cached != null && System.currentTimeMillis() - cached.loadedAt < CACHE_TIME) return cached;
        Page loaded = parsePage(fetch(canonical(slug)));
        if (PAGE_CACHE.size() > 30) PAGE_CACHE.clear();
        PAGE_CACHE.put(slug,loaded);
        return loaded;
    }

    static Page parsePage(Document doc) throws IOException {
        String resolved = slugFromLink(doc.location(),ROOT);
        Element area = doc.selectFirst(".page-content");
        if (resolved == null || area == null) throw new IOException("編年史找不到這個公開條目。");
        List<Section> mods = modsView(area);
        List<LinkGroup> menu = siteMenu(doc);
        List<LinkGroup> groups = itemLists(area);
        if ("Bestiary_league".equalsIgnoreCase(resolved)) expandBestiaryRecipes(area,doc.location());
        for (List<LinkGroup> directory : Arrays.asList(menu,groups)) {
            for (LinkGroup group : directory) group.links.removeIf(e -> resolved.equalsIgnoreCase(e.slug));
            directory.removeIf(g -> g.links.isEmpty());
        }
        area.select("script, style, noscript, template, nav, footer, form, iframe, svg, .version-history").remove();
        String title = doc.title().split("\\s+(?:-|–|—|\\|)\\s+", 2)[0].trim();
        if (title.isEmpty()) title = resolved.replace('_',' ');
        List<String> stats = new ArrayList<>();
        Element item = area.selectFirst(".newItemPopup");
        if (item != null) {
            Element primary = area.selectFirst(".tab-pane.active h3");
            if (primary != null && !primary.text().isEmpty()) title = primary.text();
            for (Element stat : item.select(".typeLine,.property,.requirements,.implicitMod,.explicitMod,.enchantMod,.utilityMod,.craftedMod")) {
                if (stats.size() < 40 && !stat.text().isEmpty() && !stats.contains(stat.text())) stats.add(stat.text());
            }
        }
        Elements panes = area.select(".tab-pane");
        List<Section> sections = new ArrayList<>();
        Map<String,String> tabTitles = new LinkedHashMap<>();
        for (Element tab : area.select(".nav-tabs a[href^=#]")) {
            tabTitles.put(tab.attr("href").substring(1),tab.text());
        }
        if (panes.isEmpty()) addSection(sections,area,"條目資料",title);
        else {
            for (Element pane : panes) {
                if (sections.size() >= 28) break;
                addSection(sections,pane,tabTitles.getOrDefault(pane.id(),"條目資料"),title);
            }
            if (sections.isEmpty()) addSection(sections,area,"條目資料",title);
        }
        // Betrayal lists the same members twice: concise rewards first, encounter names second.
        // Only remove the repeated reward matrix on this page; preserve all other tables.
        if ("Betrayal_league".equalsIgnoreCase(resolved)) {
            for (Section section : sections) {
                for (int i=0;i<section.lines.size();) {
                    Row row=rowAt(section,i);
                    if (row!=null && row.header
                            && row.cells.equals(java.util.Arrays.asList("禦防使","傳送使","調停使","修研使"))
                            && repeatsHeader(section,i)) {
                        int end=tableBlockEnd(section,i);
                        section.lines.subList(i,end).clear();
                        section.rows.subList(i,end).clear();
                    } else i++;
                }
            }
        }
        if (!mods.isEmpty()) sections = affixSections(mods, sections);
        List<Entry> related = links(area,doc.location(),"",800);
        related.removeIf(entry -> entry.slug.equalsIgnoreCase(resolved));
        if (stats.isEmpty() && sections.isEmpty() && related.isEmpty() && groups.isEmpty()) {
            throw new IOException("這個條目目前沒有可讀取的資料。");
        }
        title = ChronicleDirectory.translatedLabel(resolved,title);
        Page page = new Page(new Entry(resolved,title,""),stats,sections,related);
        page.groups.addAll(groups);
        page.menu.addAll(menu);
        return page;
    }

    /** The recipe table supplies beasts as image-only links; use the localized names on the same page. */
    private static void expandBestiaryRecipes(Element area,String origin) {
        Element recipes=area.getElementById("獻祭獵譜");
        if (recipes==null) return;
        Map<String,String> names=new LinkedHashMap<>();
        Element beasts=area.getElementById("Legendary獸獵");
        if (beasts!=null) {
            for (Element anchor:beasts.select("a[href]")) {
                String slug=slugFromLink(anchor.absUrl("href"),origin);
                if (slug!=null && !anchor.text().isEmpty()) names.putIfAbsent(slug,anchor.text());
            }
        }
        for (Element row:recipes.select("tr")) {
            Elements cells=row.select("> td");
            if (cells.size()<2) continue;
            Element ingredients=cells.get(1);
            for (Element anchor:ingredients.select("a[href]")) {
                String slug=slugFromLink(anchor.absUrl("href"),origin);
                if (slug!=null && anchor.text().isEmpty()) {
                    anchor.text(names.getOrDefault(slug,slug.replace('_',' ')+"（原名）"));
                }
            }
        }
    }

    private static void addSection(List<Section> sections, Element area, String title, String article) {
        Section section = new Section(title.isEmpty() ? "條目資料" : title);
        for (Element box : area.select("div.d-flex")) {
            Element body = box.selectFirst("> div.flex-grow-1");
            if (body == null) continue;
            Card card = card(box, body);
            if (card != null && section.cards.size() < 600) section.cards.add(card);
        }
        for (Element row : area.select("h2,h3,h4,h5,h6,p,li,tr,dt,dd")) {
            if (section.lines.size() >= 1500) break;
            if (row.closest("tr") != null && !"tr".equals(row.tagName())) continue;
            String value = row.text();
            Row table = null;
            if ("tr".equals(row.tagName()) && !row.select("table").isEmpty()) {
                // Outer row of a nested table: keep only its own title; the inner rows follow as rows.
                Element own = row.clone();
                own.select("table").remove();
                value = own.text().trim();
            } else if ("tr".equals(row.tagName())) {
                List<String> cells = new ArrayList<>();
                for (Element cell : row.children()) if (!cell.text().isEmpty()) cells.add(cell.text());
                value = String.join("  ·  ", cells);
                table = tableRow(row);
            }
            if (value.isEmpty() || value.equals(article) || value.matches("(?i)^(編輯|edit|more\\.\\.|市集)$")) continue;
            if (value.length() > 1300) value = value.substring(0, 1300) + "…";
            if (section.lines.isEmpty() || !value.equals(section.lines.get(section.lines.size()-1))) {
                section.lines.add(value);
                section.rows.add(table);
            }
        }
        if (!section.lines.isEmpty() || !section.cards.isEmpty()) sections.add(section);
    }

    private static Card card(Element box, Element body) {
        Card card = new Card();
        Element img = box.selectFirst("> div.flex-shrink-0 img[src]");
        if (img != null) card.image = img.absUrl("src").isEmpty() ? img.attr("src") : img.absUrl("src");
        Element link = body.selectFirst("a[href]");
        if (link != null) card.slug = slugFromLink(link.absUrl("href"), ROOT);
        Element name = body.selectFirst(".uniqueName");
        Element base = body.selectFirst(".uniqueTypeLine");
        if (name != null) {
            card.name = name.text().trim();
            if (base != null) card.base = base.text().trim();
        } else if (link != null) card.name = link.text().trim();
        if (card.name.isEmpty()) return null;
        // Item lines carry PoEDB classes (property, requirements, implicitMod, explicitMod, separator…), sometimes
        // one level deeper (base items); read them in page order.
        for (Element line : body.select("div.property, div.requirements, div.implicitMod, div.explicitMod, div.enchantMod, "
                + "div.craftedMod, div.fracturedMod, div.utilityMod, div.separator, div.item_description, div.flavourText")) {
            if (card.lines.size() >= 40) break;
            String cls = line.className().trim();
            if (cls.contains("separator")) {
                if (!card.lines.isEmpty() && !"separator".equals(card.lines.get(card.lines.size() - 1)[0])) card.lines.add(new String[]{"separator", ""});
                continue;
            }
            String text = line.text().trim();
            if (!text.isEmpty()) card.lines.add(new String[]{cls, text});
        }
        return card;
    }

    /** PoEDB 「itemList」 blocks: an optional grey heading and a row of links. */
    static List<LinkGroup> itemLists(Element area) {
        List<LinkGroup> out = new ArrayList<>();
        for (Element list : area.select("div.itemList")) {
            Element head = list.selectFirst("span.disabled");
            LinkGroup group = new LinkGroup(head == null ? "" : head.text().trim());
            for (Element a : list.select("a[href]")) {
                String slug = slugFromLink(a.absUrl("href").isEmpty() ? ROOT + a.attr("href") : a.absUrl("href"), ROOT);
                String text = a.text().trim();
                if (slug != null && !text.isEmpty()) group.links.add(new Entry(slug, text, group.title));
            }
            if (!group.links.isEmpty()) out.add(group);
        }
        return out;
    }

    /** The site's top menu: each dropdown (物品、詞綴、任務…) with its links. */
    static List<LinkGroup> siteMenu(Document doc) {
        List<LinkGroup> out = new ArrayList<>();
        for (Element drop : doc.select("nav .nav-item.dropdown")) {
            Element toggle = drop.selectFirst("> a.dropdown-toggle");
            LinkGroup group = new LinkGroup(toggle == null ? "" : toggle.text().trim());
            for (Element a : drop.select(".dropdown-menu a.dropdown-item[href]")) {
                String slug = slugFromLink(a.absUrl("href").isEmpty() ? SOURCE + a.attr("href") : a.absUrl("href"), ROOT);
                String text = a.text().trim();
                if (slug != null && !text.isEmpty() && !slug.equals("#")) group.links.add(new Entry(slug, text, group.title));
            }
            if (!group.links.isEmpty() && !group.title.isEmpty()) out.add(group);
        }
        return out;
    }

    /** Tab titles shown first on an equipment affix page, in this order (see {@link #affixSections}). */
    static final String[] AFFIX_TABS = {"前綴", "後綴", "紅王 灼烙總督", "藍王 吞噬天地", "追憶", "工藝台", "精髓"};

    /** ModsView categories turned into tabs (searing/eater/synthesis/vaal come from the page's own tables). */
    private static final String[][] MOD_GROUPS = {
        {"master","工藝台"}, {"essence","精髓"}, {"veiled","隱匿"}, {"delve","地心化石"}, {"incursion","神殿"},
        {"shaper","塑界者"}, {"elder","異界尊師"}, {"crusader","聖戰軍王"}, {"redeemer","救贖者"},
        {"hunter","狩獵者"}, {"warlord","總督軍"}, {"infamous","萬惡詞綴"}, {"haunted","作祟"},
        {"bestiary","獸獵"}, {"sentinel","守望"},
    };

    /**
     * PoEDB equipment affix pages (e.g. Body_Armours_int) build their prefix/suffix tables in the
     * browser from a JSON blob: {@code new ModsView({...})}. The app has no JavaScript there, so the
     * normal affixes were missing. This reads that JSON into ordinary table sections.
     */
    static List<Section> modsView(Element area) {
        List<Section> out = new ArrayList<>();
        for (Element script : area.select("script")) {
            String code = script.data();
            int at = code.indexOf("new ModsView(");
            if (at < 0) continue;
            org.json.JSONObject data;
            try {
                data = (org.json.JSONObject) new org.json.JSONTokener(code.substring(at + "new ModsView(".length())).nextValue();
            } catch (Exception error) {return out;}
            org.json.JSONObject gen = data.optJSONObject("gen");
            org.json.JSONObject config = data.optJSONObject("config");
            String prefix = gen == null ? "前綴" : gen.optString("1", "前綴");
            String suffix = gen == null ? "後綴" : gen.optString("2", "後綴");
            List<org.json.JSONObject> normal = mods(data.opt("normal"));
            Section pre = new Section(prefix), suf = new Section(suffix);
            for (org.json.JSONObject mod : normal) {
                Section target = "1".equals(mod.optString("ModGenerationTypeID")) ? pre : "2".equals(mod.optString("ModGenerationTypeID")) ? suf : null;
                if (target == null) continue;
                if (target.lines.isEmpty()) addModHeader(target, target.title, "比重");
                addMod(target, mod, String.valueOf(mod.optInt("DropChance")));
            }
            if (!pre.lines.isEmpty()) out.add(pre);
            if (!suf.lines.isEmpty()) out.add(suf);
            for (String[] group : MOD_GROUPS) {
                List<org.json.JSONObject> list = mods(data.opt(group[0]));
                if (list.isEmpty()) continue;
                String title = group[1];
                if (config != null && config.optJSONObject(group[0]) != null) {
                    String named = org.jsoup.Jsoup.parse(config.optJSONObject(group[0]).optString("title")).text().trim();
                    if (!named.isEmpty()) title = named;
                }
                boolean essence = "essence".equals(group[0]);
                boolean weighted = false;
                for (org.json.JSONObject mod : list) weighted |= mod.has("DropChance");
                Section section = new Section(title);
                for (String kind : new String[]{"1", "2"}) {
                    boolean first = true;
                    for (org.json.JSONObject mod : list) {
                        if (!kind.equals(mod.optString("ModGenerationTypeID"))) continue;
                        if (first) addModHeader(section, kind.equals("1") ? prefix : suffix, essence ? "精髓" : weighted ? "比重" : "");
                        first = false;
                        String last = essence ? org.jsoup.Jsoup.parse(mod.optString("Name")).text().trim()
                            : mod.has("DropChance") ? String.valueOf(mod.optInt("DropChance")) : "";
                        addMod(section, mod, last);
                    }
                }
                if (!section.lines.isEmpty()) out.add(section);
            }
            break;
        }
        return out;
    }

    private static List<org.json.JSONObject> mods(Object value) {
        List<org.json.JSONObject> out = new ArrayList<>();
        if (value instanceof org.json.JSONArray) {
            org.json.JSONArray array = (org.json.JSONArray) value;
            for (int i = 0; i < array.length(); i++) if (array.optJSONObject(i) != null) out.add(array.optJSONObject(i));
        } else if (value instanceof org.json.JSONObject) {
            org.json.JSONObject map = (org.json.JSONObject) value;
            for (java.util.Iterator<String> keys = map.keys(); keys.hasNext(); ) {
                org.json.JSONObject mod = map.optJSONObject(keys.next());
                if (mod != null) out.add(mod);
            }
        }
        return out;
    }

    private static void addModHeader(Section section, String kind, String last) {
        Row header = new Row();
        header.header = true;
        header.cells.add("物品等級");
        header.cells.add(kind);
        header.cells.add(last);
        header.main = 1;
        section.lines.add(String.join("  ·  ", header.cells));
        section.rows.add(header);
    }

    private static void addMod(Section section, org.json.JSONObject mod, String last) {
        Row row = new Row();
        String text = org.jsoup.Jsoup.parse(mod.optString("str").replaceAll("(?i)<br\\s*/?>", " / ")).text().trim();
        if (text.isEmpty()) return;
        org.json.JSONArray badges = mod.optJSONArray("mod_no");
        if (badges != null) {
            StringBuilder html = new StringBuilder();
            for (int i = 0; i < badges.length(); i++) html.append(badges.optString(i));
            for (Element badge : org.jsoup.Jsoup.parseBodyFragment(html.toString()).select("span.badge")) {
                if (!badge.text().trim().isEmpty()) row.tags.add(new String[]{badge.attr("data-tag"), badge.text().trim()});
            }
        }
        row.cells.add(mod.optString("Level"));
        row.cells.add(text);
        row.cells.add(last == null ? "" : last);
        row.main = 1;
        StringBuilder line = new StringBuilder(mod.optString("Level")).append("  ·  ").append(text);
        for (String[] tag : row.tags) line.append(' ').append(tag[1]);
        if (last != null && !last.isEmpty()) line.append("  ·  ").append(last);
        section.lines.add(line.toString());
        section.rows.add(row);
    }

    /**
     * Affix page tab order: 前綴, 後綴, 紅王, 藍王, 追憶, 工藝台, 精髓, then the rest. The page's own
     * tables get short names (灼烙總督 固定 → 紅王 灼烙總督, … 尋夢追憶 固定 → 追憶); the empty
     * calculator tab is dropped.
     */
    static List<Section> affixSections(List<Section> mods, List<Section> page) {
        List<Section> all = new ArrayList<>(mods);
        for (Section section : page) {
            String title = section.title;
            if (title.startsWith("Modifiers Calc") || title.equals("匯入 物品")) continue;
            if (section.lines.size() <= 1 && section.cards.isEmpty() && title.contains("BaseItem")) continue;
            String renamed = title;
            if (title.startsWith("灼烙總督 固定")) renamed = "紅王 灼烙總督";
            else if (title.startsWith("吞噬天地 固定")) renamed = "藍王 吞噬天地";
            else if (title.contains("尋夢追憶 固定") && !title.contains("汙染")) renamed = "追憶";
            if (renamed.equals(title)) {all.add(section); continue;}
            Section copy = new Section(renamed);
            copy.cards.addAll(section.cards);
            copy.lines.addAll(section.lines);
            copy.rows.addAll(section.rows);
            all.add(copy);
        }
        List<Section> ordered = new ArrayList<>();
        // PoEDB order on item class pages: the item lists (傳奇、基底) come before the affix tabs
        for (Section section : all) if (!section.cards.isEmpty()) ordered.add(section);
        for (String wanted : AFFIX_TABS) {
            for (Section section : all) if (section.title.equals(wanted) && !ordered.contains(section)) ordered.add(section);
        }
        for (Section section : all) if (!ordered.contains(section)) ordered.add(section);
        return ordered;
    }

    /**
     * A <tr> as cells. The main cell is the one with PoEDB badges (span.badge) or else the longest;
     * its badges become tags and its first link the target.
     */
    private static Row tableRow(Element tr) {
        Row out = new Row();
        List<Element> cells = new ArrayList<>();
        for (Element cell : tr.children()) {
            if ("td".equals(cell.tagName()) || "th".equals(cell.tagName())) cells.add(cell);
            if ("th".equals(cell.tagName())) out.header = true;
        }
        int main = -1, longest = -1, longestLength = -1;
        for (int i = 0; i < cells.size(); i++) {
            if (main < 0 && !cells.get(i).select("span.badge").isEmpty()) main = i;
            int length = cells.get(i).text().length();
            if (length > longestLength) {longest = i; longestLength = length;}
        }
        if (main < 0) main = Math.max(0, longest);
        for (int i = 0; i < cells.size(); i++) {
            Element cell = cells.get(i);
            Element copy = cell.clone();
            if (i == main) {
                for (Element badge : cell.select("span.badge")) {
                    String text = badge.text().trim();
                    if (!text.isEmpty()) out.tags.add(new String[]{badge.attr("data-tag"), text});
                }
                copy.select("span.badge").remove();
                Element link = cell.selectFirst("a[href]");
                if (link != null) {
                    String slug = slugFromLink(link.absUrl("href"), ROOT);
                    if (slug != null) out.link = slug;
                }
            }
            String text = copy.text().trim();
            if (text.length() > 400) text = text.substring(0, 400) + "…";
            out.cells.add(text);
        }
        // Drop empty cells (keeping the main index right).
        for (int i = out.cells.size() - 1; i >= 0; i--) {
            if (out.cells.get(i).isEmpty() && i != main) {
                out.cells.remove(i);
                if (i < main) main--;
            }
        }
        out.main = main;
        return out.cells.isEmpty() ? null : out;
    }

    /**
     * itemdb/aliases.tsv: every PoEDB index entry with its 台服 name, 國服 name and player slang
     * (tools/build_aliases.py). Installed once from assets; built-in ALIASES stay first.
     */
    private static volatile List<Entry> aliasTable = new ArrayList<>();

    static void installAliases(java.io.InputStream in) throws IOException {
        List<Entry> out = new ArrayList<>();
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                String[] f = line.split("\t", -1);
                if (f.length < 4 || f[0].isEmpty() || f[1].isEmpty()) continue;
                out.add(Entry.topic(f[0], f[1], f[2], f[3].isEmpty() ? f[2] : f[3]));
            }
        }
        aliasTable = out;
    }

    static int aliasCount() {return aliasTable.size();}

    /** Category of a slug in the alias table (傳奇 / 技能寶石 / 命運卡 / 通貨 …), or null. */
    /** 台服 name of an alias-table slug (e.g. Necromancer → 死靈師), or null. */
    static String aliasName(String slug) {
        for (Entry entry : aliasTable) if (entry.slug.equalsIgnoreCase(slug)) return entry.name;
        return null;
    }

    static String aliasCategory(String slug) {
        for (Entry entry : aliasTable) if (entry.slug.equalsIgnoreCase(slug)) return entry.category;
        return null;
    }

    private static List<Entry> withAliasTable(Entry[] builtIn) {
        List<Entry> out = new ArrayList<>(Arrays.asList(builtIn));
        out.addAll(aliasTable);
        return out;
    }

    private Poedb() {}
}
