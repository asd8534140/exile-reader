package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/**
 * Where the passives of a cluster jewel land and how many points each costs.
 * Port of Path of Building PassiveSpec:BuildSubgraph + itemLib.getClusterJewelNotableIndices
 * (dev branch, 2026-11-25): sockets first, notables sorted by notableSortOrder into the sorted
 * notable slots, small passives fill the rest; nodes link in template-index order, entrance = index 0,
 * Medium and Large close the ring, Small is a line.
 */
final class ClusterLayout {
    enum Kind {SMALL, NOTABLE, SOCKET}

    static final class Node {
        final int index;
        final Kind kind;
        final ClusterEnchants.Notable notable;
        /** Points from the parent socket, entrance included. */
        int cost;
        Node(int index,Kind kind,ClusterEnchants.Notable notable) {this.index=index;this.kind=kind;this.notable=notable;}
    }

    final String size;
    final int passives, sockets;
    /** Ring order (template index ascending); position 0 is the entrance. */
    final List<Node> ring=new ArrayList<>();
    final boolean closed;

    static int minPassives(String size) {return size.equals("Large")?8:size.equals("Medium")?4:2;}
    static int maxPassives(String size) {return size.equals("Large")?12:size.equals("Medium")?6:3;}
    static int defaultSockets(String size) {return size.equals("Large")?2:size.equals("Medium")?1:0;}

    private static int[] small(String size) {
        switch (size) {
            case "Large": return new int[]{0,4,6,8,10,2,7,5,9,3,11,1};
            case "Medium": return new int[]{0,6,8,4,10,2};
            default: return new int[]{0,4,2};
        }
    }
    private static int[] notableSlots(String size) {
        switch (size) {
            case "Large": return new int[]{6,4,8,10,2};
            case "Medium": return new int[]{6,10,2,0};
            default: return new int[]{4};
        }
    }
    private static int[] socketSlots(String size) {
        switch (size) {
            case "Large": return new int[]{4,8,6};
            case "Medium": return new int[]{6};
            default: return new int[]{4};
        }
    }

    /** Most notables that fit with this many passives and sockets. */
    static int maxNotables(String size,int passives,int sockets) {
        int game=size.equals("Large")?3:size.equals("Medium")?2:1; // most notables a jewel can roll
        return Math.max(0,Math.min(game,Math.min(passives-sockets,notableIndices(size,passives,sockets,99).size())));
    }

    static List<Integer> notableIndices(String size,int nodeCount,int socketCount,int notableCount) {
        java.util.Set<Integer> socketAt=new java.util.HashSet<>();
        if (size.equals("Large") && socketCount==1) socketAt.add(6);
        else {
            int[] slots=socketSlots(size);
            for (int i=0;i<socketCount && i<slots.length;i++) socketAt.add(slots[i]);
        }
        List<Integer> out=new ArrayList<>();
        for (int nodeIndex:notableSlots(size)) {
            if (out.size()==notableCount) break;
            if (size.equals("Medium")) {
                if (socketCount==0 && notableCount==2) {
                    if (nodeIndex==6) nodeIndex=4; else if (nodeIndex==10) nodeIndex=8;
                } else if (nodeCount==4) {
                    if (nodeIndex==10) nodeIndex=9; else if (nodeIndex==2) nodeIndex=3;
                }
            }
            if (!socketAt.contains(nodeIndex)) out.add(nodeIndex);
        }
        Collections.sort(out);
        return out;
    }

    ClusterLayout(String size,int passives,int sockets,List<ClusterEnchants.Notable> chosen) {
        this.size=size;this.passives=passives;this.sockets=sockets;
        closed=!size.equals("Small");
        TreeMap<Integer,Node> at=new TreeMap<>();
        // 1. sockets
        if (size.equals("Large") && sockets==1) at.put(6,new Node(6,Kind.SOCKET,null));
        else {
            int[] slots=socketSlots(size);
            for (int i=0;i<sockets && i<slots.length;i++) at.put(slots[i],new Node(slots[i],Kind.SOCKET,null));
        }
        // 2. notables: sorted by the game's notable sort order into the ascending notable slots
        List<ClusterEnchants.Notable> sorted=new ArrayList<>(chosen);
        sorted.sort(Comparator.comparingInt(n->n.sortOrder));
        List<Integer> slots=notableIndices(size,passives,sockets,sorted.size());
        for (int i=0;i<sorted.size() && i<slots.size();i++) at.put(slots.get(i),new Node(slots.get(i),Kind.NOTABLE,sorted.get(i)));
        // 3. small passives
        int smallCount=passives-sockets-Math.min(sorted.size(),slots.size());
        int added=0;
        for (int nodeIndex:small(size)) {
            if (added==smallCount) break;
            if (size.equals("Medium")) {
                if (passives==5 && nodeIndex==4) nodeIndex=3;
                else if (passives==4) {
                    if (nodeIndex==8) nodeIndex=9; else if (nodeIndex==4) nodeIndex=3;
                }
            }
            if (!at.containsKey(nodeIndex)) {at.put(nodeIndex,new Node(nodeIndex,Kind.SMALL,null));added++;}
        }
        ring.addAll(at.values());
        for (int p=0;p<ring.size();p++) ring.get(p).cost=distance(p)+1;
    }

    private int distance(int position) {
        return closed?Math.min(position,ring.size()-position):position;
    }

    /** Fewest points that reach every given node (entrance included; the ring may be walked both ways). */
    int costFor(List<Node> targets) {
        if (targets.isEmpty()) return 0;
        int n=ring.size(), best=Integer.MAX_VALUE;
        if (!closed) {
            int far=0;
            for (Node t:targets) far=Math.max(far,ring.indexOf(t));
            return far+1;
        }
        for (int a=0;a<n;a++) { // walk a steps one way, then as far as needed the other way
            int b=0;
            for (Node t:targets) {
                int p=ring.indexOf(t);
                if (p<=a) continue;
                b=Math.max(b,n-p);
            }
            best=Math.min(best,Math.min(n,a+b+1));
        }
        return best;
    }

    List<Node> of(Kind kind) {
        List<Node> out=new ArrayList<>();
        for (Node node:ring) if (node.kind==kind) out.add(node);
        return out;
    }

    /** Notables + the nearest socket (the usual "core + jewel socket" goal). */
    int costNotablesAndOneSocket() {
        List<Node> sockets=of(Kind.SOCKET);
        List<Node> base=of(Kind.NOTABLE);
        if (sockets.isEmpty()) return costFor(base);
        int best=Integer.MAX_VALUE;
        for (Node socket:sockets) {
            List<Node> t=new ArrayList<>(base);
            t.add(socket);
            best=Math.min(best,costFor(t));
        }
        return best;
    }
}
