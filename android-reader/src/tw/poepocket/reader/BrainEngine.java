package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.SequenceInputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Local runtime for the dedicated :brains process, used under BrainActivity's single worker. */
final class BrainEngine {
    static final String BUILTIN="builtin";
    private static final String DATA="appraiser/data/poe1/";
    private static final String STOCK="itemdb/search-knowledge.tsv.gz";
    private static final String CATALOG="itemdb/stat-catalog.tsv.gz";
    private static final String ASSET_NAME="knowledge/gpt-brain.zip";
    private final Context app;
    /** Re-fetched on every use: the :brains process writes, the main process reads (MODE_MULTI_PROCESS re-reads a changed file). */
    @SuppressWarnings("deprecation")
    private SharedPreferences prefs() {return app.getSharedPreferences("brain_profiles",Context.MODE_PRIVATE|Context.MODE_MULTI_PROCESS);}
    private static BrainEngine search;
    /** The engine the main process uses for 「幫我找」 (the brain screen has its own in :brains). */
    static synchronized BrainEngine forSearch(Context context) {
        if (search==null) search=new BrainEngine(context);
        return search;
    }
    private final File folder;
    private final Set<String> existing=new HashSet<>();
    private final Map<String,String> officialCurrency=new HashMap<>();
    private final Map<String,String> officialStats=new HashMap<>();
    private TradeFinder.Items items;
    private BuildShopping shopping;
    private byte[] baseline;
    private String baseHash;
    private String installed="";
    private BrainText adapter;
    private List<String[]> glossary=java.util.Collections.emptyList();

    BrainEngine(Context context) {
        app=context.getApplicationContext();
        folder=new File(app.getNoBackupFilesDir(),"brain_profiles");
    }

    String mode() {return prefs().getString("mode",BrainPack.CLAUDE);}
    void setMode(String mode) {prefs().edit().putString("mode",mode).apply();}

    private void prepare() throws IOException,JSONException {
        if (items!=null && baseline!=null && baseHash!=null) return;
        existing.clear();
        officialCurrency.clear();
        officialStats.clear();
        try (InputStream input=AssetStreams.text(AssetStreams.open(app.getAssets(),STOCK))) {
            baseline=BrainPack.readBytes(input,24*1024*1024);
        }
        baseHash=BrainPack.sha(baseline);
        addTerms(new BufferedReader(new InputStreamReader(new ByteArrayInputStream(baseline),StandardCharsets.UTF_8)),false);
        try (InputStream src=AssetStreams.open(app.getAssets(),CATALOG);
             BufferedReader rows=new BufferedReader(new InputStreamReader(AssetStreams.text(src),StandardCharsets.UTF_8))) {
            for (String line;(line=rows.readLine())!=null;) {
                String[] f=line.split("\t",-1);
                if (f.length>=3) officialStats.put(f[0],f[2]);
            }
        }
        officialStats.keySet().retainAll(tradeStats("cmn-Hant"));
        officialStats.keySet().retainAll(tradeStats("en"));
        try (InputStream src=AssetStreams.open(app.getAssets(),CATALOG)) {SearchKnowledge.installCatalog(src);}
        try (InputStream src=app.getAssets().open("itemdb/aliases.tsv")) {Poedb.installAliases(src);}
        try (BufferedReader rows=new BufferedReader(new InputStreamReader(app.getAssets().open("itemdb/aliases.tsv"),StandardCharsets.UTF_8))) {
            addTerms(rows,true);
        }
        readItems();
        try (InputStream src=app.getAssets().open("build-shopping/righteous-fire-chieftain-330.json")) {
            shopping=BuildShopping.load(src);
        }
        AliasLearner.load(app);
        LearnedTerms.load(app);
        try (InputStream src=app.getAssets().open(DATA+"cmn-Hant/items.ndjson")) {
            items=TradeFinder.Items.load(src);
        }
    }

    private void addTerms(BufferedReader rows,boolean general) throws IOException {
        try (BufferedReader reader=rows) {
            for (String line;(line=reader.readLine())!=null;) {
                if (line.startsWith("#")) continue;
                String[] col=line.split("\t",-1);
                if (col.length<2) continue;
                existing.add(BrainPack.key(col[0]));
                if (general) {
                    existing.add(BrainPack.key(col[1]));
                    if (col.length>=4) for (String alias:col[3].split("\\|")) existing.add(BrainPack.key(alias));
                }
            }
        }
    }

    private Set<String> tradeStats(String language) throws IOException,JSONException {
        Set<String> ids=new HashSet<>();
        try (BufferedReader rows=new BufferedReader(new InputStreamReader(
                app.getAssets().open(DATA+language+"/stats.ndjson"),StandardCharsets.UTF_8))) {
            for (String line;(line=rows.readLine())!=null;) {
                if (line.trim().isEmpty()) continue;
                JSONObject trade=new JSONObject(line).optJSONObject("trade");
                JSONObject groups=trade==null?null:trade.optJSONObject("ids");
                if (groups==null) continue;
                for (java.util.Iterator<String> keys=groups.keys();keys.hasNext();) {
                    JSONArray group=groups.optJSONArray(keys.next());
                    if (group!=null) for (int i=0;i<group.length();i++) ids.add(group.getString(i));
                }
            }
        }
        return ids;
    }

