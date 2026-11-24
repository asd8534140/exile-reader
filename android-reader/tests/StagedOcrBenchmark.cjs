const R=process.env.POE_OCR_NODE_MODULES;
if (!R || !process.argv[2]) throw new Error("Set POE_OCR_NODE_MODULES and pass the prior 3472.jpg frame.");
const sharp=require(R+"/sharp");
const {createWorker,OEM,PSM}=require(R+"/tesseract.js");
const path=require("node:path");
const tooltip=require("../assets/ocr/tooltip-image.js");
const ms=since=>Math.round(performance.now()-since);

async function run() {
  const start=performance.now();
  const crop=await sharp(process.argv[2]).extract({left:49,top:337,width:371,height:411}).png().toBuffer();
  const cropMs=ms(start);
  const init=performance.now();
  const worker=await createWorker("chi_tra",OEM.LSTM_ONLY,{
    langPath:path.resolve("android-reader/assets/ocr"),cacheMethod:"none"
  });
  await worker.setParameters({tessedit_pageseg_mode:PSM.SINGLE_BLOCK});
  const loadMs=ms(init);
  const results=[];
  async function recognize(label,image) {
    const start=performance.now();
    const {data}=await worker.recognize(image);
    results.push({label,ms:ms(start),confidence:data.confidence,
      lines:data.text.split(/\r?\n/).map(s=>s.trim()).filter(Boolean)});
  }
  async function mask(title) {
    const b=title?tooltip.titleBounds(null,371,411):{x:0,y:0,width:371,height:411};
    const width=b.width*3,height=b.height*3;
    const rgba=await sharp(crop).extract({left:b.x,top:b.y,width:b.width,height:b.height})
      .resize(width,height,{kernel:"linear"}).ensureAlpha().raw().toBuffer();
    const color=title?tooltip.headingColor(rgba):"";
    return {image:await sharp(tooltip.mask(rgba,title),{raw:{width,height,channels:4}}).png().toBuffer(),color};
  }
  try {
    const baseline=process.argv.includes("--baseline");
    const passes=performance.now();
    await recognize("raw",crop);
    if (baseline) await recognize("masked",(await mask(false)).image);
    const heading=await mask(true);
    await recognize("heading",heading.image);
    const fastMs=ms(passes);
    if (!baseline) await recognize("masked",(await mask(false)).image);
    console.log(JSON.stringify({cropMs,loadMs,fastMs,fullMs:ms(passes),color:heading.color,results}));
  } finally {await worker.terminate();}
}
run().catch(error=>{console.error(error);process.exitCode=1;});
