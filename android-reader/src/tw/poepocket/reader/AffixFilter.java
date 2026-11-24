package tw.poepocket.reader;

import java.util.*;

/** Local draft for later query composition. A range never changes the item's observed value. */
final class AffixFilter {
    final String ref,label,source;
    final Set<String> tradeIds;
    String selectedTradeId="";
    final List<ItemReadout.Range> values=new ArrayList<>();
    final List<Band> bands;
    boolean enabled;
    boolean edited;
    private static final Set<String> IMPORTANT=new HashSet<>(Arrays.asList(
        "explicit.stat_3962278098","explicit.stat_2891184298"));

    static final class Band {
        final int tier,min,max,level;
        Band(int tier,int min,int max,int level) {this.tier=tier;this.min=min;this.max=max;this.level=level;}
        String label() {return (tier==0?"合法範圍":"T"+tier)+"（"+min+"～"+max+"）";}
    }

    AffixFilter(String ref,String label,String source,Set<String> ids,List<String> observations,List<Band> bands) {
        this.ref=ref;this.label=label;this.source=source;
        this.tradeIds=Collections.unmodifiableSet(new LinkedHashSet<>(ids));
        this.bands=new ArrayList<>(bands);
        if (tradeIds.size()==1) selectedTradeId=tradeIds.iterator().next();
        for (String observed:observations) values.add(new ItemReadout.Range(observed));
        if (values.isEmpty()) values.add(new ItemReadout.Range(""));
    }

    void defaults(String original, int level) {
        if (edited||values.size()!=1||tradeIds.size()!=1||!IMPORTANT.contains(tradeIds.iterator().next())) return;
        List<Band> matches=matching(original,level);
        if (matches.size()!=1 || matches.get(0).tier<1 || matches.get(0).tier>2) return;
        for (Band band:bands) if (band.tier==2) {
            enabled=true;
            values.get(0).min=Integer.toString(band.min);
            break;
        }
    }

    List<Band> matching(String original,int level) {
        List<Band> found=new ArrayList<>();
        if (original.isEmpty() || level<1) return found;
        double value;
        try {value=Double.parseDouble(original.replace("%","").replace('−','-'));}
        catch (NumberFormatException ignored) {return found;}
        for (Band band:bands) if (band.tier>0 && level>=band.level && value>=band.min && value<=band.max) found.add(band);
        return found;
    }

    void selectSource(String id,List<Band> sourceBands) {
        if (!tradeIds.contains(id)) return;
        if (!id.equals(selectedTradeId)) for (ItemReadout.Range value:values) {value.min="";value.max="";}
        selectedTradeId=id;
        bands.clear();
        bands.addAll(sourceBands);
        edited=true;
    }

    void select(Band band) {
        if (values.size()!=1) return;
        values.get(0).min=Integer.toString(band.min);
        values.get(0).max=Integer.toString(band.max);
        edited=true;
        enabled=true;
    }

    static List<Band> naturalBands(String category,String id,List<int[]> raw) {
        // Rank only complete, reviewed natural staff groups. Partial data has ranges but no inferred tier.
        int expected=!category.equals("Staff")?0:id.equals("explicit.stat_3962278098")?8:
            id.equals("explicit.stat_2891184298")?7:0;
        List<int[]> rows=new ArrayList<>(raw);
        rows.sort(Comparator.comparingInt((int[] row)->row[0]).reversed().thenComparingInt(row->row[1]));
        boolean ordered=expected>0 && rows.size()==expected;
        for (int i=1;i<rows.size();i++) {
            int[] strong=rows.get(i-1),weak=rows.get(i);
            if (strong[0]<=weak[0] || strong[1]<=weak[2]) ordered=false;
        }
        List<Band> out=new ArrayList<>();
        for (int i=0;i<rows.size();i++) {
            int[] row=rows.get(i);
            out.add(new Band(ordered?i+1:0,row[1],row[2],row[0]));
        }
        return out;
    }
}
