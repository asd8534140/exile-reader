package tw.poepocket.reader;

import java.io.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

final class ItemEvidence {
    private static final Pattern NUMBER=Pattern.compile("[+−-]?[0-9]+(?:\\.[0-9]+)?");
    private static final Pattern MARKER=Pattern.compile("(?i)\\s*\\((implicit|explicit|crafted|fractured|enchant|固定|顯性|工藝|破裂|附魔)\\)$");
    private final EquipmentHints hints;
    private final java.util.function.UnaryOperator<String> fold;
    private final Map<String,Set<String>> uniquesByBase=new HashMap<>();
    private final Map<String,Set<String>> uniquesByCategory=new HashMap<>();
    private final Map<Integer,List<String>> baseHeadings=new HashMap<>(), uniqueHeadings=new HashMap<>();
    private final Map<String,Set<String>> gems=new HashMap<>();
    private final Map<String,Set<String>> bases=new HashMap<>();
    private final Map<String,Set<String>> unique=new HashMap<>();
    private final Map<String,String> chinese=new HashMap<>();
    private final Map<String,Set<String>> stats=new HashMap<>();
    private final Map<Integer,Set<String>> statLabels=new HashMap<>();
    private final Map<String,Set<String>> statRefs=new HashMap<>();
    private final Map<String,String> chineseStats=new HashMap<>();

    ItemEvidence(InputStream source) throws IOException {this(source,new EquipmentHints());}

    ItemEvidence(InputStream source,EquipmentHints hints) throws IOException {this(source,hints,value->value);}

