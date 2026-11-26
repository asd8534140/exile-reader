package tw.poepocket.reader;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

final class DiagnosticLogCheck {
    private static void check(boolean ok,String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("exile-diagnostic-test");
        Path data=dir.resolve("diagnostics-v1.csv");
        try {
            DiagnosticLog log=new DiagnosticLog(dir);
            log.record(DiagnosticLog.Category.POB,DiagnosticLog.Status.FAILED,300,DiagnosticLog.Code.MISSING_DATA,1);
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            log.exportTo(out);
            String expected="category,status,elapsed_ms,error_code,count\nPOB,FAILED,300,MISSING_DATA,1\n";
            check(out.toString("UTF-8").equals(expected),"strict column schema");
            check(Files.readString(data).equals(expected),"durable preview data");
            check(new DiagnosticLog(dir).preview().get(0).count==1,"reopened event");
            try {
                log.record(DiagnosticLog.Category.OCR,DiagnosticLog.Status.OK,-1,DiagnosticLog.Code.NONE,1);
                throw new AssertionError("accepted negative elapsed time");
            } catch (IllegalArgumentException expectedError) {
                check(log.preview().size()==1,"reject without recording");
            }
            ExecutorService threads=Executors.newFixedThreadPool(4);
            try {
                List<Future<?>> work=new ArrayList<>();
                for (int i=0;i<4;i++) {
                    work.add(threads.submit(()->{
                        for (int j=0;j<45;j++) log.record(DiagnosticLog.Category.OCR,DiagnosticLog.Status.OK,40,DiagnosticLog.Code.NONE,2);
                        return null;
                    }));
                }
                for (Future<?> worker:work) worker.get();
            } finally {threads.shutdownNow();}
            check(log.preview().size()==DiagnosticLog.CAPACITY,"bounded under concurrency");
            check(log.preview().stream().allMatch(e->e.category==DiagnosticLog.Category.OCR),"oldest evicted");
            check(new DiagnosticLog(dir).preview().size()==DiagnosticLog.CAPACITY,"atomic persisted snapshot");
            log.clear();
            check(log.preview().isEmpty() && new DiagnosticLog(dir).preview().isEmpty(),"clear persists");
            Files.write(data,(expected+"OCR,FAILED,1,sk-test-secret,10\nTRADE,FAILED,account,UNKNOWN,1\n")
                .getBytes(StandardCharsets.UTF_8));
            DiagnosticLog tampered=new DiagnosticLog(dir);
            out.reset();
            tampered.exportTo(out);
            check(out.toString("UTF-8").equals(expected),"foreign strings never exported");
            Files.write(data,new byte[]{(byte)0xff});
            check(new DiagnosticLog(dir).preview().isEmpty(),"damaged storage");
            System.out.println("PASS: bounded diagnostic log, concurrent persistence, clear and allowlisted export");
        } finally {
            Files.deleteIfExists(data);
            Files.deleteIfExists(dir);
        }
    }
}