    private void readItems() throws IOException,JSONException {
        try (BufferedReader rows=new BufferedReader(new InputStreamReader(app.getAssets().open(DATA+"cmn-Hant/items.ndjson"),StandardCharsets.UTF_8))) {
            for (String line;(line=rows.readLine())!=null;) {
                if (line.trim().isEmpty()) continue;
                JSONObject row=new JSONObject(line);
                String ref=row.optString("refName"), label=row.optString("name");
                existing.add(BrainPack.key(ref));
                existing.add(BrainPack.key(label));
                if ("ITEM".equals(row.optString("namespace")) && row.optBoolean("exchangeable")) officialCurrency.put(ref,label);
            }
        }
    }

    private String current(String brain) {return prefs().getString(brain+".current",BUILTIN);}
    private String previous(String brain) {return prefs().getString(brain+".previous","");}
    boolean canRestore(String brain) {return !previous(brain).isEmpty();}
    boolean imported(String brain) {return !BUILTIN.equals(current(brain));}

    private BrainPack read(String brain,String id) throws IOException,JSONException {
        if (BUILTIN.equals(id) && BrainPack.CLAUDE.equals(brain)) return null;
        if (!BUILTIN.equals(id) && !id.matches("[a-f0-9]{64}")) throw new IOException("unknown stored pack");
        try (InputStream input=BUILTIN.equals(id)?app.getAssets().open(ASSET_NAME):Files.newInputStream(new File(folder,id+".zip").toPath())) {
            byte[] bytes=BrainPack.readBytes(input,BrainPack.MAX_ZIP);
            if (!BUILTIN.equals(id) && !id.equals(BrainPack.sha(bytes))) throw new IOException("stored pack checksum");
            return BrainPack.read(new ByteArrayInputStream(bytes),brain,baseHash);
        }
    }

