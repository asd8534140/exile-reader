package tw.poepocket.reader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.InflaterInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/** Verifies and inflates one official jewel at a time. No calculator data is downloaded on startup. */
final class TimelessPacks {
    interface Feed {InputStream open(String name) throws IOException;}
    private static final String ROOT="https://raw.githubusercontent.com/PathOfBuildingCommunity/PathOfBuilding/"
        +TimelessLut.REVISION+"/src/Data/TimelessJewelData/";

    private static final class Part {
        final String name,gitBlob;
        final long bytes;
        Part(JSONArray row) throws org.json.JSONException {
            name=row.getString(0); bytes=row.getLong(1); gitBlob=row.getString(2);
        }
    }

    static Path installed(Path cache,TimelessLut.Jewel jewel) {
        return cache.resolve(TimelessLut.REVISION).resolve(jewel.stem+".lut");
    }

    static Path installOfficial(Path privateCache,JSONObject catalog,TimelessLut.Index index,TimelessLut.Jewel jewel)
            throws IOException,org.json.JSONException {
        return install(privateCache,catalog,index,jewel,TimelessPacks::officialStream);
    }

    static Path install(Path privateCache,JSONObject catalog,TimelessLut.Index index,TimelessLut.Jewel jewel,Feed feed)
            throws IOException,org.json.JSONException {
        if (!TimelessLut.REVISION.equals(catalog.getString("revision"))) throw new IOException("Different data version");
        Path verified=installed(privateCache,jewel);
        long expected=index.size(jewel);
        if (Files.isRegularFile(verified) && Files.size(verified)==expected) return verified;
        JSONArray rows=catalog.getJSONObject("parts").getJSONArray(jewel.stem);
        if (rows.length()==0 || rows.length()>12) throw new IOException("Invalid part count");
        List<Part> parts=new ArrayList<>();
        for (int i=0;i<rows.length();i++) {
            Part part=new Part(rows.getJSONArray(i));
            String required=jewel.stem+".zip";
            if (!part.name.equals(rows.length()==1?required:required+".part"+i) ||
                part.bytes<1 || part.bytes>6_000_000 || !part.gitBlob.matches("[0-9a-f]{40}")) {
                throw new IOException("Invalid pack manifest");
            }
            parts.add(part);
        }
        Files.createDirectories(verified.getParent());
        List<Path> downloaded=new ArrayList<>();
        Path pending=Files.createTempFile(verified.getParent(),"timeless-",".tmp");
        try {
            for (Part part:parts) {
                Path local=Files.createTempFile(verified.getParent(),"timeless-part-",".tmp");
                downloaded.add(local);
                copyVerified(feed,part,local);
            }
            long bytes;
            // A lazy concatenation of verified split parts. At most one part is open at a time.
            try (InputStream compressed=new PartStream(downloaded);
                 InputStream inflated=new InflaterInputStream(compressed);
                 OutputStream out=Files.newOutputStream(pending)) {
                bytes=copy(inflated,out,expected,null);
            }
            if (bytes!=expected) throw new IOException("Unexpected lookup table length");
            Files.move(pending,verified,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            return verified;
        } finally {
            Files.deleteIfExists(pending);
            for (Path part:downloaded) Files.deleteIfExists(part);
        }
    }

    private static void copyVerified(Feed feed,Part part,Path file) throws IOException {
        MessageDigest digest;
        try {digest=MessageDigest.getInstance("SHA-1");}
        catch (NoSuchAlgorithmException missing) {throw new IOException(missing);}
        digest.update(("blob "+part.bytes+"\0").getBytes(StandardCharsets.US_ASCII));
        try (InputStream source=feed.open(part.name);OutputStream out=Files.newOutputStream(file)) {
            if (copy(source,out,part.bytes,digest)!=part.bytes) throw new IOException("Incomplete part");
        }
        StringBuilder actual=new StringBuilder();
        for (byte b:digest.digest()) {
            actual.append(Character.forDigit((b&255)>>4,16)).append(Character.forDigit(b&15,16));
        }
        if (!part.gitBlob.contentEquals(actual)) throw new IOException("Pack checksum mismatch");
    }

    private static long copy(InputStream input,OutputStream output,long max,MessageDigest digest) throws IOException {
        byte[] buffer=new byte[32768];
        long written=0;
        for (int count;(count=input.read(buffer))!=-1;) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
            written+=count;
            if (written>max) throw new IOException("Pack length exceeds manifest");
            if (digest!=null) digest.update(buffer,0,count);
            output.write(buffer,0,count);
        }
        return written;
    }

    private static InputStream officialStream(String name) throws IOException {
        HttpURLConnection conn=(HttpURLConnection)URI.create(ROOT+name).toURL().openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(7000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("User-Agent",AppraiserEngine.APP_AGENT);
        try {
            if (conn.getResponseCode()!=200) throw new IOException("Official data not available");
            InputStream body=conn.getInputStream();
            return new java.io.FilterInputStream(body) {
                @Override public void close() throws IOException {
                    try {super.close();} finally {conn.disconnect();}
                }
            };
        } catch (IOException failure) {conn.disconnect(); throw failure;}
    }

    private static final class PartStream extends InputStream {
        private final List<Path> paths;
        private InputStream source;
        private int next;
        PartStream(List<Path> paths) {this.paths=paths;}
        @Override public int read() throws IOException {
            byte[] b=new byte[1];
            return read(b,0,1)==-1?-1:b[0]&255;
        }
        @Override public int read(byte[] b,int offset,int length) throws IOException {
            if (length==0) return 0;
            while (true) {
                if (source==null) {
                    if (next==paths.size()) return -1;
                    source=Files.newInputStream(paths.get(next++));
                }
                int n=source.read(b,offset,length);
                if (n!=-1) return n;
                source.close();
                source=null;
            }
        }
        @Override public void close() throws IOException {if (source!=null) source.close();}
    }

    private TimelessPacks() {}
}
