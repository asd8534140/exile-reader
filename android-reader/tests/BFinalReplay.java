package tw.poepocket.reader;
import com.ibm.icu.text.Transliterator;
import java.nio.file.*;
import javax.imageio.ImageIO;
import java.util.*;
class BFinalReplay {
 public static void main(String[] args)throws Exception{
  Path data=Path.of("android-reader/assets/itemdb"), models=Path.of("android-reader/assets/ppocr");
  var hints=new EquipmentHints(Files.newInputStream(data.resolve("base-categories.tsv")),Files.newInputStream(data.resolve("unique-fingerprints.tsv"))).loadRare(Files.newInputStream(data.resolve("rare-roll-bands.tsv")));
  try{hints.getClass().getDeclaredMethod("loadGems",java.io.InputStream.class).invoke(hints,Files.newInputStream(data.resolve("gem-catalog.tsv")));}catch(NoSuchMethodException ignored){}
  var fold=Transliterator.getInstance("Traditional-Simplified");
  var db=new ItemEvidence(Files.newInputStream(data.resolve("poe1-330.tsv.gz")),hints,fold::transliterate);
  try(var o=new PaddleOcr(Files.readAllBytes(models.resolve("ch_PP-OCRv4_det_infer.onnx")),Files.readAllBytes(Path.of(System.getenv().getOrDefault("TEST_REC",models.resolve("ch_PP-OCRv4_rec_infer.onnx").toString()))),Files.readAllLines(Path.of(System.getenv().getOrDefault("TEST_KEYS",models.resolve("characters.txt").toString()))))){
   boolean auto=System.getenv("TEST_AUTO")!=null;
   if(auto) o.loadAlternate(Files.readAllBytes(models.resolve("PP-OCRv6_rec_small.onnx")),Files.readAllLines(models.resolve("v6-characters.txt")));
   for(String arg:args) {
    String[] v=arg.split(",");var im=ImageIO.read(Path.of(v[0]).toFile()).getSubimage(Integer.parseInt(v[1]),Integer.parseInt(v[2]),Integer.parseInt(v[3]),Integer.parseInt(v[4]));
    int scale=Integer.parseInt(System.getenv().getOrDefault("TEST_SCALE","1"));
    if (scale>1) {
     var up=new java.awt.image.BufferedImage(im.getWidth()*scale,im.getHeight()*scale,java.awt.image.BufferedImage.TYPE_INT_RGB);
     var g=up.createGraphics();g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
     g.drawImage(im,0,0,up.getWidth(),up.getHeight(),null);g.dispose(); im=up;
    }
    int w=im.getWidth(),h=im.getHeight();
    int[] ps=im.getRGB(0,0,w,h,null,0,w);
    String color=auto?FrameOcr.headingColor(ps,w,h):v[5];
    long start=System.nanoTime();var rows=o.read(ps,w,h,auto&&(color.equals("rare")||color.equals("gem")));
    var result=PaddleEvidence.inspect(db,rows,color);
    if(auto&&!color.equals(v[5])) throw new AssertionError("Unexpected heading color "+color);
    if(auto&&result.nameRef.equals("Immortal Flesh")) {
      var used=new HashSet<ItemEvidence.Affix>();
      for(var mod:result.versionMods) if(mod.ref.equals("+# to maximum Life")) {
       var matched=ItemEvidence.matchVersionMod(result,mod,used);
       if(matched==null||!used.add(matched)) throw new AssertionError("Duplicated or missing life group");
       System.out.println("LIFE "+mod.source+" | "+matched.original+" | "+matched.localNumber);
      }
      if(used.size()!=2) throw new AssertionError("Expected separate life groups");
    }
    System.out.println(v[0]+" "+result.baseRef+" "+result.nameRef+" "+result.rarity+" "+((System.nanoTime()-start)/1_000_000)+" ms"+(auto?" "+color+" "+Arrays.toString(PaddleOcr.detectorSize(w,h)):""));
    for(var row:rows) System.out.println("RAW "+row.text+" | "+row.numericConfidence);
    for(var a:result.affixes) if(!a.ref.isEmpty())System.out.println("MOD "+a.ref+" | "+a.localNumber+" | "+a.category);
    if(result.rarity.equals("技能寶石")) System.out.println("GEM "+result.level+" "+result.quality+" "+result.corruption+" "+result.original);
   }
  }
 }
}
