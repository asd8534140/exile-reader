package tw.poepocket.reader;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PaddleEvidence {
    private static final Pattern VALUE=Pattern.compile("[+-]?\\d+(?:\\.\\d+)?%?");


    static ItemEvidence.Result inspect(ItemEvidence catalog,List<PaddleOcr.Line> rows,String color) {
        List<String> text=new ArrayList<>();
        Map<String,PaddleOcr.Line> evidence=new HashMap<>();
        for (PaddleOcr.Line row:rows) {
            text.add(row.text);
            evidence.put(row.text,row);
        }
        ItemEvidence.Result item=catalog.inspect(text,color);
        catalog.useSignatureChoices(item);
        for (ItemEvidence.Affix affix:item.affixes) {
            PaddleOcr.Line line=evidence.get(affix.original);
            if (line==null || affix.ref.isEmpty() || line.numericConfidence<(affix.verifiedIdentity?0.85f:0.90f)
                || affix.outsideDocumentedRoll || affix.rangeNote.startsWith("超出")) {
                affix.verifiedRoll=false;
                continue;
            }
            String normalized=java.text.Normalizer.normalize(affix.original,java.text.Normalizer.Form.NFKC)
                .replace('−','-').replaceAll("(?<=\\d)[–—](?=\\d)"," 至 ");
            Matcher values=VALUE.matcher(normalized);
            List<String> tokens=new ArrayList<>();
            while (values.find()) tokens.add(values.group());
            if (tokens.isEmpty()) continue;
            if (tokens.size()>1) {
                long arity=affix.ref.chars().filter(ch->ch=='#').count();
                if (affix.verifiedIdentity && arity==tokens.size() && !normalized.matches(".*%[0-9].*"))
                    affix.localNumber=String.join("、",tokens);
                continue;
            }
            String value=tokens.get(0);
            if (affix.ref.contains("%")!=value.endsWith("%")) continue;
            if (!affix.verifiedIdentity && item.nameRef.isEmpty() && item.baseRef.isEmpty()) continue;
            if (affix.ref.startsWith("+#") && !(value.startsWith("+")||value.startsWith("-"))) continue;
            try {
                double number=Double.parseDouble(value.replace("%",""));
                if (!Double.isFinite(number)) continue;
                if (catalog.excludesOrdinaryRoll(item,affix,number)) {
                    affix.outsideDocumentedRoll=true;
                    affix.verifiedRoll=false;
                    continue;
                }
                affix.rangeSupported=catalog.supportsRead(item,affix,number);
                if (affix.rangeSupported) affix.supportedUnique=item.nameRef;
            } catch (NumberFormatException invalid) {continue;}
            affix.localNumber=value;
            // Numeric confidence is OCR evidence only. A fuzzy affix or ambiguous source cannot verify a roll.
            if (!affix.verifiedIdentity || item.suggestedIdentity) affix.verifiedRoll=false;
        }
        return item;
    }

    static boolean usable(ItemEvidence.Result item) {
        return item.rarity.equals("技能寶石") || (!item.nameRef.isEmpty() && !item.baseRef.isEmpty()) ||
            (!item.baseRef.isEmpty() && item.affixes.stream().anyMatch(a->a.verifiedIdentity)) ||
            item.affixes.stream().filter(a->a.verifiedIdentity).count()>=2;
    }
}
