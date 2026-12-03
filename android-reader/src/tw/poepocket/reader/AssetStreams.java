package tw.poepocket.reader;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

/**
 * Gradle's asset merge (AGP MergedAssetWriter) un-gzips every assets/*.gz file and drops the
 * ".gz" from its name, while the SDK-less aapt build keeps it. Open such assets by their source
 * name and read them through {@link #text} so both kinds of APK work.
 */
final class AssetStreams {
    private AssetStreams() {}

    /** assets/name, or the same file without ".gz" (as Gradle packs it). */
    static InputStream open(android.content.res.AssetManager assets,String name) throws IOException {
        try {
            return assets.open(name);
        } catch (java.io.FileNotFoundException missing) {
            if (!name.endsWith(".gz")) throw missing;
            try {return assets.open(name.substring(0,name.length()-3));}
            catch (java.io.FileNotFoundException alsoMissing) {throw missing;}
        }
    }

    /** The stream's text bytes: gunzipped when it starts with the gzip magic, as-is otherwise. */
    static InputStream text(InputStream source) throws IOException {
        BufferedInputStream in=source instanceof BufferedInputStream?(BufferedInputStream)source:new BufferedInputStream(source,65536);
        in.mark(2);
        int a=in.read(),b=in.read();
        in.reset();
        return a==0x1f && b==0x8b?new GZIPInputStream(in,65536):in;
    }
}
