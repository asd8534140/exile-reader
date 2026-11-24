package tw.poepocket.reader;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * NtfyClient checks.
 *   java ... NtfyCheck offline
 *   java ... NtfyCheck live <item.txt>   (needs https://ntfy.sh; run in CI)
 */
public final class NtfyCheck {
    public static void main(String[] args) throws Exception {
        if (args.length>0 && args[0].equals("live")) live(Path.of(args[1]));
        else offline();
    }

    private static void offline() {
        CopyOnWriteArrayList<String> got=new CopyOnWriteArrayList<>();
        NtfyClient client=new NtfyClient("poe-test",sink(got));
        expect(NtfyClient.validTopic(NtfyClient.newTopic()) && NtfyClient.newTopic().length()==20,"topic format");
        expect(!NtfyClient.newTopic().equals(NtfyClient.newTopic()),"topics are random");
        expect(client.handle("{\"event\":\"open\",\"id\":\"a\"}")==null,"open event ignored");
        expect(client.handle("{\"event\":\"keepalive\",\"id\":\"b\"}")==null,"keepalive ignored");
        expect("稀有度: 稀有\n--------\nx".equals(client.handle("{\"event\":\"message\",\"id\":\"c\",\"message\":\"稀有度: 稀有\\n--------\\nx\"}")),"message text");
        expect(client.handle("{\"event\":\"message\",\"id\":\"c\",\"message\":\"again\"}")==null,"duplicate id ignored");
        expect(client.handle("not json")==null,"bad line ignored");
        expect(client.handle("{\"event\":\"message\",\"id\":\"d\",\"message\":\"file\",\"attachment\":{\"url\":\"https://evil.example/a.txt\",\"size\":10}}").equals("file"),
            "foreign attachment URL not fetched");
        expect(NtfyClient.allowedAttachment("https://ntfy.sh/file/abc.txt") && !NtfyClient.allowedAttachment("http://ntfy.sh/file/abc.txt")
            && !NtfyClient.allowedAttachment("https://ntfy.sh.evil.example/x"),"attachment host allowlist");
        System.out.println("PASS: ntfy offline handling");
    }

    private static void live(Path fixture) throws Exception {
        String item=Files.readString(fixture,StandardCharsets.UTF_8);
        StringBuilder big=new StringBuilder(item);
        while (big.toString().getBytes(StandardCharsets.UTF_8).length<6000) big.append("\n").append("# 填充測試列：增加 #% 火焰傷害");
        String topic=NtfyClient.newTopic();
        CopyOnWriteArrayList<String> got=new CopyOnWriteArrayList<>();
        NtfyClient client=new NtfyClient(topic,sink(got));
        Thread thread=new Thread(client::run);
        thread.setDaemon(true);
        thread.start();
        Thread.sleep(4000);
        long t0=System.currentTimeMillis();
        publish(topic,item);
        waitFor(got,1,20000);
        long small=System.currentTimeMillis()-t0;
        expect(!got.isEmpty() && (got.get(0).equals(item) || got.get(0).equals(item.strip())),"small item text arrives intact ("+item.length()+" chars, "+small+" ms)");
        t0=System.currentTimeMillis();
        publish(topic,big.toString());
        waitFor(got,2,30000);
        long large=System.currentTimeMillis()-t0;
        expect(got.size()>=2 && got.get(1).strip().equals(big.toString().strip()),
            "large text (>4096 bytes, attachment path) arrives intact ("+big.toString().getBytes(StandardCharsets.UTF_8).length+" bytes, "+large+" ms)");
        expect(ItemText.looksLikeItem(got.get(0)),"received text is recognised as an item");
        client.stop();
        System.out.println("PASS: ntfy live round trip");
    }

    private static void publish(String topic,String body) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL("https://ntfy.sh/"+topic).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        try (OutputStream out=c.getOutputStream()) {out.write(bytes);}
        int code=c.getResponseCode();
        expect(code==200,"publish HTTP "+code);
    }

    private static void waitFor(CopyOnWriteArrayList<String> got,int n,long ms) throws InterruptedException {
        long end=System.currentTimeMillis()+ms;
        while (got.size()<n && System.currentTimeMillis()<end) Thread.sleep(200);
    }

    private static NtfyClient.Sink sink(CopyOnWriteArrayList<String> got) {
        return new NtfyClient.Sink() {
            public void text(String text,String id) {got.add(text);}
            public void status(String status) {System.out.println("  status: "+status);}
        };
    }

    private static void expect(boolean ok,String stage) {
        if (!ok) throw new AssertionError(stage);
        System.out.println("  ok  "+stage);
    }
}
