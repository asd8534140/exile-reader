package tw.poepocket.reader;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Worker's local diagnostics. The public event surface accepts only allowlisted enums and counters. */
final class DiagnosticLog {
    enum Category {OCR, TRADE, POB, SEMANTIC, AI, ASSET}
    enum Status {OK, FAILED, UNAVAILABLE, CANCELLED}
    /** Added at the end only (older files stay readable; an older app skips names it does not know). */
    enum Code {NONE, TIMEOUT, NETWORK, INVALID_DATA, MISSING_DATA, UNSUPPORTED, IO, UNKNOWN, RATE_LIMITED, REFUSED, QUERY_REJECTED}

    static final int CAPACITY=128;
    private static final long MAX_DURATION_MS=24*60*60*1000L;
    private static final int MAX_COUNT=1_000_000;
    private static final int MAX_BYTES=16_384;
    private static final String HEADER="category,status,elapsed_ms,error_code,count";
    private static final String FILE="diagnostics-v1.csv";

    static final class Event {
        final Category category;
        final Status status;
        final long elapsedMs;
        final Code code;
        final int count;
        private Event(Category category, Status status, long elapsedMs, Code code, int count) {
            if (category==null || status==null || code==null) throw new IllegalArgumentException("Missing diagnostic enum");
            if (elapsedMs<0 || elapsedMs>MAX_DURATION_MS || count<0 || count>MAX_COUNT) {
                throw new IllegalArgumentException("Diagnostic counter out of range");
            }
            if (status==Status.OK && code!=Code.NONE) throw new IllegalArgumentException("Success cannot report an error");
            this.category=category;
            this.status=status;
            this.elapsedMs=elapsedMs;
            this.code=code;
            this.count=count;
        }
        String csv() {return category+","+status+","+elapsedMs+","+code+","+count;}
    }

    private final Path file;
    private ArrayDeque<Event> events;

    /** App passes a private directory and shares this instance in one process. Use off the UI thread. */
    DiagnosticLog(Path privateDirectory) throws IOException {
        Files.createDirectories(privateDirectory);
        file=privateDirectory.resolve(FILE);
        events=load(file);
    }

    synchronized void record(Category category,Status status,long elapsedMs,Code code,int count) throws IOException {
        Event event=new Event(category,status,elapsedMs,code,count);
        ArrayDeque<Event> next=new ArrayDeque<>(events);
        if (next.size()==CAPACITY) next.removeFirst();
        next.addLast(event);
        replace(next);
    }

    synchronized List<Event> preview() {
        return Collections.unmodifiableList(new ArrayList<>(events));
    }

    /** Only call for an explicit user export. The caller opens and closes the destination. */
    void exportTo(OutputStream destination) throws IOException {
        destination.write(csv(preview()).getBytes(StandardCharsets.UTF_8));
    }

    synchronized void clear() throws IOException {
        replace(new ArrayDeque<>());
    }

    private void replace(ArrayDeque<Event> next) throws IOException {
        Path temporary=Files.createTempFile(file.getParent(),"diagnostics-", ".tmp");
        try {
            Files.write(temporary,csv(next).getBytes(StandardCharsets.UTF_8));
            Files.move(temporary,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            events=next;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static ArrayDeque<Event> load(Path file) throws IOException {
        ArrayDeque<Event> found=new ArrayDeque<>();
        if (!Files.exists(file) || Files.size(file)>MAX_BYTES) return found;
        List<String> lines;
        try {lines=Files.readAllLines(file,StandardCharsets.UTF_8);}
        catch (java.nio.charset.CharacterCodingException invalid) {return found;}
        if (lines.isEmpty() || !HEADER.equals(lines.get(0))) return found;
        for (int i=Math.max(1,lines.size()-CAPACITY);i<lines.size();i++) {
            String[] cells=lines.get(i).split(",",-1);
            if (cells.length!=5) continue;
            try {
                found.addLast(new Event(Category.valueOf(cells[0]),Status.valueOf(cells[1]),
                    Long.parseLong(cells[2]),Code.valueOf(cells[3]),Integer.parseInt(cells[4])));
            } catch (IllegalArgumentException invalid) {
                // Ignore invalid older or damaged records. Never surface unvalidated file contents.
            }
        }
        return found;
    }

    private static String csv(Iterable<Event> entries) {
        StringBuilder text=new StringBuilder(HEADER).append('\n');
        for (Event event : entries) text.append(event.csv()).append('\n');
        return text.toString();
    }
}
