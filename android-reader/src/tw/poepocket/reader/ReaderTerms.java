package tw.poepocket.reader;

import java.util.Arrays;
import java.util.List;

final class ReaderTerms {
    static final int AUTO=0, DATA=1, AI=2;
    static final String[] MODES={"自動搜尋","只查資料","詢問 AI"};

    private ReaderTerms() {}

    static String foldHan(String text) {
        if (text.isEmpty()) return text;
        try {
            if (android.os.Build.VERSION.SDK_INT>=29) return Han.FOLDER.get().transliterate(text);
        } catch (LinkageError ignored) {}
        return text;
    }

    private static final class Han {
        static final ThreadLocal<android.icu.text.Transliterator> FOLDER=ThreadLocal.withInitial(
            ()->android.icu.text.Transliterator.getInstance("Traditional-Simplified"));
    }

    static boolean close(String name,String query) {
        int size=name.length(), count=query.length();
        if (count<3 || count>36 || Math.abs(size-count)>1) return false;
        int i=0;
        while (i<Math.min(size,count) && name.charAt(i)==query.charAt(i)) i++;
        if (i==Math.min(size,count)) return true;
        if (size==count) {
            if (name.regionMatches(i+1,query,i+1,count-i-1)) return true;
            return i+1<count && name.charAt(i)==query.charAt(i+1)
                && name.charAt(i+1)==query.charAt(i) && name.regionMatches(i+2,query,i+2,count-i-2);
        }
        return size>count ? name.regionMatches(i+1,query,i,count-i) : query.regionMatches(i+1,name,i,size-i);
    }

    static boolean exact(Poedb.Entry entry,String normalized) {
        return normalized.equals(entry.searchableName) || normalized.equals(entry.searchableSlug)
            || Arrays.asList(entry.exactTags).contains(normalized);
    }

    static boolean priceQuestion(String query) {
        return query.matches("(?is).*(查價|查价|物價|物价|多少錢|多少钱|值多少|報價|报价|售價|售价|market price|price check|how much (?:does|is)|多少[cCdD神混]|幾[顆枚]?(?:混沌|神聖)).*");
    }

    static boolean needsAnalysis(String query) {
        return query.matches("(?is).*(怎麼配|怎么配|怎麼選|怎么选|怎麼做|怎么做|怎麼農|怎么农|比較|比较|差在哪|差異|差异|哪個好|哪个好|哪個強|哪个强|值得|適合|适合|划算|配裝|配装|提升|最佳|為什麼|为什么|怎麼點|怎么点|如何搭配|推薦|推荐|compare|should i|which is better|how to farm|how to craft).*");
    }

    static boolean needsCurrentSource(String query) {
        return query.matches("(?is).*(這季|这季|這版|这版|本季|當季|当季|改版|改動|改动|新版|上版|最新|目前|現在|现在|版本|掉落|在哪掉|哪裡掉|哪里掉|哪張圖|哪张图|這週|这周|3\\.[0-9]{2}|current|latest|patch|drop).*");
    }

    static boolean shouldAsk(int mode,boolean enabled,String query,List<Poedb.Entry> local,
                             List<Poedb.Entry> found,boolean limited) {
        if (!enabled || mode==DATA || priceQuestion(query)) return false;
        if (mode==AI || needsAnalysis(query) || needsCurrentSource(query)) return true;
        return !limited && local.isEmpty() && found.isEmpty();
    }
}
