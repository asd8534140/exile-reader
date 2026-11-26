package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;

/** Orange-maid atlas: manifest vs. files, page bounds, timing sums, loop / once / hold timeline. */
public final class SpriteManifestCheck {
    private static int failures;
    private static void check(boolean ok,String what) {if (!ok) {failures++;System.out.println("FAIL "+what);}}

    public static void main(String[] args) throws Exception {
        Path dir=Path.of(args[0]);
        SpriteManifest m=SpriteManifest.parse(new String(Files.readAllBytes(dir.resolve("manifest.json")),java.nio.charset.StandardCharsets.UTF_8));
        check(m.tile==192 && m.anchorX==96 && m.anchorY==180,"tile 192, anchor 96,180");
        check(m.actions.size()==29,"29 actions: "+m.actions.size());
        for (String id:new String[]{"idle","think","happy","drag","land","error","wave","reading","sleep","sleep_enter","wake","tea","look_around","yawn","stretch"})
            check(m.actions.containsKey(id),"has "+id);
        long pageBytes=0;
        java.util.Set<String> files=new java.util.HashSet<>();
        for (SpriteManifest.Action a:m.actions.values()) {
            long sum=0;
            for (SpriteManifest.Frame f:a.frames) {
                sum+=f.ms;
                check(f.page>=0 && f.page<a.pages.size(),a.id+" page index");
                check(f.w==192 && f.h==192 && f.x>=0 && f.y>=0 && f.x+f.w<=1152 && f.y+f.h<=768,a.id+" rect in page");
            }
            check(sum==a.totalMs,a.id+" total");
            for (String p:a.pages) {
                check(Files.isRegularFile(dir.resolve(p)),a.id+" file "+p);
                files.add(p);
            }
            // timeline
            int last=a.frames.size()-1;
            check(SpriteManifest.frameAt(a,0)==0,a.id+" starts on frame 0");
            if (a.mode.equals("loop")) check(SpriteManifest.frameAt(a,a.totalMs)==0 && SpriteManifest.frameAt(a,a.totalMs*5+1)==SpriteManifest.frameAt(a,1),a.id+" loops");
            else if (a.mode.equals("once")) check(SpriteManifest.frameAt(a,a.totalMs)==-1 && SpriteManifest.frameAt(a,a.totalMs-1)==last,a.id+" ends");
            else check(SpriteManifest.frameAt(a,a.totalMs*9)==last && SpriteManifest.untilNext(a,a.totalMs*9)==Long.MAX_VALUE,a.id+" holds last frame");
        }
        for (String f:files) pageBytes=Math.max(pageBytes,Files.size(dir.resolve(f)));
        // worst case decoded memory: current page + next page, ARGB_8888 1152×768
        long decoded=2L*1152*768*4;
        check(decoded<8L*1024*1024,"two decoded pages under 8 MiB: "+decoded);
        long total=0;
        try (java.util.stream.Stream<Path> s=Files.list(dir)) {for (Path p:(Iterable<Path>)s::iterator) if (p.toString().endsWith(".webp")) total+=Files.size(p);}
        check(total<6L*1024*1024,"atlas files under 6 MiB: "+total);
        SpriteManifest.Action idle=m.actions.get("idle");
        check(SpriteManifest.untilNext(idle,0)==idle.frames.get(0).ms,"untilNext at 0");
        SpriteManifest.Action jelly=m.actions.get("jelly_bounce");
        check(jelly!=null && SpriteManifest.prefixDuration(jelly,13)==1083
            && SpriteManifest.frameAt(jelly,1082)==12,"single tap includes the first complete jump and landing");
        check(!m.actions.containsKey("walk") && !m.actions.containsKey("run"),"no walking or running assets");
        if (failures>0) {System.out.println(failures+" failure(s)");System.exit(1);}
        System.out.println("SpriteManifestCheck OK: "+m.actions.size()+" actions, "+files.size()+" pages, "+(total/1024)+" KiB");
    }
}
