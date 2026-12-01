'use strict';
globalThis.RoomItems=(()=>{
 const rows=__ITEM_IDENTITIES__;
 const clusterRows=__CLUSTER_STATS__;
 const normalize=text=>text.normalize('NFKC').trim().toLowerCase();
 const key=text=>normalize(text).replace(/\s+/gu,'');
 const official={tw:new Map(),international:new Map()};
 const names=new Map(),aliases=new Map();
 function add(map,word,row){
  const k=normalize(word);
  const old=map.get(k);
  if(!map.has(k)||old?.slice(0,5).every((field,i)=>field===row[i]))map.set(k,row);
  else map.set(k,null);
 }
 for(const row of rows){
  const [,en,tw]=row;
  add(official.tw,tw,row);add(official.international,en,row);
  add(names,en,row);add(names,tw,row);
  for(const alias of row[5])add(aliases,alias,row);
 }
 const lookup=text=>{
  const name=normalize(text);
  return names.has(name)?names.get(name):aliases.get(name);
 };
 function identity(row,realm){
  const [kind,en,tw,enBase,twBase]=row;
  const label=realm==='tw'?tw:en;
  return kind==='unique'?{name:label,type:realm==='tw'?twBase:enBase}:{type:label};
 }
 const boundary=/[\s、，,；;的。]/u;
 function find(text,realm){
  const input=normalize(text);
  if(input.length>500)return null;
  const exact=lookup(input);
  if(exact)return {row:exact,item:identity(exact,realm),term:input,rest:''};
  let best,ambiguous=false;
  for(let start=0;start<input.length;start++){
   if(start&&!boundary.test(input[start-1])&&!/(?:\d[等級级品%]|\d天[賦赋])$/u.test(input.slice(0,start)))continue;
   for(let end=start+2;end<=Math.min(input.length,start+100);end++){
    if(end<input.length&&!boundary.test(input[end])&&!/[\d+]/u.test(input[end]))continue;
    const term=input.slice(start,end).trim();
    if(best&&term.length<best.term.length)continue;
    const row=lookup(term);
    if(!row)continue;
    const trim=side=>side.replace(/^[\s、，,；;的。]+|[\s、，,；;的。]+$/gu,'');
    if(best&&term.length===best.term.length&&row!==best.row){ambiguous=true;continue;}
    if(!best||term.length>best.term.length)ambiguous=false;
    best={row,item:identity(row,realm),term,rest:[trim(input.slice(0,start)),trim(input.slice(end))].filter(Boolean).join('、')};
   }
  }
  return ambiguous?null:best;
 }
 function verifies(item,realm,kind){
  const row=official[realm].get(normalize(item.name??item.type));
  if(!row||(kind&&row[0]!==kind))return false;
  const expected=identity(row,realm);
  return item.type===expected.type&&item.name===expected.name;
 }
 const options=new Map(clusterRows.map(([id])=>[id,id.startsWith('enchant.')]));
 options.set('enchant.stat_3086156145',false);
 function clusterStat(id,item,realm){
  return options.has(id)&&!!item&&verifies(item,realm,'cluster');
 }
 function special(match){
  const kind=match.row[0];
  if(kind!=='gem'&&kind!=='cluster')return null;
  let raw=match.rest;
  const stats=[],gem={};
  const seen=new Set();
  const size=match.row[1].split(' ')[0].toLowerCase();
  while(raw){
   const separator=raw.match(/^[\s、，,；;。的]+/u);
   if(separator){raw=raw.slice(separator[0].length);continue;}
   if(kind==='gem'){
    const value=raw.match(/^(\d{1,3})\s*(等級|等级|品質|品质|等|級|级|品|%)/u);
    if(!value)return null;
    const prop=/^(品質|品质|品|%)$/u.test(value[2])?'quality':'level';
    const n=Number(value[1]);
    if(seen.has(prop)||n>100||prop==='level'&&n<1)return null;
    seen.add(prop);gem[prop]=n;raw=raw.slice(value[0].length);
    continue;
   }
   const count=raw.match(/^(\d{1,2})\s*(?:個\s*)?(?:附加(?:的)?\s*)?天[賦赋]/u);
   if(count){
    const sizeBounds={large:[8,12],medium:[4,6],small:[2,3]}[size];
    const n=Number(count[1]);
    if(seen.has('passives')||!sizeBounds||n<sizeBounds[0]||n>sizeBounds[1])return null;
    seen.add('passives');stats.push({id:'enchant.stat_3086156145',min:n,max:n});
    raw=raw.slice(count[0].length);
    continue;
   }
   const matches=clusterRows.flatMap(([id,scope,words])=>!scope||scope===size?
     words.map(word=>[id,normalize(word)]).filter(([,word])=>raw.startsWith(word)&&
       (raw.length===word.length||boundary.test(raw[word.length]))):[]);
   if(!matches.length)return null;
   const length=Math.max(...matches.map(([,term])=>term.length));
   const ids=new Set(matches.filter(([,term])=>term.length===length).map(([id])=>id));
   const [id]=ids;
   if(ids.size!==1||seen.has(id)||options.get(id)&&seen.has('enchant'))return null;
   seen.add(id);
   if(options.get(id))seen.add('enchant');
   stats.push(options.get(id)?{id,min:null,max:null}:{id,min:1,max:null});
   raw=raw.slice(length);
  }
  return {item:match.item,stats,...(kind==='gem'?{gem}:{})};
 }
 const beltAttributes={
  力量:'implicit.stat_734614379',strength:'implicit.stat_734614379',
  敏捷:'implicit.stat_4139681126',dexterity:'implicit.stat_4139681126',
  智慧:'implicit.stat_656461285',intelligence:'implicit.stat_656461285',
 };
 const beltItem=(item,category)=>category==='accessory.belt'||item&&/(?:腰帶|belt)$/iu.test(item.type);
 const vaalIds=new Set(Object.values(beltAttributes));
 function vaal(raw,item,category){
  const match=raw.match(/^(?:瓦出|瓦爾(?:隱性)?|污染(?:隱性)?|腐化(?:隱性)?|隱性)\s*(?:(\+?\d{1,5})\s*(%)?\s*)?(力量|敏捷|智慧|智力|strength|dexterity|intelligence)(?:\s*(\+?\d{1,5})\s*(%)?)?(?=$|[\s、，,；;。])/u);
  if(!match)return null;
  const number=match[1]??match[4],percent=match[2]??match[5];
  const id=beltItem(item,category)&&beltAttributes[match[3]==='智力'?'智慧':match[3]];
  if(!id||number&&!percent)return {unsupported:true};
  return {id,min:Number(number??1),rest:raw.slice(match[0].length)};
 }
 return {find,verifies,special,clusterStat,option:id=>options.get(id)===true,vaal,
   vaalStat:(id,item,category)=>vaalIds.has(id)&&beltItem(item,category)};
})();
