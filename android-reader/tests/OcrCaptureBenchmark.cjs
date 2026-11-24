const R=process.env.POE_OCR_NODE_MODULES;
if (!R || !process.argv[2]) throw new Error('Set POE_OCR_NODE_MODULES and pass the 691×1536 screenshot path.');
const sharp=require(R+'/sharp'),{createWorker,OEM,PSM}=require(R+'/tesseract.js');
const path=require('path');
const prep=require(path.resolve('android-reader/assets/ocr/tooltip-image.js'));
(async()=>{
 const crop=await sharp(process.argv[2]).extract({left:49,top:337,width:371,height:411}).png().toBuffer();
 const large=await sharp(crop).resize(1113,1233,{kernel:'linear'}).png().toBuffer();
 async function mask(input,title){
   const image=sharp(input);
   const m=await image.metadata();
   const b=title?prep.titleBounds(null,m.width,m.height):{x:0,y:0,width:m.width,height:m.height};
   const pixels=await image.extract({left:b.x,top:b.y,width:b.width,height:b.height}).ensureAlpha().raw().toBuffer();
   return sharp(prep.mask(pixels,title),{raw:{width:b.width,height:b.height,channels:4}}).png().toBuffer();
 }
 async function suite(name,langs,inputs){
   let start=performance.now(), results=[];
   const worker=await createWorker(langs,OEM.LSTM_ONLY,{langPath:path.resolve('android-reader/assets/ocr'),cacheMethod:'none'});
   await worker.setParameters({tessedit_pageseg_mode:PSM.SINGLE_BLOCK});
   for(const [label,input] of inputs){
     let t=performance.now();const {data}=await worker.recognize(input);
     const lines=data.text.split(/\r?\n/).map(s=>s.trim()).filter(Boolean);
     results.push({label,ms:Math.round(performance.now()-t),confidence:data.confidence,lines});
   }
   await worker.terminate();console.log(JSON.stringify({name,elapsed:Math.round(performance.now()-start),results}));
 }
 const two=await sharp(crop).resize(742,822,{kernel:'linear'}).png().toBuffer();
 const contrast=await sharp(large).linear(1.24,-30.72).png().toBuffer();
 await suite('1.7.1 auto',['chi_tra','eng'],[['raw',crop],['2x',two],['3x contrast',contrast]]);
 await suite('1.7.2 auto CJK',['chi_tra'],[['raw',crop],['masked',await mask(large,false)],['heading',await mask(large,true)]]);
})().catch(e=>{console.error(e);process.exitCode=1});
