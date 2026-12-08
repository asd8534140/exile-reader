// Gemini may choose catalogue references. Only the local parser can supply trade arguments.
const STUDIO_GEMINI_TRADE_SYSTEM = [
  "你是流亡黯道台服及國際服官方市集的字典對照員。只選 dictionary 已提供的 key，不能自行生成名稱、詞綴 ID、數值或狀態。",
  '回覆 {"pick":[["原文詞義片段","候選 key"]]}，最多八項。來源只填原文未辨識的詞義，數字及比較詞由本機保留。',
  "狀態是一個獨立篩選類別。沿用 lockedFilters，別把未複製或未污染當成詞綴。",
  '若字典沒有相關項目且 remainingLookups 大於 0，可回 {"l":[["s","關鍵詞"]]}。s 查詞綴、e 查裝備、a 查兩者。',
  "能對照其中一項就直接送出該項。只有完全無法辨識時才回 JSON null。不要反問、輸出 Markdown 或自行生成交易 JSON。",
].join("\n");

const studioPostings = __STUDIO_GEMINI_POSTINGS__;
const studioSocketId = "implicit.stat_2843100721";
const studioCoreTerms = ["Cloak of Flame","Dialla's Malefaction","Svalinn",studioSocketId,
  "pseudo.pseudo_total_life","pseudo.pseudo_total_mana","pseudo.pseudo_total_chaos_resistance",
  "pseudo.pseudo_total_elemental_resistance","pseudo.pseudo_total_fire_resistance","pseudo.pseudo_increased_movement_speed"];
const studioRowReaders=[RoomItems.dictionaryEntry,RoomAffix.dictionaryEntry,RoomItems.implicitDictionaryEntry];

function* studioBigrams(word){
  for(let i=0;i+1<word.length;i++)yield word.slice(i,i+2);
}

function studioRow(index,realm){
  return studioRowReaders[index%3](Math.floor(index/3),realm);
}

function studioRefs(exact){
  return studioPostings["@"+studioResearchKey(exact)]??[];
}

function studioCandidateScore(word,query) {
  if(word===query)return 120;
  if(word.length>=2&&query.includes(word))return 75+Math.min(word.length,20);
  if(query.length>=2&&word.includes(query))return 55+Math.min(query.length,20);
  let score=0;
  for(let i=0;i+1<query.length;i++)if(word.includes(query.slice(i,i+2)))score+=12;
  return score;
}

function studioCandidateTerms(text) {
  return studioResearchKey(text).replace(/\+/gu," ").split(/[^\p{L}]+/u)
    .map(term=>term.replace(/^(?:幫我找|我要找|我要買|想買|瓦出|隱性)/u,"").replace(/(?:最多|至少|以上|以下)$/u,""))
    .filter(term=>term.length>=2).slice(0,8).map(term=>term.slice(0,60));
}

function studioGeminiFailure(task,analysis,code,error){
  return {status:"failed",trace:analysis.trace,
    taskContext:{original:task.text,task:{text:task.text,realm:task.realm,league:task.league}},
    inference:{code,requests:0,costUsd:0,error}};
}

