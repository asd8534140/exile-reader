package tw.poepocket.reader;

import java.io.FileInputStream;

/** assets/itemdb/tree-geometry.tsv.gz must exist, gunzip, parse, and hold a real tree (nodes and links). Args: path to the file. */
public final class TreeGeometryCheck {
    public static void main(String[] args) throws Exception {
        TreeMapView.Geometry g;
        try (FileInputStream in=new FileInputStream(args[0])) {g=TreeMapView.Geometry.load(in);}
        int links=0,named=0;
        for (int[] l:g.links) links+=l.length;
        for (char t:g.type) if (t=='N'||t=='K') named++;
        System.out.println("tree-geometry: "+g.ids.length+" nodes, "+links+" links, "+named+" notable/keystone");
        if (g.ids.length<2000 || links<2000 || named<400) {System.out.println("FAILED: tree geometry too small");System.exit(1);}
        // PoB positions: every node sits on its orbit (radius 0/82/162/335/493/662/846) around its group centre; orbits of 16 and
        // 40 nodes use PoB's uneven angles (builder). No link goes to a mastery (PoB draws none).
        int[] radii={0,82,162,335,493,662,846};
        int badOrbit=0, toMastery=0, arcs=0;
        for (int i=0;i<g.ids.length;i++) {
            if (g.group[i]<0) {System.out.println("FAILED: node "+g.ids[i]+" has no group");System.exit(1);}
            double r=Math.hypot(g.x[i]-g.gx[i],g.y[i]-g.gy[i]);
            if (Math.abs(r-radii[g.orbit[i]])>1.5) badOrbit++;
            for (int j:g.links[i]) {
                if (g.type[i]=='M' || g.type[j]=='M') toMastery++;
                if (g.group[i]==g.group[j] && g.orbit[i]==g.orbit[j] && g.orbit[i]>0) arcs++;
            }
        }
        if (badOrbit>0 || toMastery>0) {System.out.println("FAILED: "+badOrbit+" nodes off their orbit, "+toMastery+" links to masteries");System.exit(1);}
        // node 6 (orbit 2, 16 nodes, index 4) is at 90°: straight right of its group centre, not at 4/16 of a turn by even spacing
        Integer six=g.index.get(6);
        if (six==null || Math.abs(g.x[six]-(g.gx[six]+162))>1 || Math.abs(g.y[six]-g.gy[six])>1) {System.out.println("FAILED: node 6 position");System.exit(1);}
        System.out.println("  ok  every node on its orbit, no mastery links, "+arcs+" same-orbit links drawn as arcs");
        // jewel radius (PoB Data.lua 3_16 table, tree units)
        JewelRadius large=JewelRadius.of("Rarity: UNIQUE\nLethal Pride\nTimeless Jewel\nRadius: Large\n",  "3_30");
        JewelRadius hope=JewelRadius.of("Rarity: UNIQUE\nThread of Hope\nCrimson Jewel\nRadius: Variable\nOnly affects Passives in Medium Ring\n","3_30");
        JewelRadius escape=JewelRadius.of("Rarity: UNIQUE\nImpossible Escape\nViridian Jewel\nRadius: Small\nPassives in Radius of Eldritch Battery can be Allocated without being connected to your tree\n","3_30");
        JewelRadius plain=JewelRadius.of("Rarity: RARE\nGhoul Glimmer\nCobalt Jewel\n+12 to maximum Life\n","3_30");
        JewelRadius old=JewelRadius.of("Rarity: UNIQUE\nX\nY\nRadius: Large\n","3_15");
        if (large==null || large.inner!=0 || large.outer!=1800) {System.out.println("FAILED: Large radius");System.exit(1);}
        if (hope==null || hope.inner!=1320 || hope.outer!=1680) {System.out.println("FAILED: Thread of Hope medium ring");System.exit(1);}
        if (escape==null || escape.outer!=960 || !"Eldritch Battery".equals(escape.keystone)) {System.out.println("FAILED: Impossible Escape");System.exit(1);}
        if (plain!=null) {System.out.println("FAILED: a jewel without Radius has no ring");System.exit(1);}
        if (old==null || old.outer!=1500) {System.out.println("FAILED: 3.15 table");System.exit(1);}
        System.out.println("  ok  jewel radius: large 1800, Thread of Hope medium ring 1320–1680, Impossible Escape on its keystone, plain jewel none");
        System.out.println("OK");
    }
}
