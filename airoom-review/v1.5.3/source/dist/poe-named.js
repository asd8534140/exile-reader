'use strict';
globalThis.PoeNamed=(()=>{
 const data=PoeNamedCatalog;
 const cn={二:2,兩:2,三:3,四:4,五:5,一:1};
 function partial(text){
  let rest=text.normalize('NFKC').toLowerCase();
  const named=data.items.map(item=>({item,match:item.aliases.find(alias=>rest.includes(alias))})).filter(x=>x.match);
  if(named.length!==1)return null;
  const {item,match}=named[0];
  rest=rest.replace(match,' ');
  const variants=Object.entries(data.variants).map(([key,v])=>({key,match:v.names.find(n=>rest.includes(n))})).filter(x=>x.match);
  if(variants.length>1)return null;
  const variant=variants[0]?.key||'normal';
  if(variants.length)rest=rest.replace(variants[0].match,' ');
  rest=rest.replace(/^(?:\s*(?:請幫我找|請幫我買|幫我找|我要找|幫我買|幫我查價|查價|幫我查|查|找))[\s:：]*/,'').trim();
  rest=rest.replace(/(?:的大概|大概|目前|現在|的)?(?:多少錢|賣多少|行情|市價|價格)[？?。]*$/u,'').trim();
  return {item:item.key,variant,remaining:rest};
 }
 function scope(p){
  const item=data.items.find(x=>x.key===p.item);
  return item&&Object.hasOwn(item.variants,p.variant)?item.variants[p.variant]:null;
 }
 function tokens(t){
  const m=t.replaceAll(/\s/g,'').match(/^([0-9]{1,3}|[一二兩三四五])([\p{L}]{1,12})$/u);
  return m?{number:cn[m[1]]??Number(m[1]),suffix:m[2]}:null;
 }
 function ruleFor(p,rules){
  const tok=tokens(p.remaining);
  if(!tok)return null;
  return rules.find(r=>r.item===p.item&&r.variant===p.variant&&r.suffix===tok.suffix);
 }
 function analyze(text,rules=[]){
  const found=partial(text);
  if(!found)return null;
  const variant=scope(found);
  if(!variant)return {known:found,unknown:found.remaining||found.variant};
  const rule=ruleFor(found,rules);
  const tok=tokens(found.remaining);
  const roll=variant.rolls.find(x=>x.key===rule?.dimension);
  const value=tok?.number;
  const exact=roll&&value>=roll.min&&value<=roll.max;
  return {known:found,unknown:exact?'':found.remaining,invalidRange:roll&&!exact?{min:roll.min,max:roll.max}:null,
    args:exact?{item:found.item,variant:found.variant,rolls:[{id:roll.id,min:value,max:value}]}:
      found.remaining?null:{item:found.item,variant:found.variant,rolls:[]}};
 }
 function evidence(p,proposal){
  if(!proposal||Object.keys(proposal).sort().join(',')!=='dimension,number,suffix')return null;
  const t=tokens(p.remaining);
  const option=scope(p)?.rolls.find(r=>r.key===proposal.dimension);
  if(!t||!option||t.number!==proposal.number||t.suffix!==proposal.suffix||
    option.convention?.suffix!==t.suffix||t.number<option.min||t.number>option.max)return null;
  return {item:p.item,variant:p.variant,suffix:t.suffix,dimension:option.key};
 }
 function validate(args){
  if(!args||Object.keys(args).sort().join(',')!=='item,rolls,variant')return false;
  const known=scope(args);
  if(!known||!Array.isArray(args.rolls)||args.rolls.length>known.rolls.length)return false;
  const seen=new Set();
  return args.rolls.every(f=>{
   if(!f||Object.keys(f).sort().join(',')!=='id,max,min'||seen.has(f.id))return false;
   seen.add(f.id);
   const roll=known.rolls.find(r=>r.id===f.id);
   return roll&&Number.isInteger(f.min)&&f.min===f.max&&f.min>=roll.min&&f.min<=roll.max;
  });
 }
 function compile(args,realm){
  const item=data.items.find(x=>x.key===args.item);
  return {query:{status:{option:'any'},name:item[realm],
   stats:[{type:'and',filters:args.rolls.map(({id,min,max})=>({id,value:{min,max}}))}],
   filters:{misc_filters:{filters:{mutated:{option:String(args.variant==='foulborn')}}}}},
   sort:{price:'asc'}};
 }
 function display(args){
  const item=data.items.find(x=>x.key===args.item);
  return {name:item.tw,variant:data.variants[args.variant]?.label??'普通',
   rolls:args.rolls.map(f=>({label:scope(args).rolls.find(r=>r.id===f.id).label,value:f.min}))};
 }
 return {partial,analyze,evidence,validate,compile,display};
})();
