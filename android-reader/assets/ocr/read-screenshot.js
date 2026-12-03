(function () {
  "use strict";
  const here=new URL(".",location.href).href;
  const engines=new Map();

  function workerFor(language) {
    if (!engines.has(language)) {
      engines.set(language,Tesseract.createWorker([language],Tesseract.OEM.LSTM_ONLY,{
        workerPath:here+"worker.min.js",corePath:here+"tesseract-core-lstm.wasm.js",
        langPath:here,workerBlobURL:false,cacheMethod:"none"
      }).catch(error=>{engines.delete(language);throw error;}));
    }
    return engines.get(language);
  }

  async function read(worker,image) {
    await worker.setParameters({tessedit_pageseg_mode:Tesseract.PSM.SINGLE_BLOCK});
    const {data}=await worker.recognize(image);
    return [data.confidence,...data.text.split(/\r?\n/).map(x=>x.trim()).filter(Boolean).slice(0,120)];
  }

  function prepare(source, title, scale, readColor) {
    const canvas=document.createElement("canvas");
    const b=title?PoeTooltip.titleBounds(null,source.width,source.height):
      {x:0,y:0,width:source.width,height:source.height};
    canvas.width=Math.max(1,Math.round(b.width*scale));
    canvas.height=Math.max(1,Math.round(b.height*scale));
    const ctx=canvas.getContext("2d",{willReadFrequently:true});
    ctx.drawImage(source,b.x,b.y,b.width,b.height,0,0,canvas.width,canvas.height);
    const data=ctx.getImageData(0,0,canvas.width,canvas.height);
    if (readColor) readColor(PoeTooltip.headingColor(data.data));
    PoeTooltip.mask(data.data,title);
    ctx.putImageData(data,0,0);
    return canvas;
  }

  window.readPoeScreenshot=async function (id,uri,language) {
    const start=performance.now();
    const elapsed=()=>Math.round(performance.now()-start);
    const results=[];
    let rarityColor="";
    try {
      const source=new Image();
      source.src=uri;
      await source.decode();
      const primary=await workerFor(language==="eng"?"eng":"chi_tra");
      const raw=await read(primary,source);
      results.push(raw);
      if (AndroidOCR.fast(id,JSON.stringify(results),rarityColor,elapsed())) return;
      const scale=Math.min(3,Math.max(1,2000/Math.max(source.width,source.height)));
      const heading=await read(primary,prepare(source,true,scale,color=>{rarityColor=color;}));
      results.push([raw[0],...heading.slice(1,3),...raw.slice(1)]);
      if (AndroidOCR.fast(id,JSON.stringify(results),rarityColor,elapsed())) return;
      const maskedInput=prepare(source,false,scale);
      const masked=await read(primary,maskedInput);
      results.push(masked,[masked[0],...heading.slice(1,3),...masked.slice(1)]);
      if (language==="auto" && ![...raw.slice(1),...masked.slice(1)].some(line=>/[\u3400-\u9fff]{2}/.test(line))) {
        results.push(await read(await workerFor("eng"),maskedInput));
      }
    } catch (_) {
      for (const engine of engines.values()) {
        try {await (await engine).terminate();} catch (_) {}
      }
      engines.clear();
    }
    if (results.length) AndroidOCR.complete(id,JSON.stringify(results),rarityColor,elapsed());
    else AndroidOCR.failed(id);
  };
})();
