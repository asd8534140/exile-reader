package tw.poepocket.reader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.json.JSONObject;

final class TimelessLutCheck {
    private static void check(boolean ok,String msg) {if(!ok) throw new AssertionError(msg);}
    public static void main(String[] args) throws Exception {
        JSONObject catalog=new JSONObject(Files.readString(Path.of(args[0])));
        TimelessLut.Index index=new TimelessLut.Index(catalog);
        check(index.size(TimelessLut.Jewel.MILITANT_FAITH)==3632454,"official fixed table shape");
        check(index.size(TimelessLut.Jewel.GLORIOUS_VANITY)==51651890,"official variable table shape");
        check(TimelessLut.Jewel.ELEGANT_HUBRIS.index(2040)==2,"Elegant Hubris step");
        try {
            TimelessLut.Jewel.ELEGANT_HUBRIS.index(2041);
            throw new AssertionError("invalid seed accepted");
        } catch (IllegalArgumentException expected) {}
        if (args.length>1) {
            TimelessLut.Jewel type=TimelessLut.Jewel.MILITANT_FAITH;
            Path folder=Files.createTempDirectory("exile-timeless-");
            try {
                try {
                    TimelessPacks.install(folder,catalog,index,type,name->new ByteArrayInputStream(new byte[]{0,1,2}));
                    throw new AssertionError("truncated official data accepted");
                } catch (IOException rejected) {check(!Files.exists(TimelessPacks.installed(folder,type)),"no partial data published");}
                Path verified=TimelessPacks.install(folder,catalog,index,type,name->Files.newInputStream(Path.of(args[1])));
                try (TimelessLut lut=new TimelessLut(verified,index,type)) {
                    Map<Integer,int[]> found=lut.inspect(2001,new int[]{6,529,65502});
                    check(found.get(6)[0]==437&&found.get(529)[0]==93&&found.get(65502)[0]==93,"official forward lookup");
                    check(lut.find(new int[]{6},new int[]{437},1,250).stream().anyMatch(hit->hit.seed==2001),
                        "seed appears in reverse results");
                    check(lut.find(new int[]{6},new int[]{65_000},1,1).isEmpty(),"impossible effect");
                }
                check(TimelessPacks.install(folder,catalog,index,type,name->{throw new IOException("offline");}).equals(verified),
                    "cached query requires no network");
            } finally {
                Files.deleteIfExists(TimelessPacks.installed(folder,type));
                Files.deleteIfExists(folder.resolve(TimelessLut.REVISION));
                Files.deleteIfExists(folder);
            }
        }
        System.out.println("PASS: Timeless index, pack verification, seed steps and local forward/reverse lookup");
    }
}
