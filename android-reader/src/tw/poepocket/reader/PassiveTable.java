package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Names for the passive nodes a PoB tree version (Spec) has allocated: keystones, notables and
 * ascendancy notables, from assets/itemdb/passives.tsv (tools/build_passives.py: Path of Building
 * TreeData 3_30, MIT, with 台服 names). Small passives are only counted.
 */
final class PassiveTable {
    static final class Node {
        final int id;
        final char type;             // N notable, K keystone, A ascendancy notable, a small ascendancy, S ascendancy start, C class start
        final String english, zh, ascendancy;
        Node(int id,char type,String english,String zh,String ascendancy) {
            this.id=id;this.type=type;this.english=english;this.zh=zh;this.ascendancy=ascendancy;
        }
        String shown() {return zh.isEmpty()?english.trim():zh;}
    }

    static final class View {
        String ascendancy="";
        int points;
        final List<Node> keystones=new ArrayList<>(), notables=new ArrayList<>(), ascendancyNotables=new ArrayList<>();
        final List<Node> ascendancyPassives=new ArrayList<>();
        final List<Node> added=new ArrayList<>();      // named nodes not in the previous version
        int addedSmall;                                 // other nodes added
    }

    final Map<Integer,Node> nodes=new HashMap<>();

    static PassiveTable load(java.io.InputStream tsv) throws java.io.IOException {
        PassiveTable table=new PassiveTable();
        try (java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(tsv,java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line;(line=in.readLine())!=null;) {
                if (line.startsWith("#")) continue;
                String[] c=line.split("\t",-1);
                if (c.length<5) continue;
                try {
                    int id=Integer.parseInt(c[0]);
                    table.nodes.put(id,new Node(id,c[1].charAt(0),c[2],c[3],c[4]));
                } catch (NumberFormatException ignored) {}
            }
        }
        return table;
    }

    View view(PobCode.Spec spec,PobCode.Spec previous) {
        View view=new View();
        Set<Integer> before=previous==null?null:allocated(previous);
        for (int id:allocated(spec)) {
            Node node=nodes.get(id);
            boolean isNew=before!=null && !before.contains(id);
            if (node==null) {
                view.points++;
                if (isNew) view.addedSmall++;
                continue;
            }
            if (node.type=='S') {view.ascendancy=node.ascendancy;continue;}   // free start node
            if (node.type=='C') continue;                                      // class start
            if (node.type=='a' || node.type=='A') {
                view.ascendancyPassives.add(node);
                if (view.ascendancy.isEmpty()) view.ascendancy=node.ascendancy;
            }
            if (node.type=='a') continue;
            if (node.type=='A') {
                view.ascendancyNotables.add(node);
                if (view.ascendancy.isEmpty()) view.ascendancy=node.ascendancy;
            } else {
                view.points++;
                if (node.type=='K') view.keystones.add(node); else view.notables.add(node);
            }
            if (isNew) view.added.add(node);
        }
        return view;
    }

    static Set<Integer> allocated(PobCode.Spec spec) {
        Set<Integer> ids=new LinkedHashSet<>(spec.nodes);
        ids.addAll(spec.masteries.keySet());
        return ids;
    }
}
