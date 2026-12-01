'use strict';
globalThis.RoomItems=(()=>{
 const rows=__ITEM_IDENTITIES__;
 const clusterRows=__CLUSTER_STATS__;
 const normalize=text=>text.normalize('NFKC').trim().toLowerCase();
 function prepare(source){
  const text=normalize(source).replace(/(\d)\s*趴/gu,'$1%');
  const breaks=new Set([0,text.length]);
  for(const token of text.matchAll(/\p{Script=Han}+|\d+(?:\.\d+)?|[a-z]+|[^\s]/gu)){
   breaks.add(token.index);breaks.add(token.index+token[0].length);
  }
  return {text,breaks};
 }
 const official={tw:new Map(),international:new Map()};
 const indexes=Object.fromEntries(['unique','cluster','base','gem'].map(kind=>[kind,{names:new Map(),aliases:new Map()}]));
 const shortCluster={'Large Cluster Jewel':['大型星團','巨型星團'],
   'Medium Cluster Jewel':['中型星團'],'Small Cluster Jewel':['小型星團']};
 function add(map,word,row){
  const k=normalize(word);
  const old=map.get(k);
  if(!map.has(k)||old?.slice(0,5).every((field,i)=>field===row[i]))map.set(k,row);
  else map.set(k,null);
 }
 for(const row of rows){
  const [kind,en,tw]=row;
  const {names,aliases}=indexes[kind];
  add(official.tw,tw,row);add(official.international,en,row);
  add(names,en,row);add(names,tw,row);
  for(const alias of row[5])add(aliases,alias,row);
  for(const alias of shortCluster[en]??[])add(aliases,alias,row);
 }
 const lookup=(text,kind)=>{
  const {names,aliases}=indexes[kind];
  const name=normalize(text);
  return names.has(name)?names.get(name):aliases.get(name);
 };
 function identity(row,realm){
  const [kind,en,tw,enBase,twBase]=row;
  const label=realm==='tw'?tw:en;
  return kind==='unique'?{name:label,type:realm==='tw'?twBase:enBase}:{type:label};
 }
 const boundary=/[\s、，,；;的。]/u;
 function find({text:input,breaks},realm,kind){
  if(input.length>500)return null;
  const exact=lookup(input,kind);
  if(exact===null)return {itemCategory:kind,term:input,ambiguous:true};
  if(exact)return {itemCategory:kind,row:exact,item:identity(exact,realm),term:input,rest:''};
  let best,ambiguous=false;
  for(let start=0;start<input.length;start++){
   if(!breaks.has(start)&&!/(?:\d[等級级品%]|\d天[賦赋])$/u.test(input.slice(0,start)))continue;
   for(let end=start+2;end<=Math.min(input.length,start+100);end++){
    if(!breaks.has(end)&&!boundary.test(input[end]??''))continue;
    const term=input.slice(start,end).trim();
    if(best&&term.length<best.term.length)continue;
    const row=lookup(term,kind);
    if(row===undefined)continue;
    const trim=side=>side.replace(/^[\s、，,；;的。]+|[\s、，,；;的。]+$/gu,'');
    if(best&&term.length===best.term.length&&row!==best.row){ambiguous=true;continue;}
    if(!best||term.length>best.term.length)ambiguous=row===null;
    best={itemCategory:kind,row,item:row&&identity(row,realm),term,
      rest:[trim(input.slice(0,start)),trim(input.slice(end))].filter(Boolean).join('、')};
   }
  }
  return ambiguous?{itemCategory:kind,term:best.term,ambiguous:true}:best;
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
  if(!item||!verifies(item,realm,'cluster'))return false;
  const row=official[realm].get(normalize(item.type));
  return id==='enchant.stat_3086156145'||applies(id,row[1].split(' ')[0].toLowerCase());
 }
 function lockEquipment(text,realm,legacy){
  const unique=find(text,realm,'unique');
  if(legacy?.item.name&&(!unique||legacy.term.trim().length>=unique.term.length))
   return {...legacy,itemCategory:'unique'};
  if(unique)return unique;
  const cluster=find(text,realm,'cluster');
  if(cluster)return cluster;
  const base=find(text,realm,'base');
  return legacy&&(!base||legacy.term.trim().length>=base.term.length)?{...legacy,itemCategory:'base'}:base;
 }

 const clusterWords=clusterRows.flatMap(([id,size,words])=>[...words,id].flatMap(word=>{
  const term=normalize(word);
  const subject=term.match(/^(召喚物)(?:增加|獲得)\s+\d+%\s*(?:最大)?(.+)$/u);
  return (subject?[term,subject[1]+subject[2]]:[term]).map(phrase=>({id,size,term:phrase}));
 }));
 const applies=(id,size)=>clusterRows.some(([stat,scope])=>stat===id&&(!scope||scope===size));

 function special(match,rules=[]){
  const kind=match.itemCategory;
  let raw=match.rest;
  const stats=[],gem={},remaining=[];
  const seen=new Set();
  const size=match.row[1].split(' ')[0].toLowerCase();
  const words=kind==='cluster'?clusterWords.concat(rules.filter(rule=>rule.k==='stat'&&applies(rule.v,size))
    .map(rule=>({id:rule.v,size,term:rule.t}))):[];
  const capture=()=>{
   const unknown=raw.match(/^[^\s、，,；;。]+/u)?.[0]??raw;
   remaining.push(unknown);raw=raw.slice(unknown.length);
  };
  while(raw){
   const separator=raw.match(/^[\s、，,；;。的]+/u);
   if(separator){raw=raw.slice(separator[0].length);continue;}
   if(kind==='gem'){
    const value=raw.match(/^(\d{1,3})\s*(等級|等级|品質|品质|等|級|级|品|%)/u);
    if(!value){capture();continue;}
    const prop=/^(品質|品质|品|%)$/u.test(value[2])?'quality':'level';
    const n=Number(value[1]);
    if(seen.has(prop)||n>100||prop==='level'&&n<1){capture();continue;}
    seen.add(prop);gem[prop]=n;raw=raw.slice(value[0].length);
    continue;
   }
   const count=raw.match(/^(\d{1,2})\s*(?:個\s*)?(?:附加(?:的)?\s*)?天[賦赋]/u);
   if(count){
    const sizeBounds={large:[8,12],medium:[4,6],small:[2,3]}[size];
    const n=Number(count[1]);
    if(seen.has('passives')||!sizeBounds||n<sizeBounds[0]||n>sizeBounds[1]){capture();continue;}
    seen.add('passives');stats.push({id:'enchant.stat_3086156145',min:n,max:n});
    raw=raw.slice(count[0].length);
    continue;
   }
   const matches=words.filter(({size:scope,term})=>(!scope||scope===size)&&raw.startsWith(term)&&
     (raw.length===term.length||boundary.test(raw[term.length])));
   if(!matches.length){capture();continue;}
   const length=Math.max(...matches.map(({term})=>term.length));
   const ids=new Set(matches.filter(({term})=>term.length===length).map(({id})=>id));
   const [id]=ids;
   if(ids.size!==1||seen.has(id)||options.get(id)&&seen.has('enchant')){capture();continue;}
   seen.add(id);
   if(options.get(id))seen.add('enchant');
   stats.push(options.get(id)?{id,min:null,max:null}:{id,min:1,max:null});
   raw=raw.slice(length);
  }
  return {args:{item:match.item,stats,...(kind==='gem'?{gem}:{})},remaining};
 }

 function answer(task,search,spoken,rules){
  const {lock,remaining}=search;
  const unknown=remaining[0], raw=prepare(task.text).text, at=raw.indexOf(unknown);
  if(!lock.row||at<0||at!==raw.lastIndexOf(unknown)||!spoken)return null;
  const part=normalize(spoken), start=lock.rest.indexOf(unknown);
  if(start<0)return null;
  const updated={...lock,rest:lock.rest.slice(0,start)+part+lock.rest.slice(start+unknown.length)};
  const checked=special(updated,rules);
  if(checked.remaining.length>=remaining.length)return null;
  let rule;
  if(lock.itemCategory==='cluster'){
   const added=checked.args.stats.find(stat=>!search.args.stats.some(previous=>previous.id===stat.id));
   if(added&&added.id!=='enchant.stat_3086156145')try{
    const candidate=RoomCore.rule(unknown,'stat',added.id);
    const replay=special(lock,[candidate,...rules]);
    if(JSON.stringify(checked)===JSON.stringify(replay))rule=candidate;
   }catch{}
  }
  return {nextTask:{...task,text:raw.slice(0,at)+part+raw.slice(at+unknown.length)},rule};
 }
 const beltAttributes={
  力量:'implicit.stat_734614379',strength:'implicit.stat_734614379',
  敏捷:'implicit.stat_4139681126',dexterity:'implicit.stat_4139681126',
  智慧:'implicit.stat_656461285',intelligence:'implicit.stat_656461285',
 };
 const beltItem=(item,category)=>category==='accessory.belt'||item&&/(?:腰帶|belt)$/iu.test(item.type);
 const vaalIds=new Set(Object.values(beltAttributes));
 function vaal(raw,item,category){
  const match=raw.match(/^(?:瓦出|瓦爾(?:隱性)?|污染(?:隱性)?|腐化(?:隱性)?|隱性)\s*(?:(\+?\d{1,5})\s*(%)?\s*)?(力量|敏捷|智慧|智力|撲殺|扑杀|strength|dexterity|intelligence|culling strike)(?:\s*(\+?\d{1,5})\s*(%)?)?(?=$|[\s、，,；;。])/u);
  if(!match)return null;
  if(beltItem(item,category)&&/^(撲殺|扑杀|culling strike)$/u.test(match[3]))
   return {unsupported:true,message:'腰帶的瓦爾隱性詞綴池沒有撲殺。若要找穢生獵首的顯性撲殺，請明確指定穢生變體。'};
  const number=match[1]??match[4],percent=match[2]??match[5];
  const id=beltItem(item,category)&&beltAttributes[match[3]==='智力'?'智慧':match[3]];
  if(!id||number&&!percent)return {unsupported:true};
  return {id,min:Number(number??1),rest:raw.slice(match[0].length)};
 }
 return {prepare,find,lockEquipment,verifies,special,answer,clusterStat,isClusterStat:id=>options.has(id),option:id=>options.get(id)===true,vaal,
   vaalStat:(id,item,category)=>vaalIds.has(id)&&beltItem(item,category)};
})();
