/* Colour references adapted from FuzzySideUp/PoEPriceCheck, Models.swift (MIT).
 * See LICENSE-PoEPriceCheck.txt. No upstream game images or data included. */
(function (root) {
  const refs = [[255,124,49], [255,159,83], [255,230,114], [155,152,255], [232,139,255], [255,20,22]];

  function mask(pixels, titleOnly) {
    for (let i=0;i<pixels.length;i+=4) {
      const r=pixels[i], g=pixels[i+1], b=pixels[i+2];
      const peak=Math.max(r,g,b), spread=peak-Math.min(r,g,b);
      let nearest=-1, distance=95*95;
      if (peak>=48 && spread>=peak*0.25) {
        const k=255/peak;
        for (let j=0;j<refs.length;j++) {
          const [rr,gg,bb]=refs[j];
          const d=(r*k-rr)**2+(g*k-gg)**2+(b*k-bb)**2;
          if (d<distance) {distance=d;nearest=j;}
        }
      }
      const chromatic=titleOnly?nearest>=0 && nearest<=2:nearest>=0;
      const white=!titleOnly && spread<peak*0.28 && peak>=100;
      const ink=chromatic?Math.max(0,Math.min(255,(peak-56)*4.5)):white?Math.min(255,(peak-95)*3):0;
      pixels[i]=pixels[i+1]=pixels[i+2]=255-ink;
      pixels[i+3]=255;
    }
    return pixels;
  }

  function titleBounds(pixels,w,h) {
    // Manual selection is authoritative. Only propose a centred heading near the top.
    const x=Math.floor(w*0.19), end=Math.ceil(w*0.81);
    return {x,y:0,width:end-x,height:Math.min(h,Math.round(w*0.24))};
  }

  function headingColor(pixels) {
    let orange=0,yellow=0;
    for (let i=0;i<pixels.length;i+=4) {
      const [r,g,b]=[pixels[i],pixels[i+1],pixels[i+2]];
      if (r<115 || r-b<42 || g-b<20) continue;
      if (g/r>0.81) yellow++;
      else if (g/r>0.43) orange++;
    }
    const minimum=Math.max(12,pixels.length/4*0.008);
    if (orange>=minimum && orange>yellow*2.4) return "unique";
    if (yellow>=minimum && yellow>orange*2.4) return "rare";
    return "";
  }

  const api={mask,titleBounds,headingColor};
  if (typeof module!=="undefined") module.exports=api;
  else root.PoeTooltip=api;
})(globalThis);