    void install(String brain,InputStream input) throws IOException,JSONException {
        prepare();
        byte[] data=BrainPack.readBytes(input,BrainPack.MAX_ZIP);
        BrainPack pack=BrainPack.read(new ByteArrayInputStream(data),brain,baseHash);
        pack.validate(existing,officialStats,items,officialCurrency);
        String id=BrainPack.sha(data), old=current(brain), older=previous(brain);
        if (id.equals(old)) return;
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("pack directory");
        File part=File.createTempFile("brain-", ".part",folder);
        try {
            Files.write(part.toPath(),data);
            Files.move(part.toPath(),new File(folder,id+".zip").toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            if (!prefs().edit().putString(brain+".current",id).putString(brain+".previous",old).commit()) {
                // Restore the last selection in memory as well if Android could not persist it.
                prefs().edit().putString(brain+".current",old).putString(brain+".previous",older).commit();
                throw new IOException("pack selection");
            }
            if (older.matches("[a-f0-9]{64}") && !older.equals(old) && !older.equals(id)) {
                new File(folder,older+".zip").delete();
            }
        } finally {part.delete();}
    }

    void restore(String brain) throws IOException,JSONException {
        prepare();
        String old=current(brain), prior=previous(brain);
        if (prior.isEmpty()) return;
        read(brain,prior);
        if (!prefs().edit().putString(brain+".current",prior).putString(brain+".previous",old).commit()) {
            prefs().edit().putString(brain+".current",old).putString(brain+".previous",prior).commit();
            throw new IOException("pack selection");
        }
    }

    /** The player's / AI's taught words feed every brain except the pure one. */
    private void learned(String brain) {
        if (BrainPack.PURE.equals(brain)) {AliasLearner.clear();LearnedTerms.clear();}
        else {AliasLearner.load(app);LearnedTerms.load(app);}
    }

    private void activate(String brain) throws IOException,JSONException {
        prepare();
        boolean pure=BrainPack.PURE.equals(brain);
        String source=pure?BrainPack.GPT:brain;   // the pure brain carries the GPT pack
        String id=current(source), key=brain+"/"+id;
        if (key.equals(installed)) return;
        BrainPack pack=read(source,id);
        if (pack!=null) pack.validate(existing,officialStats,items,officialCurrency);
        BrainText next=pack==null?null:BrainText.load(new StringReader(new String(pack.terms,StandardCharsets.UTF_8)),items);
        byte[] stock=baseline;
        if (pure) try (InputStream catalog=AssetStreams.text(AssetStreams.open(app.getAssets(),CATALOG))) {stock=OfficialLexicon.filter(baseline,catalog);}
        InputStream lexicon=new ByteArrayInputStream(stock);
        if (pack!=null) lexicon=new SequenceInputStream(lexicon,new ByteArrayInputStream(pack.stats));
        List<String[]> notes=new ArrayList<>();
        if (pack!=null) for (String line:BrainPack.lines(pack.terms)) {
            String[] row=line.split("\t",-1);
            if (row[0].equals("build") || row[0].equals("craft-context")) notes.add(row);
        }
        SearchKnowledge.install(lexicon);
        StatSearch.reset();
        adapter=next;
        glossary=notes;
        installed=key;
    }

    /** Which brain 「幫我找」 reads: GPT when chosen; 小克 for 小克 and for the side-by-side compare screen. */
    String searchBrain() {String m=mode();return BrainPack.GPT.equals(m)||BrainPack.PURE.equals(m)?m:BrainPack.CLAUDE;}

    /** False while the shared lexicon is still the stock one (nothing to switch): the normal path stays untouched. */
    synchronized boolean switching() {return !installed.isEmpty() || !BrainPack.CLAUDE.equals(searchBrain()) || imported(BrainPack.CLAUDE);}

    /** The formal search path: the chosen brain's lexicon and terms, the player's own learned words (re-read from disk). */
    synchronized TradeFinder.Plan parse(String sentence) throws IOException,JSONException {
        String brain=searchBrain();
        activate(brain);
        learned(brain);
        return adapter==null?TradeFinder.parse(sentence,items):adapter.parse(sentence,items);
    }

    Preview query(String brain,String sentence,String realm) throws IOException,JSONException {
        activate(brain);
        learned(brain);   // a word taught in the other process shows up here too
        BuildShopping.Match guide=shopping.match(sentence);
        if (guide!=null) {
            JSONArray payload=new JSONArray();
            List<String> text=new ArrayList<>();
            text.add("流派購裝");
            if (!guide.question.isEmpty()) text.add(guide.question);
            for (BuildShopping.Option option:guide.options) {
                text.add(option.label);
                String server=option.plan.realm==null?realm:option.plan.realm;
                text.addAll(TradeFinder.describe(option.plan,server));
                payload.put(TradeFinder.request(option.plan,server));
            }
            for (String[] choice:guide.choices) text.add(choice[0]);
            explain(sentence,text);
            return new Preview(text,"請確認流派方案",payload);
        }
        TradeFinder.Plan plan=adapter==null?TradeFinder.parse(sentence,items):adapter.parse(sentence,items);
        String server=plan.realm==null?realm:plan.realm;
        List<String> text=TradeFinder.describe(plan,server);
        if (!plan.leftover.isEmpty()) text.add("未辨識："+plan.leftover);
        String clash=TradeFinder.conflict(plan);
        if (clash!=null) text.add(clash);
        explain(sentence,text);
        boolean confirm=!plan.understood() || !plan.leftover.isEmpty() || plan.question!=null || plan.uncertain || clash!=null;
        String status=confirm?"需要確認":plan.priceOnly()?"查價物品已識別":"條件已識別";
        Object output=plan.priceOnly()?(plan.unique!=null?"unique:"+plan.unique.ref:"item:"+plan.other.slug):
            plan.understood()?TradeFinder.request(plan,server):JSONObject.NULL;
        return new Preview(text,status,output);
    }

    private void explain(String sentence,List<String> result) {
        String folded=TradeFinder.fold(sentence.toLowerCase(java.util.Locale.ROOT));
        Set<String> shown=new HashSet<>();
        for (String[] entry:glossary) {
            String term=TradeFinder.fold(entry[1].toLowerCase(java.util.Locale.ROOT));
            boolean ascii=term.chars().allMatch(c->c<128);
            if (!folded.contains(term) || (ascii && !java.util.regex.Pattern.compile(
                    "(?<![a-z0-9])"+java.util.regex.Pattern.quote(term)+"(?![a-z0-9])").matcher(folded).find())) continue;
            if (shown.add(entry[2])) result.add("術語 "+entry[1]+" · "+entry[2]+"\n"+entry[4]);
            if (shown.size()>=3) break;
        }
    }

    static final class Preview {
        final List<String> text;
        final String status;
        final Object output;
        Preview(List<String> text,String status,Object output) {this.text=text;this.status=status;this.output=output;}
        boolean agrees(Preview other) throws JSONException {return status.equals(other.status) && signature(output).equals(signature(other.output));}
    }

    private static String signature(Object value) throws JSONException {
        if (value instanceof JSONObject) {
            JSONObject object=(JSONObject)value;
            List<String> keys=new ArrayList<>();
            for (java.util.Iterator<String> iter=object.keys();iter.hasNext();) keys.add(iter.next());
            java.util.Collections.sort(keys);
            StringBuilder result=new StringBuilder("{");
            for (String key:keys) result.append(JSONObject.quote(key)).append(':').append(signature(object.get(key))).append(',');
            return result.append('}').toString();
        }
        if (value instanceof JSONArray) {
            JSONArray array=(JSONArray)value;
            StringBuilder result=new StringBuilder("[");
            for (int i=0;i<array.length();i++) result.append(signature(array.get(i))).append(',');
            return result.append(']').toString();
        }
        return value instanceof String?JSONObject.quote((String)value):String.valueOf(value);
    }
}