    ItemEvidence(InputStream source,EquipmentHints hints,java.util.function.UnaryOperator<String> fold) throws IOException {
        this.hints=hints;
        this.fold=fold;
        try (BufferedReader input=new BufferedReader(new InputStreamReader(AssetStreams.text(source),java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line;(line=input.readLine())!=null;) {
                String[] fields=line.split("\t",-1);
                if (fields.length!=6) continue;
                if (fields[0].equals("I")) {
                    boolean isUnique=fields[2].equals("UNIQUE");
                    add(isUnique?unique:bases,key(fields[3]),fields[4]+(isUnique?"\t"+fields[5]:""));
                    if (fields[1].equals("cmn-Hant")) chinese.put(fields[4],fields[3]);
                    if (isUnique && !fields[5].isEmpty()) {
                        String ref=fields[4]+"\t"+fields[5];
                        add(uniquesByBase,fields[5],ref);
                        String category=hints.categories.get(fields[5]);
                        if (category!=null) add(uniquesByCategory,category,ref);
                    }
                } else {
                    add(stats,template(fields[3]),fields[4]+"\t"+fields[5]+"\t"+key(fields[3]));
                    if (fields[1].equals("cmn-Hant")) {
                        chineseStats.putIfAbsent(fields[4],fields[3]);
                        String skeleton=hanLabel(fields[3]);
                        if (skeleton.length()>=4 && fields[3].contains("#")
                            && (fields[5].contains("explicit.") || fields[5].contains("implicit."))) {
                            statLabels.computeIfAbsent(skeleton.length(),k->new LinkedHashSet<>()).add(skeleton);
                            add(statRefs,skeleton,fields[4]);
                        }
                    }
                }
            }
        }
        for (Map.Entry<String,String> entry:hints.gems.entrySet()) add(gems,key(entry.getKey()),entry.getValue());
        indexHeadings(bases,baseHeadings);
        indexHeadings(unique,uniqueHeadings);
    }

    private static void indexHeadings(Map<String,Set<String>> from,Map<Integer,List<String>> into) {
        for (String word:from.keySet()) {
            if (word.matches("[\\p{IsHan}]{4,12}")) into.computeIfAbsent(word.length(),ignored->new ArrayList<>()).add(word);
        }
    }

    private static void add(Map<String,Set<String>> map,String key,String value) {
        map.computeIfAbsent(key,k->new LinkedHashSet<>()).add(value);
    }

    private String key(String value) {
        return Normalizer.normalize(fold.apply(value),Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replace('’','\'').replace('−','-').replaceAll("\\s+","");
    }

    private String template(String text) {
        return NUMBER.matcher(key(text)).replaceAll("#").replace("+#","#");
    }

    private String hanLabel(String text) {
        return fold.apply(text).replaceAll("[^\\p{IsHan}]","");
    }

    private static boolean oneSubstitution(String input,String label) {
        int changes=0;
        for (int i=0;i<input.length();i++) if (input.charAt(i)!=label.charAt(i) && ++changes>1) return false;
        return true;
    }

    private String suggestStat(String text) {
        String skeleton=hanLabel(text);
        if (skeleton.length()<4 || !NUMBER.matcher(text).find()) return "";
        Set<String> refs=new LinkedHashSet<>();
        for (String candidate:statLabels.getOrDefault(skeleton.length(),Collections.emptySet())) {
            if (oneSubstitution(skeleton,candidate)) refs.addAll(statRefs.get(candidate));
            if (refs.size()>1) return "";
        }
        return refs.isEmpty()?"":refs.iterator().next();
    }

    static final class Affix {
        final String text, original, ref, category;
        final Set<String> ids;
        final List<String> observed=new ArrayList<>();
        Integer tier;
        final boolean verifiedIdentity;
        boolean verifiedRoll;
        boolean modelValuesAgree;
        boolean rangeSupported;
        String supportedUnique="";
        String localNumber="";
        String rangeNote="";
        final Map<String,List<AffixFilter.Band>> bandsById=new LinkedHashMap<>();
        boolean outsideDocumentedRoll;

        Affix(String text,String original,String ref,Set<String> ids,boolean verifiedIdentity) {
            this.text=text;this.original=original;this.ref=ref;this.ids=ids;this.verifiedIdentity=verifiedIdentity;
            Set<String> kinds=new HashSet<>();
            for (String id:ids) kinds.add(id.split("\\.",2)[0]);
            category=kinds.size()==1?kinds.iterator().next():"待確認";
            Matcher values=NUMBER.matcher(original);
            while(values.find()) observed.add(values.group());
        }
    }

    static final class Result {
        final Map<String,AffixFilter> filters=new LinkedHashMap<>();
        List<EquipmentHints.Mod> versionMods=Collections.emptyList();
        boolean ordinaryVersion;
        int itemLevel() {
            try {return Integer.parseInt(level);} catch (NumberFormatException ignored) {return -1;}
        }
        String name="",base="",nameRef="",baseRef="",rarity="待確認", level="未顯示";
        String corruption="待確認",quality="未顯示";
        int score;
        String diagnostics="";
        boolean suggestedIdentity;
        String category="", colorHint="";
        final List<Candidate> candidates=new ArrayList<>();
        final List<String> knownMods=new ArrayList<>();
        final List<Affix> affixes=new ArrayList<>();
        final List<String> original;
        Result(List<String> lines) {original=new ArrayList<>(lines);}
    }

    static boolean sufficientForFirstPass(Result result) {
        if (result==null || result.baseRef.isEmpty()) return false;
        if (result.rarity.equals("傳奇") && !result.nameRef.isEmpty() && !result.suggestedIdentity)
            return true;
        if (result.suggestedIdentity && !result.candidates.isEmpty() && result.colorHint.equals("unique")) {
            Candidate first=result.candidates.get(0);
            if (first.ref.equals(result.nameRef) && first.matchedMods>=2 &&
                (result.candidates.size()==1 || first.score>=result.candidates.get(1).score+8)) return true;
        }
        return result.rarity.equals("稀有") && !result.level.equals("未顯示")
            && result.affixes.stream().filter(affix->affix.verifiedIdentity).count()>=3;
    }

    static final class Candidate {
        final String name,base,ref,baseRef;
        final int score,matchedMods;
        final List<EquipmentHints.Mod> mods;
        Candidate(String name,String base,String ref,String baseRef,int score,int matchedMods,List<EquipmentHints.Mod> mods) {
            this.name=name;this.base=base;this.ref=ref;this.baseRef=baseRef;this.score=score;
            this.matchedMods=matchedMods;this.mods=mods;
        }
    }

    static void choose(Result result,Candidate candidate) {
        result.name=candidate.name;
        result.base=candidate.base;
        result.nameRef=candidate.ref;
        result.baseRef=candidate.baseRef;
        result.rarity="傳奇";
        result.suggestedIdentity=false;
        applyKnownMods(result,candidate);
    }

    private static void applyKnownMods(Result result,Candidate candidate) {
        result.versionMods=candidate.mods;
        result.ordinaryVersion=false;
        result.filters.clear();
        result.knownMods.clear();
        for (EquipmentHints.Mod mod:candidate.mods) result.knownMods.add(mod.display());
    }

    static Affix matchVersionMod(Result result,EquipmentHints.Mod mod,Set<Affix> consumed) {
        Affix selected=null;
        long same=result.versionMods.stream().filter(other->other.ref.equals(mod.ref)).count();
        for (Affix affix:result.affixes) {
            if (consumed.contains(affix)||!affix.ref.equals(mod.ref)) continue;
            boolean knownSource=affix.category.equals("implicit") || affix.category.equals("explicit");
            if (knownSource && !affix.category.equals(mod.source)) continue;
            if (!knownSource && (!affix.category.equals("待確認") || result.corruption.equals("已腐化"))) continue;
            if (same>1) {
                String groupToken=affix.localNumber;
                if (groupToken.isEmpty() && affix.verifiedIdentity && affix.observed.size()==1)
                    groupToken=affix.observed.get(0);
                if (!inBand(groupToken,mod)) continue;
            }
            if (selected!=null) return null;
            selected=affix;
        }
        return selected;
    }

    private static boolean inBand(String token,EquipmentHints.Mod mod) {
        if (token.isEmpty() || mod.min==null) return false;
        try {
            double value=Double.parseDouble(token.replace("%","").replace('−','-'));
            return value>=mod.min && value<=mod.max;
        } catch (NumberFormatException ignored) {return false;}
    }

    Result inspectText(String rawText) {
        return inspect(Arrays.asList(rawText.split("\\r?\\n")));
    }

    /**
     * Fix a misread name/base heading from AI vision against the item database. Only accepts a
     * single candidate (exact, or one character off); for uniques the base must also agree.
     * Returns {name, base}; unchanged values when unsure.
     */
    /** True when {@code name} (exactly, after the usual folding) is a unique's name and, if a base is given, that unique has that base. */
    boolean knownUnique(String name,String base) {
        Set<String> found=name==null?null:unique.get(key(name));
        if (found==null || found.isEmpty()) return false;
        if (base==null || base.isEmpty()) return true;
        Set<String> refs=closeHeading(bases,base);
        if (refs.size()!=1) return true;   // an unreadable base does not veto an exact unique name
        String baseRef=refs.iterator().next();
        for (String entry:found) {String[] id=entry.split("\t",2); if (id.length==2 && id[1].equals(baseRef)) return true;}
        return false;
    }

    /** Chinese names of the uniques that use this base (the base may be a slightly wrong Chinese name); empty if the base is not recognised. */
    List<String> uniquesOnBase(String base) {
        List<String> names=new ArrayList<>();
        if (base==null || base.isEmpty()) return names;
        Set<String> refs=closeHeading(bases,base);
        if (refs.size()!=1) return names;
        String baseRef=refs.iterator().next();
        Set<String> seen=new LinkedHashSet<>();
        for (Set<String> entries:unique.values()) for (String entry:entries) {
            String[] id=entry.split("\t",2);
            if (id.length==2 && id[1].equals(baseRef) && seen.add(id[0])) names.add(chinese.getOrDefault(id[0],id[0]));
        }
        return names;
    }

    /** English names of the uniques that use this (Chinese or English, possibly one typo off) base; empty if the base is not recognised. */
    List<String> enUniquesOnBase(String base) {
        List<String> names=new ArrayList<>();
        if (base==null || base.isEmpty()) return names;
        Set<String> refs=closeHeading(bases,base);
        if (refs.size()!=1) return names;
        for (String ref:uniquesByBase.getOrDefault(refs.iterator().next(),Collections.emptySet())) {
            String en=ref.split("\t",2)[0];
            if (!names.contains(en)) names.add(en);
        }
        Collections.sort(names);
        return names;
    }

    /** Official Chinese name of an English item / unique name, or the English name when there is none. */
    String zhName(String english) {return chinese.getOrDefault(english,english);}

    /** The Chinese official name when this (Chinese or English) text is exactly one known non-unique item (currency, corpse, fragment…), else null. */
    String zhItemName(String name) {
        if (name==null || name.isEmpty()) return null;
        Set<String> refs=bases.get(key(name).replaceAll("^[^\\p{L}]+|[^\\p{L}]+$",""));
        if (refs==null || refs.size()!=1) return null;
        String ref=refs.iterator().next();
        return chinese.getOrDefault(ref,null);
    }

    /** The Chinese official name of a unique given its Chinese or English name (exact), else null. */
    String zhUniqueName(String name) {
        if (name==null || name.isEmpty()) return null;
        Set<String> found=unique.get(key(name).replaceAll("^[^\\p{L}]+|[^\\p{L}]+$",""));
        if (found==null) return null;
        Set<String> ids=new LinkedHashSet<>();
        for (String entry:found) ids.add(entry.split("\t",2)[0]);
        return ids.size()==1?chinese.get(ids.iterator().next()):null;
    }

    private String trimKey(String text) {return key(text).replaceAll("^[^\\p{L}]+|[^\\p{L}]+$","");}

    /** English name of exactly one known non-unique item / base (given its Chinese or English name), else null. */
    String enItemName(String name) {
        if (name==null || name.isEmpty()) return null;
        Set<String> refs=bases.get(trimKey(name));
        return refs!=null && refs.size()==1?refs.iterator().next():null;
    }

    /** {English unique name, English base} of exactly one unique (given its Chinese or English name), else null. */
    String[] enUnique(String name) {
        if (name==null || name.isEmpty()) return null;
        Set<String> found=unique.get(trimKey(name));
        if (found==null) return null;
        Set<String> ids=new LinkedHashSet<>();
        String base="";
        for (String entry:found) {String[] id=entry.split("\t",2);ids.add(id[0]);if (id.length==2) base=id[1];}
        return ids.size()==1?new String[]{ids.iterator().next(),base}:null;
    }

    /** English names of the uniques on this (English) base whose English name starts with the given (cut-off) text. */
    List<String> uniquesStartingWith(String baseRef,String start) {
        List<String> out=new ArrayList<>();
        String want=start.trim().toLowerCase(Locale.ROOT);
        if (want.length()<4) return out;
        for (String ref:uniquesByBase.getOrDefault(baseRef,Collections.emptySet())) {
            String en=ref.split("\t",2)[0];
            if (en.toLowerCase(Locale.ROOT).startsWith(want) && !out.contains(en)) out.add(en);
        }
        return out;
    }

    /** True when this (Chinese or English) name is an equipment base (ring, boots, claw…), i.e. never currency. */
    boolean isEquipmentBase(String name) {
        String ref=enItemName(name);
        if (ref==null) return false;
        return hints!=null && hints.categories.containsKey(ref) || uniquesByBase.containsKey(ref);
    }

    /** True when the text is (or is one typo from) exactly one known base type. */
    boolean knownBase(String base) {
        return base!=null && !base.isEmpty() && closeHeading(bases,base).size()==1;
    }

    /** True when the text is the Chinese name of any unique in the catalog. */
    boolean isUniqueName(String name) {
        if (name==null || name.isEmpty()) return false;
        Set<String> found=unique.get(key(name).replaceAll("^[^\\p{L}]+|[^\\p{L}]+$",""));
        return found!=null && !found.isEmpty();
    }

    /** The Chinese base name when the (possibly misspelt) base is one known base, else the input. */
    String fixBase(String base) {return correctHeading("",base,false)[1];}

    String[] correctHeading(String name,String base,boolean isUnique) {
        String fixedBase=base;
        String baseRef="";
        if (base!=null && !base.isEmpty()) {
            Set<String> refs=closeHeading(bases,base);
            if (refs.size()==1) {baseRef=refs.iterator().next();fixedBase=chinese.getOrDefault(baseRef,base);}
        }
        String fixedName=name;
        if (isUnique && name!=null && !name.isEmpty()) {
            Set<String> found=new LinkedHashSet<>();
            for (String entry:closeHeading(unique,name)) {
                String[] id=entry.split("\t",2);
                if (baseRef.isEmpty() || (id.length==2 && id[1].equals(baseRef))) found.add(entry);
            }
            if (found.size()==1) {
                String[] id=found.iterator().next().split("\t",2);
                fixedName=chinese.getOrDefault(id[0],name);
                if (baseRef.isEmpty() && id.length==2) fixedBase=chinese.getOrDefault(id[1],fixedBase);
            }
        }
        return new String[]{fixedName,fixedBase};
    }

    private Set<String> closeHeading(Map<String,Set<String>> catalog,String text) {
        String word=key(text).replaceAll("^[^\\p{L}]+|[^\\p{L}]+$","");
        Set<String> exact=catalog.get(word);
        if (exact!=null) return exact;
        if (!word.matches("[\\p{IsHan}]{3,12}")) return Collections.emptySet();
        Set<String> candidates=new LinkedHashSet<>();
        Map<Integer,List<String>> headings=catalog==bases?baseHeadings:uniqueHeadings;
        for (int size=word.length()-1;size<=word.length()+1;size++) {
            for (String target:headings.getOrDefault(size,Collections.emptyList())) {
                if (word.length()==size ? oneSubstitution(word,target) : ReaderTerms.close(target,word))
                    candidates.addAll(catalog.get(target));
            }
        }
        return candidates;
    }

    private void proposeTitle(Result output,List<String> lines) {
        if (lines.size()<2 || !output.nameRef.isEmpty() || !output.rarity.equals("待確認")) return;
        Set<String> possibleNames=closeHeading(unique,lines.get(0));
        Set<String> possibleBases=closeHeading(bases,lines.get(1));
        Set<String> matches=new LinkedHashSet<>();
        for (String value:possibleNames) {
            String[] identity=value.split("\t",2);
            if (identity.length==2 && possibleBases.contains(identity[1])) matches.add(value);
        }
        if (matches.size()!=1) return;
        String[] identity=matches.iterator().next().split("\t",2);
        output.nameRef=identity[0];
        output.baseRef=identity[1];
        output.name=chinese.getOrDefault(identity[0],identity[0]);
        output.base=chinese.getOrDefault(identity[1],identity[1]);
        output.rarity="傳奇候選";
        output.suggestedIdentity=true;
        output.score+=20;
    }

    private void rankCandidates(Result output,List<String> lines,boolean uniqueRarity) {
        if (output.rarity.equals("稀有") || output.rarity.equals("魔法") || output.rarity.equals("普通")) return;
        if (output.colorHint.equals("rare") && !uniqueRarity && output.nameRef.isEmpty()) {
            output.rarity="稀有候選";
            return;
        }
        if (output.nameRef.isEmpty() && !uniqueRarity && !output.colorHint.equals("unique")) return;
        Set<String> possibleBases=new HashSet<>();
        if (!output.baseRef.isEmpty()) possibleBases.add(output.baseRef);
        else for (String line:lines.subList(0,Math.min(3,lines.size())))
            if (!hints.isType(key(line))) possibleBases.addAll(closeHeading(bases,line));
        Set<String> possibleNames=new HashSet<>();
        for (String line:lines.subList(0,Math.min(2,lines.size()))) possibleNames.addAll(closeHeading(unique,line));
        if (possibleBases.isEmpty() && output.category.isEmpty() && possibleNames.isEmpty()) return;
        Set<String> pool=new LinkedHashSet<>();
        if (!possibleBases.isEmpty()) for (String base:possibleBases)
            pool.addAll(uniquesByBase.getOrDefault(base,Collections.emptySet()));
        else if (!output.category.isEmpty()) pool.addAll(uniquesByCategory.getOrDefault(output.category,Collections.emptySet()));
        else pool.addAll(possibleNames);
        Set<String> observed=new HashSet<>();
        for (Affix a:output.affixes) if (!a.ref.isEmpty()) observed.add(a.ref);
        for (String entry:pool) {
            String[] identity=entry.split("\t",2);
            if (identity.length!=2 || identity[1].isEmpty()) continue;
            String ref=identity[0], base=identity[1];
            if (!possibleBases.isEmpty() && !possibleBases.contains(base)) continue;
            if (possibleBases.isEmpty() && !output.category.isEmpty() &&
                !output.category.equals(hints.categories.get(base))) continue;
            if (possibleBases.isEmpty() && output.category.isEmpty() && !possibleNames.contains(entry)) continue;
            List<EquipmentHints.Mod> mods=hints.signatures.getOrDefault(ref,Collections.emptyList());
            int matches=0;
            for (EquipmentHints.Mod mod:mods) if (observed.contains(mod.ref)) matches++;
            int score=(possibleBases.isEmpty()?2:8)+(possibleNames.contains(entry)?10:0)
                +(output.colorHint.equals("unique")?2:0)+matches*4;
            output.candidates.add(new Candidate(chinese.getOrDefault(ref,ref),chinese.getOrDefault(base,base),
                ref,base,score,matches,mods));
        }
        output.candidates.sort(Comparator.comparingInt((Candidate item)->item.score).reversed().thenComparing(item->item.ref));
        if (output.candidates.isEmpty()) return;
        Candidate best=output.candidates.get(0);
        if (!output.suggestedIdentity && !output.nameRef.isEmpty()) {
            for (Candidate candidate:output.candidates)
                if (candidate.ref.equals(output.nameRef)) {applyKnownMods(output,candidate);break;}
            return;
        }
        boolean leads=output.candidates.size()==1 || best.score>output.candidates.get(1).score;
        if (output.nameRef.isEmpty() && leads && best.matchedMods>=2) {
            output.name=best.name;output.base=best.base;output.nameRef=best.ref;output.baseRef=best.baseRef;
            output.suggestedIdentity=true;
            output.rarity="傳奇候選";
            output.score+=Math.min(18,best.score);
        }
    }

    boolean supportsRead(Result result,Affix affix,double value) {
        if (!result.corruption.equals("已腐化") && !affix.category.equals("implicit")
                && !affix.category.equals("crafted") && !affix.category.equals("fractured") && !affix.category.equals("enchant")) {
            for (EquipmentHints.Mod mod:hints.signatures.getOrDefault(result.nameRef,Collections.emptyList())) {
                if (mod.ref.equals(affix.ref) && mod.min!=null && value>=mod.min && value<=mod.max) return true;
            }
        }
        if (!affix.verifiedIdentity || affix.ids.size()!=1) return false;
        int level=result.itemLevel();
        for (AffixFilter.Band band:affix.bandsById.getOrDefault(affix.ids.iterator().next(),Collections.emptyList())) {
            if (level>=band.level && value>=band.min && value<=band.max) return true;
        }
        return false;
    }

    boolean excludesOrdinaryRoll(Result result,Affix affix,double value) {
        if (result.corruption.equals("已腐化") || (!affix.category.equals("待確認")
            && !affix.category.equals("implicit") && !affix.category.equals("explicit"))) return false;
        boolean known=false;
        for (EquipmentHints.Mod mod:hints.signatures.getOrDefault(result.nameRef,Collections.emptyList())) {
            if (!mod.ref.equals(affix.ref) || mod.min==null) continue;
            if (!affix.category.equals("待確認") && !affix.category.equals(mod.source)) continue;
            known=true;
            if (value>=mod.min && value<=mod.max) return false;
        }
        return known;
    }

    void useSignatureChoices(Result result) {
        if (result.nameRef.isEmpty()) return;
        List<EquipmentHints.Mod> signatures=hints.signatures.getOrDefault(result.nameRef,Collections.emptyList());
        for (int i=0;i<result.affixes.size();i++) {
            Affix affix=result.affixes.get(i);
            if (!affix.ref.isEmpty() || affix.observed.isEmpty()) continue;
            String observed=hanLabel(affix.original);
            if (observed.length()<6) continue;
            Set<String> matches=new HashSet<>();
            for (EquipmentHints.Mod mod:signatures) {
                String known=hanLabel(chineseStats.getOrDefault(mod.ref,mod.label));
                if (known.length()!=observed.length()) continue;
                int edits=0;
                for (int j=0;j<known.length();j++) if (known.charAt(j)!=observed.charAt(j)) edits++;
                if (edits<=2) matches.add(mod.ref);
            }
            if (matches.size()==1) {
                String ref=matches.iterator().next();
                result.affixes.set(i,new Affix(chineseStats.getOrDefault(ref,affix.original),affix.original,
                    ref,Collections.emptySet(),false));
            }
        }
    }

    private boolean inspectGem(List<String> lines,Result result) {
        Set<String> matches=new LinkedHashSet<>();
        for (String line:lines.subList(0,Math.min(3,lines.size()))) {
            Set<String> names=gems.get(key(line));
            if (names!=null) matches.addAll(names);
        }
        if (matches.size()!=1) return false;
        String level="",quality="";
        boolean gemMarker=false;
        for (String line:lines) {
            String normalized=key(line);
            if (normalized.matches("(?:level|等級|等级):[0-9]{1,2}")) level=normalized.substring(normalized.indexOf(':')+1);
            if (normalized.matches("(?:quality|品質|品质):[+]?\\d{1,3}%")) quality=normalized.substring(normalized.indexOf(':')+1);
            if (normalized.equals("support") || normalized.equals("辅助") || normalized.equals("輔助") ||
                    normalized.matches("(?:rarity|稀有度):(?:gem|寶石|宝石)")) gemMarker=true;
            if (normalized.matches("corrupted|已汙染|已污染|已腐化")) result.corruption="已腐化";
        }
        if (!gemMarker && level.isEmpty() && quality.isEmpty()) return false;
        result.nameRef=matches.iterator().next();
        result.name=hints.gemChinese.getOrDefault(result.nameRef,result.nameRef);
        result.rarity="技能寶石";
        result.level=level.isEmpty()?"未顯示":level;
        result.quality=quality.isEmpty()?"未顯示":quality;
        result.score=26;
        return true;
    }

    Result inspect(List<String> lines) {return inspect(lines,"");}

    Result inspect(List<String> lines,String colorHint) {
        Result output=new Result(lines);
        if (inspectGem(lines,output)) return output;
        Set<String> items=new LinkedHashSet<>(), legendary=new LinkedHashSet<>();
        boolean uniqueRarity=false;
        for (String raw:lines) {
            String line=raw.trim();
            String normalized=key(line);
            if (bases.containsKey(normalized) && !hints.isType(normalized)) items.addAll(bases.get(normalized));
            if (unique.containsKey(normalized)) legendary.addAll(unique.get(normalized));
            if (normalized.matches("(?:itemlevel|物品等級):[0-9]{1,3}")) output.level=line.substring(line.indexOf(':')>=0?line.indexOf(':')+1:line.indexOf('：')+1).trim();
            if (normalized.matches("(?:rarity|稀有度|稀有性):(?:unique|傳奇)")) uniqueRarity=true;
            if (normalized.matches("(?:rarity|稀有度|稀有性):(?:rare|稀有)")) output.rarity="稀有";
            if (normalized.matches("(?:rarity|稀有度|稀有性):(?:magic|魔法)")) output.rarity="魔法";
            if (normalized.matches("(?:rarity|稀有度|稀有性):(?:normal|普通)")) output.rarity="普通";
            if (normalized.matches("corrupted|已汙染|已污染|已腐化")) output.corruption="已腐化";
            if (bases.containsKey(normalized)||unique.containsKey(normalized)||normalized.length()<3||
                normalized.matches("(?:rarity|itemclass|itemlevel|稀有度|稀有性|物品等級|物品種類):.*")||
                normalized.matches("corrupted|已汙染|已污染|已腐化|[-_=]+")) continue;
            String kind="";
            Matcher marker=MARKER.matcher(line);
            String mod=line;
            if (marker.find()) {
                kind=marker.group(1).toLowerCase(Locale.ROOT);
                if (kind.equals("固定")) kind="implicit";
                if (kind.equals("顯性")) kind="explicit";
                if (kind.equals("工藝")) kind="crafted";
                if (kind.equals("破裂")) kind="fractured";
                if (kind.equals("附魔")) kind="enchant";
                mod=line.substring(0,marker.start());
            }
            Set<String> possibilities=stats.get(template(mod));
            if (possibilities==null) {
                String suggestion=suggestStat(line);
                output.affixes.add(new Affix(chineseStats.getOrDefault(suggestion,line),
                    line,suggestion,Collections.emptySet(),false));
                if (!suggestion.isEmpty()) output.score++;
                continue;
            }
            Set<String> refs=new HashSet<>(), ids=new LinkedHashSet<>();
            for(String possibility:possibilities) {
                String[] fields=possibility.split("\t",3);
                // Preserve fixed digits in the template. Only # can consume an OCR number.
                String[] parts=fields[2].replace("+#","#").split("#",-1);
                StringBuilder pattern=new StringBuilder();
                for (int i=0;i<parts.length;i++) {
                    if (i>0) pattern.append("[+\\-]?[0-9]+(?:\\.[0-9]+)?");
                    pattern.append(Pattern.quote(parts[i]));
                }
                if (!key(mod).matches(pattern.toString())) continue;
                for (String id:fields[1].split(",")) {
                    if (!kind.isEmpty() && !id.startsWith(kind+".")) continue;
                    refs.add(fields[0]);
                    ids.add(id);
                }
            }
            boolean verified=refs.size()==1;
            String ref=verified?refs.iterator().next():"";
            String translation=chineseStats.getOrDefault(ref,line);
            output.affixes.add(new Affix(translation,line,ref,ids,verified));
            if (verified) output.score+=3;
        }
        if (items.isEmpty() && (colorHint.equals("rare") || output.rarity.equals("稀有")) && lines.size()>1) {
            Set<String> heading=closeHeading(bases,lines.get(1));
            if (heading.size()==1) items.addAll(heading);
        }
        if (items.size()==1) {
            output.baseRef=items.iterator().next();
            output.base=chinese.getOrDefault(output.baseRef,output.baseRef);
            output.score+=12;
        }
        legendary.removeIf(value->output.baseRef.isEmpty()||!value.endsWith("\t"+output.baseRef));
        if (legendary.size()==1 && !output.rarity.equals("稀有") && !output.rarity.equals("魔法") && !output.rarity.equals("普通")) {
            output.nameRef=legendary.iterator().next().split("\t")[0];
            output.name=chinese.getOrDefault(output.nameRef,output.nameRef);
            output.rarity="傳奇";
            output.score+=18;
        } else if (uniqueRarity) output.rarity="傳奇（名稱待確認）";
        output.category=hints.category(lines);
        if (output.category.isEmpty()) output.category=hints.categories.getOrDefault(output.baseRef,"");
        output.colorHint=colorHint;
        proposeTitle(output,lines);
        rankCandidates(output,lines,uniqueRarity);
        if (output.rarity.equals("稀有") || output.rarity.equals("稀有候選")) {
            for (Affix affix:output.affixes) {
                hints.assessRare(output.category,output.level,affix);
                for (String id:affix.ids) {
                    List<int[]> bands=hints.rareBands.get(output.category+"\t"+id);
                    if (bands!=null && id.startsWith("explicit.")) affix.bandsById.put(id,AffixFilter.naturalBands(output.category,id,bands));
                }
            }
        }
        // The documented ordinary Cloak of Flame rolls are item-specific.
        // Do not infer a roll for other uniques, legacy variants or rare affixes.
        if (!output.suggestedIdentity && output.nameRef.equals("Cloak of Flame")) {
            for (Affix affix:output.affixes) {
                if (!affix.verifiedIdentity || affix.observed.size()!=1
                    || (!affix.category.equals("explicit") && !affix.category.equals("待確認"))) continue;
                int low,high;
                switch (affix.ref) {
                    case "+#% to Fire Resistance": low=50;high=75;break;
                    case "#% increased Ignite Duration on Enemies": low=40;high=75;break;
                    case "Reflects # Fire Damage to Melee Attackers": low=100;high=100;break;
                    case "#% of Physical Damage taken as Fire Damage": low=40;high=40;break;
                    default: continue;
                }
                double value=Double.parseDouble(affix.observed.get(0).replace('−','-'));
                boolean inRange=value==Math.rint(value) && value>=low && value<=high;
                affix.verifiedRoll=inRange && affix.category.equals("explicit");
                affix.outsideDocumentedRoll=!inRange;
                if (!inRange) output.score-=3;
            }
        }
        return output;
    }
}
