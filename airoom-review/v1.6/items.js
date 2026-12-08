'use strict';
globalThis.RoomItems=(()=>{
 const rows=__ITEM_IDENTITIES__;
 const clusterRows=__CLUSTER_STATS__;
 const normalize=text=>text.normalize('NFKC').trim().toLowerCase();
 function prepare(source,wordAt){
  const text=normalize(source).replace(/(\d)\s*趴/gu,'$1%');
  const breaks=new Set([0,text.length]);
  for(const token of text.matchAll(/\p{Script=Han}+|\d+(?:\.\d+)?|[a-z]+|[^\s]/gu)){
   breaks.add(token.index);breaks.add(token.index+token[0].length);
   if(wordAt&&/^\d/u.test(token[0])){
    const end=token.index+token[0].length;
    const separator=text.slice(end).match(/^\s*%?\s*/u)[0];
    const start=end+separator.length;
    const affix=wordAt(text.slice(start),true);
    if(affix?.k==='stat')breaks.add(start+affix.t.length);
   }
  }
  return {text,breaks};
 }
 const official={tw:new Map(),international:new Map()};
 const indexes=Object.fromEntries(['unique','cluster','base','gem'].map(kind=>[kind,{names:new Map(),aliases:new Map()}]));
 const uniqueSlang={
  Mageblood:['法血','魔血'],
  Headhunter:['獵首'],
  "Watcher's Eye":['三項','三項珠寶','三项'],
  'Forbidden Flesh':['藍王對碰','蓝王对碰'],
  'Forbidden Flame':['紅王對碰','红王对碰'],
  Svalinn:['史瓦林','格擋盾'],
  'Defiance of Destiny':['命運抗爭','抗爭項鍊'],
  Progenesis:['創世紀','混沌水','紫水'],
  Nimis:['尼米斯','投射物戒'],
  'Original Sin':['原罪','原罪戒'],
  "Kalandra's Touch":['卡蘭德之觸','鏡子戒'],
  'Aegis Aurora':['極光之盾','極光盾'],
  'The Squire':['侍從','侍從盾'],
  'Ashes of the Stars':['群星之灰','群星'],
  'Crystallised Omniscience':['全知','結晶全知'],
  "Dialla's Malefaction":['達拉','達拉的罪惡','迪亞拉','紅綠藍衣','品質衣'],
  "Shavronne's Wrappings":['薛朗衣','大CI'],
  'Ivory Tower':['象牙塔'],
  'Brass Dome':['黃銅穹頂','暴擊免傷衣'],
  'Lightning Coil':['雷語'],
  'Cloak of Flame':['烈焰之袍','火衣','火袍'],
  'Fourth Vow':['第四誓言'],
  "Doryani's Prototype":['電甲','負電甲'],
  'The Covenant':['屍骨戰衣'],
  "Ralakesh's Impatience":['三球鞋','拉克斯鞋'],
  'Thread of Hope':['希望之絃','希望之弦'],
  'Unnatural Instinct':['超自然本能','超自然'],
  'Void Battery':['虛空電池','藍球杖'],
  'Badge of the Brotherhood':['兄弟會徽章','兄弟會'],
 };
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
  if(kind==='unique')for(const alias of uniqueSlang[en]??uniqueSlang[en.replace(/^The /u,'')]??[])add(aliases,alias,row);
  if(kind==='base'&&en==='Timeless Jewel')add(aliases,'軍團珠寶',row);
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
 function exactIdentities(word,realm){
  return ['unique','cluster','base','gem'].flatMap(kind=>{
   const row=lookup(word,kind);
   return row?[identity(row,realm)]:[];
  });
 }
 function dictionaryEntry(index,realm){
   const row=rows[index];
   const [kind,en,tw,enBase,twBase,aliases]=row;
   const item=identity(row,realm),label=item.name??item.type;
   const slang=uniqueSlang[en]??uniqueSlang[en.replace(/^The /u,'')]??[];
   return {kind,id:label,label,alternate:realm==='tw'?en:tw,item,
    words:[en,tw,enBase,twBase,...slang,...aliases.flatMap(alias=>alias.split(','))].filter(Boolean)};
 }
 function marketStatus(text){
  const filters={};
  let conflict=false;
  const rest=text.replace(/(?:不要(?:已經?|被)?|未(?:被)?|無|没|沒(?:有)?)\s*(複製|复制|[污汙]染|腐化)(?:品)?|(?<![\p{L}\p{N}])已(複製|复制|[污汙]染|腐化)(?=$|[\s、,，;；。])/gu,
   (_,negative,positive)=>{
    const field=/複製|复制/u.test(negative??positive)?'mirrored':'corrupted';
    const value=Boolean(positive);
    if(filters[field]!==undefined&&filters[field]!==value)conflict=true;
    filters[field]=value;
    return '、';
   }).replace(/^[\s、,，;；]+|[\s、,，;；]+$/gu,'');
  return {filters,rest,conflict};
 }
 const socketLevelId='implicit.stat_2843100721';
 const socketLevelTerm='瓦出插槽寶石等級';
 function socketShorthand(text){
  return text.replace(/(?:裝備上)?插槽(?:裡|里|內)\s*(?:的?寶石(?:等級)?)?\s*\+\s*(\d{1,4})(?=$|[^\d.%％])/gu,
   (_,value)=>' '+socketLevelTerm+'+'+value+' ');
 }
 function socketStat(term){
  return [socketLevelId,'裝備上插槽內的寶石等級','此物品插槽中寶石等級','插槽寶石等級',
    '裝備上插槽內的寶石等級 +#','+# 裝備上插槽內的寶石等級','+# to level of socketed gems'].includes(normalize(term))?
    {id:socketLevelId,label:socketLevelTerm}:null;
 }
 function defence(text){
  const match=text.match(/(護甲(?:閃避|es|能量護盾)?|閃避(?:es|能量護盾)?|能量護盾|es)\s*(?:底子|基底|裝)?\s*(頭盔|胸甲|手套|鞋子|盾牌|頭|胸|手|鞋|盾)/u);
  if(!match)return null;
  const part={頭:'helmet',頭盔:'helmet',胸:'chest',胸甲:'chest',手:'gloves',手套:'gloves',
    鞋:'boots',鞋子:'boots',盾:'shield',盾牌:'shield'}[match[2]];
  const fields={護甲:'ar',閃避:'ev',能量護盾:'es',es:'es'};
  const filters=Object.fromEntries(match[1].match(/護甲|閃避|能量護盾|es/gu).map(label=>[fields[label],{min:1}]));
  return {category:'armour.'+part,filters,
    rest:[text.slice(0,match.index).trim(),text.slice(match.index+match[0].length).trim()].filter(Boolean).join('、')};
 }
 const wearer=item=>item?.name;
 const forbiddenByItem={'禁忌血肉':'2460506030','Forbidden Flesh':'2460506030',
   '禁忌烈焰':'1190333629','Forbidden Flame':'1190333629'};
 const pairedOptions=new Map();
 const passiveIds=new Map();
 for(const [stat,option,tw,en] of __FORBIDDEN_OPTIONS__){
  for(const word of [tw,en]){
   const key=normalize(word);
   if(!pairedOptions.has(key))pairedOptions.set(key,option);
   else if(pairedOptions.get(key)!==option)pairedOptions.set(key,null);
   passiveIds.set('explicit.stat_'+stat+'|'+option,stat);
  }
 }
 const pairedIds=new Set([...pairedOptions.values()].filter(option=>option&&
   Object.values(forbiddenByItem).every(id=>passiveIds.has('explicit.stat_'+id+'|'+option))));
 const passive=text=>pairedOptions.get(normalize(text).replace(/^(?:配置|allocates)\s*/u,''));
 function barePair(text){
  const match=text.match(/^(?:對碰|对碰)(?:[\s、，,]+(.+))?$/u)??text.match(/^(.+?)[\s、，,]+(?:對碰|对碰)$/u);
  return match?{option:match[1]?passive(match[1]):0}:null;
 }
 const phraseKey=text=>normalize(text).replace(/受(?=[^。；;]+?影響時)/gu,'被')
   .replace(/[\s、，,；;。:+]/gu,'');
 function scopedDictionary(rows,aliases){
  const index=new Map(),ids=new Set();
  const addWord=(id,word,variable,percent)=>{
   const key=phraseKey(word);
   if(!index.has(key))index.set(key,new Map());
   index.get(key).set(id,{variable,percent});
  };
  for(const [id,tw,en] of rows){
   ids.add(id);
   for(const label of [tw,en]){
    const variable=label.includes('#')&&label.indexOf('#')===label.lastIndexOf('#');
    const percent=label.includes('#%');
    addWord(id,label,false,false);
    if(variable)addWord(id,label.replace(/[-+]?\s*#%?/gu,''),true,percent);
   }
   for(const alias of aliases[id]??[])addWord(id,alias,en.includes('#'),en.includes('#%'));
  }
  function match(raw,allowed=()=>true){
   for(let end=Math.min(raw.length,300);end>0;end--){
    if(end!==raw.length&&!boundary.test(raw[end]))continue;
    const word=raw.slice(0,end).trimEnd();
    if(boundary.test(word.at(-1)??''))continue;
    const exact=phraseKey(word);
    const amount=word.match(/[-+]?\d+(?:\.\d+)?\s*%?/gu);
    const number=amount?.length===1&&/^[-+]?\d{1,5}(?:\.\d{1,3})?\s*%?$/u.test(amount[0])?amount[0]:null;
    const quantified=number&&phraseKey(word.replace(number,''));
    const matches=new Map();
    for(const id of index.get(exact)?.keys()??[])if(allowed(id))matches.set(id,null);
    if(number)for(const [id,{variable,percent}] of index.get(quantified)??[]){
     if(variable&&(!number.includes('%')||percent)&&allowed(id))
      matches.set(id,Number(number.replace('%','')));
    }
    if(matches.size>1)return {ambiguous:word};
    if(matches.size===1){
     const [[id,min]]=matches;
     return {id,min,rest:raw.slice(word.length)};
    }
   }
   return null;
  }
  return {ids,match};
 }
 const watcherWords=scopedDictionary(__WATCHER_OPTIONS__,{
  'explicit.stat_2753985507':['憎恨基礎暴率','憎恨基礎暴擊率','被憎恨影響時暴擊率','被憎恨影響時基礎暴擊率'],
  'explicit.stat_3765507527':['紀律擊回','被紀律影響時擊中回復能量護盾','被紀律影響時每擊中一個敵人獲得能量護盾'],
 });
 const watcher=item=>['看守之眼',"Watcher's Eye"].includes(wearer(item));
 function exclusive(raw,item){
  const option=passive(raw),stat=forbiddenByItem[wearer(item)];
  const id='explicit.stat_'+stat+'|'+option;
  if(stat&&passiveIds.has(id))return {id,min:null,rest:''};
  return watcher(item)?watcherWords.match(raw):null;
 }
 function exclusiveStat(id,item){
  return passiveIds.has(id)&&passiveIds.get(id)===forbiddenByItem[wearer(item)]||
    watcher(item)&&watcherWords.ids.has(id);
 }
 const scopedOnly=id=>passiveIds.has(id)||watcherWords.ids.has(id);
 function tradeStat({id,min,max}){
  if(id.includes('|')){
   const [base,option]=id.split('|');
   return {id:base,value:{option:Number(option)}};
  }
  const value={...(min!==null?{min}:{}),...(max!==null?{max}:{})};
  return min===null&&max===null?{id}:{id,value};
 }
 function pairedStats(option){
  return {type:'count',value:{min:1},filters:['2460506030','1190333629'].map(id=>({
    id:'explicit.stat_'+id,...(option?{value:{option}}:{})}))};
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
 function clusterDictionary(item,realm){
  if(!item)return [];
  return clusterRows.filter(([id])=>clusterStat(id,item,realm))
   .map(([id,,words])=>({kind:'stat',id,label:words[0]??id,replay:id,words}));
 }

 function clusterMatches(term,item,realm){
  if(!item||!verifies(item,realm,'cluster'))return null;
  return clusterRows.filter(([id,,words])=>clusterStat(id,item,realm)&&
    [id,...words].some(word=>normalize(word)===term))
    .map(([id,,words])=>({id,label:words[0]??id}));
 }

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
 const beltIds=new Set(Object.values(beltAttributes));
 const jewelOnly='implicit.stat_1658498488';
 const implicitRows=__IMPLICIT_OPTIONS__;
 const implicitWords=scopedDictionary(implicitRows,{
  [jewelOnly]:['免疫腐化之血','腐化之血免疫'],
  'implicit.stat_2843100721':['寶石等級','插槽寶石等級'],
  'implicit.stat_2901986750':['全抗','大抗','全元素抗性'],
  'implicit.stat_2923486259':['混抗','混沌抗'],
  'implicit.stat_3372524247':['火抗'],
  'implicit.stat_4220027924':['冰抗'],
  'implicit.stat_1671376347':['電抗'],
 });
 function implicitDictionaryEntry(index,realm){
   const [id,tw,en]=implicitRows[index];
   const label=realm==='tw'?tw:en;
   return {kind:'stat',id,label,alternate:realm==='tw'?en:tw,replay:id===socketLevelId?socketLevelTerm:
    '瓦出 '+label.replace(/[-+]?\s*#%?/gu,'').trim(),words:[tw,en]};
 }
 function vaalStat(id,item,category){
  if(beltIds.has(id))return beltItem(item,category);
  if(id===jewelOnly)return category==='jewel'||/(?:珠寶|jewel)$/iu.test(item?.type??'');
  if(id===socketLevelId&&(beltItem(item,category)||/^(?:accessory\.|jewel|flask|armour\.quiver)/u.test(category??'')||
    /(?:戒指|項鍊|護身符|珠寶|藥劑|箭袋|ring|amulet|jewel|flask|quiver)$/iu.test(item?.type??'')))return false;
  return implicitWords.ids.has(id);
 }
 function vaal(raw,item,category){
  const prefix=raw.match(/^(?:瓦出|瓦爾(?:隱性)?|[污汙]染(?:隱性)?|腐化(?:隱性)?|隱性)\s*/u);
  if(!prefix)return null;
  const word=raw.slice(prefix[0].length);
  if(beltItem(item,category)){
   if(/^(?:撲殺|扑杀|culling strike)(?=$|[\s、，,；;。])/u.test(word))
    return {unsupported:true,message:'腰帶的瓦爾隱性詞綴池沒有撲殺。若要找穢生獵首的顯性撲殺，請明確指定穢生變體。'};
   const match=word.match(/^(?:(\+?\d{1,5})\s*(%)?\s*)?(力量|敏捷|智慧|智力|strength|dexterity|intelligence)(?:\s*(\+?\d{1,5})\s*(%)?)?(?=$|[\s、，,；;。])/u);
   if(match){
    const number=match[1]??match[4],percent=match[2]??match[5];
    if(number&&!percent)return {unsupported:true};
    return {id:beltAttributes[match[3]==='智力'?'智慧':match[3]],min:Number(number??1),rest:word.slice(match[0].length)};
   }
  }
  return implicitWords.match(word,id=>vaalStat(id,item,category))??{unsupported:true};
 }
 return {prepare,find,lockEquipment,verifies,exactIdentities,dictionaryEntry,implicitDictionaryEntry,marketStatus,socketShorthand,socketStat,special,answer,defence,barePair,pairedStats,validPair:option=>option===0||pairedIds.has(option),
   exclusive,exclusiveStat,scopedOnly,tradeStat,clusterStat,clusterMatches,clusterDictionary,isClusterStat:id=>options.has(id),option:id=>options.get(id)===true,vaal,
   vaalStat};
})();
