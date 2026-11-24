package tw.poepocket.reader;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import com.ibm.icu.text.Transliterator;

public final class PaddleOcrReplay {
    public static void main(String[] args) throws Exception {
        Path models=Path.of("android-reader/assets/ppocr"), data=Path.of("android-reader/assets/itemdb");
        EquipmentHints hints=new EquipmentHints(Files.newInputStream(data.resolve("base-categories.tsv")),
            Files.newInputStream(data.resolve("unique-fingerprints.tsv"))).loadRare(Files.newInputStream(data.resolve("rare-roll-bands.tsv")));
        Transliterator fold=Transliterator.getInstance("Traditional-Simplified");
        ItemEvidence catalog=new ItemEvidence(Files.newInputStream(data.resolve("poe1-330.tsv.gz")),hints,fold::transliterate);
        long started=System.nanoTime();
        try (PaddleOcr ocr=new PaddleOcr(Files.readAllBytes(models.resolve("ch_PP-OCRv4_det_infer.onnx")),
            Files.readAllBytes(models.resolve("ch_PP-OCRv4_rec_infer.onnx")),Files.readAllLines(models.resolve("characters.txt")))) {
            System.out.println("Model initialization: "+ms(started)+" ms");
            run(ocr,catalog,args[0],"unique");
            run(ocr,catalog,args[0],"unique");
            run(ocr,catalog,args[1],"rare");
        }
    }

    private static void run(PaddleOcr ocr,ItemEvidence db,String file,String color) throws Exception {
        BufferedImage image=ImageIO.read(Path.of(file).toFile());
        int w=image.getWidth(),h=image.getHeight();
        long start=System.nanoTime();
        var rows=ocr.read(image.getRGB(0,0,w,h,null,0,w),w,h);
        long duration=ms(start);
        start=System.nanoTime();
        var item=PaddleEvidence.inspect(db,rows,color);
        System.out.println(file+" "+item.name+" / "+item.base+" / "+item.rarity+" / "+item.level
            +" · OCR "+duration+" ms · database "+ms(start)+" ms · usable "+PaddleEvidence.usable(item));
        for (var row:rows) System.out.printf("  %s [%.3f, numeric %.3f]%n",row.text,row.confidence,row.numericConfidence);
        for (var affix:item.affixes) if (!affix.ref.isEmpty()) {
            System.out.println("  modifier "+affix.ref+" · "+affix.localNumber+" · verified="+affix.verifiedRoll);
        }
        if (color.equals("unique")) {
            if (!item.nameRef.equals("The Searing Touch")||!item.baseRef.equals("Lathi"))
                throw new AssertionError("Expected correct unique candidate");
            if (item.affixes.stream().noneMatch(a->a.localNumber.equals("+53%"))
                || item.affixes.stream().noneMatch(a->a.localNumber.equals("87%"))
                || item.affixes.stream().anyMatch(a->a.localNumber.contains("259")))
                throw new AssertionError("Use supported original digits; reject malformed percentage");
            if (item.affixes.stream().filter(a->a.rangeSupported && a.supportedUnique.equals(item.nameRef)).count()!=2)
                throw new AssertionError("Expected two original readings to have version-specific range support");
        } else if (!item.baseRef.equals("Lathi") || !item.rarity.equals("稀有") || !item.level.equals("83")
                   || item.affixes.stream().filter(a->a.verifiedIdentity).count()<3) {
            throw new AssertionError("Expected rare base, level and three modifiers");
        }
    }

    private static long ms(long since) {return (System.nanoTime()-since)/1_000_000;}
}