function studioDictionary(task,analysis,requests=[]) {

  const known=analysis.trace?.trade??analysis.study?.known??{};
  const scope=RoomItems.clusterDictionary(known.item,task.realm);
  const cluster=known.item&&RoomItems.verifies(known.item,task.realm,"cluster");
  const vaal=/瓦出|瓦爾|污染|汙染|隱性|腐化|插槽/u.test(task.text)&&known.corrupted!==false;
  const allowed=row=>row.kind!=="stat"||(!cluster?!row.id.startsWith("implicit.")||vaal||row.id===studioSocketId:scope.some(stat=>stat.id===row.id));
  const open=studioUnresolved(analysis);
  const aliases=new Map();
  for(const rule of analysis.knowledge?.rules??[]){
    if(!aliases.has(rule.v))aliases.set(rule.v,[]);
    aliases.get(rule.v).push(rule.t);
  }
  const queries=[...requests,...open.map(query=>({kind:"any",query}))].slice(0,12);
  const found=new Map();
  const include=row=>found.set(row.kind+"|"+row.id,row);
  for(const [field,value] of Object.entries(RoomItems.marketStatus(task.text).filters))
    include({kind:"filter",id:field,label:field,value});
  for(const term of studioCoreTerms)for(const index of studioRefs(term)){
    const row=studioRow(index,task.realm);
    if(allowed(row))include(row);
  }
  // The general commerce categories are small and are already mounted locally.
  const categories=[...RoomCatalog.categories,...RoomHandoff.categories(task.realm)]
    .map(row=>({...row,kind:"category"}));
  for(const {kind,query} of queries){
    const terms=studioCandidateTerms(query);
    const rank=[];
    const refs=new Set(studioRefs(query));
    const lists=terms.flatMap(term=>[...studioBigrams(term)])
      .map(gram=>Object.hasOwn(studioPostings,gram)?studioPostings[gram]:[])
      .filter(rows=>rows.length).sort((a,b)=>a.length-b.length);
    for(const rows of lists){
      for(const index of rows){
        refs.add(index);
        if(refs.size>=160)break;
      }
      if(refs.size>=160)break;
    }
    for(const [id,words] of aliases)if(words.some(word=>terms.some(term=>studioCandidateScore(word,term))))
      for(const index of studioRefs(id))refs.add(index);
    const matches=[...scope,...categories,...[...refs].map(index=>studioRow(index,task.realm))];
    for(const row of matches){
      if(!allowed(row)||kind==="stat"&&row.kind!=="stat"||kind==="equipment"&&row.kind==="stat")continue;
      const words=[row.label,...row.words,...(aliases.get(row.id)??[])].map(studioResearchKey);
      let score=0;
      for(const term of terms)for(const word of words)score=Math.max(score,studioCandidateScore(word,term));
      if(query.trim()===row.id)score=150;
      if(score)rank.push({row,score});
    }
    rank.sort((a,b)=>b.score-a.score);
    for(const {row} of rank.slice(0,4))include(row);
  }
  return [...found.values()].slice(0,28);
}

function studioCandidateEdit(task,analysis,source,target){
  const text=studioResearchKey(task.text),term=studioResearchKey(source);
  const start=text.indexOf(term);
  if(start<0||start!==text.lastIndexOf(term))return null;
  if(target.kind==="filter"){
    return RoomItems.marketStatus(term).filters[target.id]===target.value?{target}:null;
  }
  if(!/^[\p{L}][\p{L} \t]*$/u.test(term)||
    /不要|不含|最多|至少|以上|以下|以內|剛好|排除|(?:^|\s)(?:and|or|not)(?:\s|$)/u.test(term)||
    !studioUnresolved(analysis).some(part=>studioResearchKey(part).includes(term)))return null;
  if((/^[a-z]/u.test(term)&&/[a-z]/u.test(text[start-1]??""))||
    (/[a-z]$/u.test(term)&&/[a-z]/u.test(text[start+term.length]??"")))return null;
  if(target.id.startsWith("implicit.")&&target.replay?.startsWith("瓦出")&&
    !/瓦出|瓦爾|污染|汙染|隱性|腐化|插槽/u.test(text))return null;
  return {start,end:start+term.length,target};
}

function studioCandidateTarget(args,target) {
  if(target.kind==="filter")return args[target.id]===target.value;
  if(target.kind==="stat")return args.stats.some(stat=>stat.id===target.id);
  if(target.kind==="category")return args.category===target.id;
  return args.item?.name===target.item?.name&&args.item?.type===target.item?.type&&!!args.item;
}

