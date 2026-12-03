package tw.poepocket.reader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Offline build-shopping presets. The player chooses and can edit the returned TradeFinder plan. */
final class BuildShopping {
    private static final Pattern BUILD=Pattern.compile("正義之火|正义之火|正火|righteous fire|\\brf\\b");
    private static final Pattern HEAD=Pattern.compile("頭盔|头盔|頭|头|helmet");
    private static final Pattern CHEAP=Pattern.compile("便宜|過渡|过渡|入門|入门|預算|预算|budget");
    private static final Pattern ENDGAME=Pattern.compile("畢業|毕业|偽[連连]|伪[連连]|頂配|顶配|endgame|end game|pseudo.?link");
    private static final Pattern FIRE_TRAP=Pattern.compile("火焰陷阱|火陷|fire trap");
    private static final Pattern RF_SOCKET=Pattern.compile("正火[放插]頭盔?|正火[放插]头盔?|正義之火[放插]頭盔?|rf in (the )?helmet");
    private static final Pattern NO_CONCENTRATED=Pattern.compile("(不要|排除|不帶|不带|沒有|没有|no|without)\\s*(集中(效應|效应)?(輔助|辅助)?|concentrated effect)");
    private static final Pattern OPEN_SUFFIX=Pattern.compile("(留|空)\\s*(至少\\s*)?[一1]\\s*(個|个)?\\s*(空)?後(綴)?|(留|空)\\s*(至少\\s*)?[一1]\\s*(个)?\\s*(空)?后(缀)?|\\b(one |1 )?open suffix\\b");
    private static final Pattern NO_CORRUPT=Pattern.compile("(不要|排除|不帶|不带|沒有|没有|非|未|no|without)\\s*腐化(的)?|不腐化|uncorrupted|non-?corrupted");
    private static final Pattern OTHER_SLOT=Pattern.compile("盾牌|盾|鞋子|鞋|靴|戒指|戒|手套|胸甲|衣服|腰帶|腰带|項鍊|项链|護符|护符|武器|弓|劍|剑|斧|錘|锤|杖|匕首|爪|箭袋");
    private static final Pattern TAIWAN=Pattern.compile("台服|臺服|台湾服|台灣服|\\btw\\b");
    private static final Pattern INTERNATIONAL=Pattern.compile("國際服|国际服|\\bintl\\b|international");
    private static final Pattern FILLER=Pattern.compile("我要|我想|想要|幫我|帮我|買|买|找|一下|的|幫忙|帮忙|酋長|酋长|\\b(i|want|to|buy|find|a|the|chieftain)\\b|[\\s，,。.!！?？]+");
    private static final List<String> ALL_PROFILES=Arrays.asList("transition","fire-trap","righteous-fire");
    private static final String CONCENTRATED="explicit.indexable_support_98";
    private static final String SUFFIX="pseudo.pseudo_number_of_empty_suffix_mods";

    static final class Option {
        final String id,label,note;
        final TradeFinder.Plan plan;
        Option(String id,String label,String note,TradeFinder.Plan plan) {
            this.id=id;this.label=label;this.note=note;this.plan=plan;
        }
    }

    static final class Match {
        final List<Option> options;
        /** Text to show for clarification; empty when a preset can be confirmed as shown. */
        final String question;
        /** Buttons for a question with no preset: {label, sentence to search instead}. Never sent without a click. */
        final List<String[]> choices;
        Match(List<Option> options,String question) {this(options,question,Collections.<String[]>emptyList());}
        Match(List<Option> options,String question,List<String[]> choices) {
            this.options=Collections.unmodifiableList(options);this.question=question;this.choices=Collections.unmodifiableList(choices);
        }
    }

    private final JSONObject catalog;
    final String patch;
    final List<String> sources;

    private BuildShopping(JSONObject catalog) throws JSONException,IOException {
        this.catalog=catalog;
        patch=catalog.getString("patch");
        if (catalog.getInt("schema")!=1 || !"poe1".equals(catalog.getString("game"))
                || !"3.30".equals(patch) || !"righteous-fire-chieftain".equals(catalog.getString("build"))) {
            throw new IOException("不支援的流派資料版本");
        }
        JSONArray profiles=catalog.getJSONArray("profiles");
        Set<String> ids=new LinkedHashSet<>();
        for (int i=0;i<profiles.length();i++) {
            JSONObject profile=profiles.getJSONObject(i);
            if (!ids.add(profile.getString("id"))) throw new IOException("流派方案重複");
            option(profile,null,false,false);
        }
        if (ids.size()!=ALL_PROFILES.size() || !ids.containsAll(ALL_PROFILES)) throw new IOException("正火頭方案不完整");
        JSONArray citations=catalog.getJSONArray("sources");
        List<String> urls=new ArrayList<>();
        for (int i=0;i<citations.length();i++) urls.add(citations.getString(i));
        sources=Collections.unmodifiableList(urls);
    }

