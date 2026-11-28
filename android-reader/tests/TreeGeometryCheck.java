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
        System.out.println("OK");
    }
}