function studioCompilePicks(task,analysis,result,options){
  if(!studioResearchFields(result,"pick")||!Array.isArray(result.pick)||!result.pick.length||result.pick.length>8)
    throw new StudioFailure("validation_failed","Gemini 回覆缺少有效的字典選擇。");
  const ranges=[];
  for(const pick of result.pick){
    if(!Array.isArray(pick)||pick.length!==2||!studioResearchText(pick[0],80)||typeof pick[1]!=="string")continue;
    const entry=options.get(pick[1]);
    const edit=entry&&studioCandidateEdit(task,analysis,pick[0],entry);
    if(!edit||ranges.some(previous=>previous.start<edit.end&&edit.start<previous.end))continue;
    ranges.push(edit);
  }
  function replay(edits){
    let text=studioResearchKey(task.text);
    for(const {start,end,target} of [...edits].sort((a,b)=>b.start-a.start)){
      if(start!==undefined)text=text.slice(0,start)+(target.replay??target.label)+text.slice(end);
    }
    const trace={};
    let local;
    try{local=RoomCore.parse({...task,text},analysis.knowledge.rules,trace);}catch{return null;}
    if(trace.statusConflict)return null;
    const args=local?.action==="trade_search"?local.args:{...trace.known,stats:trace.known?.stats??[]};
    if(local?.action!=="trade_search")Object.assign(args,RoomItems.marketStatus(task.text).filters);
    return {args,local,trace};
  }

  let parsed=ranges.length&&replay(ranges);
  if(!parsed)return null;
  const accepted=ranges.filter(({target})=>studioCandidateTarget(parsed.args,target));
  if(!accepted.length)return null;
  if(accepted.length!==ranges.length)parsed=replay(accepted);
  if(!parsed||!accepted.every(({target})=>studioCandidateTarget(parsed.args,target)))return null;
  const reply={v:1,id:task.id,realm:task.realm,action:"trade_search",args:parsed.args};
  if(!studioPreservesSearch(analysis.trace?.trade??analysis.study?.known,reply))return null;
  try{RoomCore.compile(task,reply);}catch{return null;}
  const fragments=parsed.local?.action==="trade_search"?[]:parsed.trace.fragments??parsed.trace.itemSearch?.remaining??
    [parsed.trace.unknown].filter(Boolean);
  return {result:reply,intent:studioLocalIntent(task,analysis),unapplied:[...new Set(fragments)].slice(0,5)};
}

async function studioInferGemini(env,task,analysis,fingerprint,started){
  const deadline=started+STUDIO_TTL;
  const runs=[],options=new Map(),requested=[];
  for(let round=0;round<3;round++){
    const time=deadline-Date.now()-1000;
    if(time<=0||!await studioResearchActive(env,fingerprint))break;
    for(const entry of studioDictionary(task,analysis,requested)){
      if(![...options.values()].some(row=>row.kind===entry.kind&&row.id===entry.id))
        options.set(String(options.size+1),entry);
      if(options.size>=40)break;
    }
    const context=JSON.parse(studioResearchPrompt(task,analysis,analysis.dialogue,[],2-round).split("\n")[1]);
    context.lockedFilters=RoomItems.marketStatus(task.text).filters;
    context.dictionary=[...options].map(([key,{kind,id,label,value,alternate}])=>
      ({key,kind,id,label:label.slice(0,95),alternate:alternate?.slice(0,95),value}));
    if(enc.encode(JSON.stringify(context)).length>10000)
      throw Object.assign(new StudioFailure("request_too_long","查詢與字典資料過長，請縮短需求。"),{studioUsage:studioMergeUsage(runs)});
    try{
      const answer=await callReal(env,"gemini",STUDIO_GEMINI_TRADE_SYSTEM,JSON.stringify(context),STUDIO_RESEARCH_OUTPUT_LIMIT,
        STUDIO_CASE+fingerprint,{studio:true,timeoutMs:Math.min(time,12000),geminiKey:analysis.geminiKey});
      runs.push({...answer.usage,provider:"gemini"});
      if(answer.answer===null)return {verified:{verdict:"uncertain"},usage:studioMergeUsage(runs),which:"gemini"};
      const lookup=studioToolQueries(answer.answer??{});
      if(lookup&&round<2){requested.unshift(...lookup);continue;}
      const verified=studioCompilePicks(task,analysis,answer.answer,options);
      if(!verified)throw new StudioFailure("validation_failed","Gemini 所選條件未能核對，請重試或調整查詢。");
      return {verified,usage:studioMergeUsage(runs),which:"gemini"};
    }catch(error){
      if(error.studioUsage)runs.push({...error.studioUsage,provider:"gemini"});
      error.studioUsage=studioMergeUsage(runs);
      throw error;
    }
  }
  throw Object.assign(new StudioFailure("api_error","Gemini 查詢未完成，可重新解析。"),{studioUsage:studioMergeUsage(runs)});
}