    static BuildShopping load(InputStream input) throws IOException {
        try (InputStream in=input; ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] chunk=new byte[4096];
            for (int n;(n=in.read(chunk))!=-1;) {
                if (bytes.size()+n>65536) throw new IOException("流派資料太大");
                bytes.write(chunk,0,n);
            }
            return new BuildShopping(new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8)));
        } catch (JSONException invalid) {throw new IOException("流派資料格式不符",invalid);}
    }

    /** Returns null for other queries, so the existing search keeps its entry point. */
    Match match(String sentence) throws JSONException {
        if (sentence==null) return null;
        String query=Normalizer.normalize(sentence,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        if (!has(BUILD,query)) return null;
        if (!has(HEAD,query)) {
            // 「正火用的盾牌」「正火鞋 跑速30」「正火裝備」: the preset data only covers the helmet. Ask; never search the plain item as if it were a preset.
            List<String[]> choices=new ArrayList<>();
            boolean slot=has(OTHER_SLOT,query);
            String plain=BUILD.matcher(query).replaceAll(" ").replaceAll("(用的|用來|用来|專用|专用|流派)"," ").replaceAll("\\s+"," ").trim();
            if (slot && !plain.isEmpty()) choices.add(new String[]{"改用一般搜尋（拿掉「正火」，保留你其他條件）：「"+plain+"」",plain});
            choices.add(new String[]{"查正火頭盔（過渡／火焰陷阱／正義之火三種方案）","正火頭"});
            return new Match(new ArrayList<Option>(),slot?"正火導購目前只有「頭盔」的資料，這個部位還沒有。要怎麼做？":"正火裝備要查哪個部位／階段？目前有資料的是頭盔。",choices);
        }
        boolean cheap=has(CHEAP,query), endgame=has(ENDGAME,query);
        boolean trap=has(FIRE_TRAP,query), rf=has(RF_SOCKET,query);
        boolean tw=has(TAIWAN,query), intl=has(INTERNATIONAL,query);
        boolean excludesConcentrated=has(NO_CONCENTRATED,query), openSuffix=has(OPEN_SUFFIX,query);
        boolean uncorrupted=has(NO_CORRUPT,query);
        String realm=tw==intl?null:tw?"tw":"intl";
        boolean ambiguous=(cheap && endgame) || (trap && rf) || (cheap && (trap || rf));
        List<String> selected=ALL_PROFILES;
        if (!ambiguous) {
            if (cheap) selected=Collections.singletonList("transition");
            else if (trap) selected=Collections.singletonList("fire-trap");
            else if (rf) selected=Collections.singletonList("righteous-fire");
            else if (endgame) selected=Arrays.asList("fire-trap","righteous-fire");
        }

        String extra=query;
        for (Pattern term:new Pattern[]{RF_SOCKET,NO_CONCENTRATED,NO_CORRUPT,OPEN_SUFFIX,FIRE_TRAP,BUILD,HEAD,CHEAP,ENDGAME,TAIWAN,INTERNATIONAL,FILLER}) {
            extra=term.matcher(extra).replaceAll("");
        }
        List<Option> options=new ArrayList<>();
        JSONArray profiles=catalog.getJSONArray("profiles");
        for (int i=0;i<profiles.length();i++) {
            JSONObject profile=profiles.getJSONObject(i);
            if (selected.contains(profile.getString("id"))) {
                Option built=option(profile,realm,excludesConcentrated,openSuffix);
                if (uncorrupted) built.plan.corrupted=Boolean.FALSE;   // 「不要腐化」 applies to every preset
                options.add(built);
            }
        }
        String question=!extra.isEmpty()?"有條件需確認："+extra
            :tw && intl?"請選台服或國際服。"
            :options.size()>1?"這頂頭盔要過渡、放火焰陷阱，還是放正義之火？":"";
        return new Match(options,question);
    }

    private Option option(JSONObject profile,String realm,boolean excludeConcentrated,boolean openSuffix) throws JSONException {
        TradeFinder.Plan plan=new TradeFinder.Plan();
        plan.realm=realm;
        plan.category=catalog.getString("category");
        plan.categoryLabel="頭盔";
        plan.rarity=catalog.getString("rarity");
        plan.rarityLabel="稀有";
        if (profile.has("links")) plan.links=profile.getInt("links");
        JSONArray conditions=profile.getJSONArray("conditions");
        for (int i=0;i<conditions.length();i++) {
            JSONObject row=conditions.getJSONObject(i);
            String id=row.getString("id");
            if (excludeConcentrated && CONCENTRATED.equals(id)) continue;
            TradeFinder.Condition c=new TradeFinder.Condition(id,row.getString("label"));
            c.min=row.getInt("min");
            plan.conditions.add(c);
        }
        if (excludeConcentrated) {
            TradeFinder.Condition c=new TradeFinder.Condition(CONCENTRATED,"插槽內建集中效應輔助");
            c.not=true;
            plan.conditions.add(c);
        }
        if (openSuffix) {
            TradeFinder.Condition c=new TradeFinder.Condition(SUFFIX,"空後綴");
            c.min=1;
            plan.conditions.add(c);
        }
        return new Option(profile.getString("id"),profile.getString("label"),profile.getString("note"),plan);
    }

    private static boolean has(Pattern pattern,String query) {return pattern.matcher(query).find();}
}
