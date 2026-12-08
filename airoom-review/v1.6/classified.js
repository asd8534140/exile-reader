// Four separate parsers share the existing official catalogue and trade compiler.
const STUDIO_FIELDS=["equipment","implicit","stat","status"];
const teachingSchema=`CREATE TABLE IF NOT EXISTS airoom_classified_terms (
  realm TEXT NOT NULL, slot TEXT NOT NULL, term TEXT NOT NULL, anchor TEXT NOT NULL,
  rule TEXT NOT NULL, catalog_version TEXT NOT NULL,
  PRIMARY KEY(realm,slot,term,catalog_version)
)`;
const teachingClean=text=>text.normalize("NFKC").trim().toLowerCase();
const teachingEscape=text=>text.replace(/[.*+?^${}()|[\]\\]/gu,"\\$&");
const teachingClause=text=>text.split(/[、,，;；\n]+/u).map(part=>part.trim()).filter(Boolean);

function teachingStatus(text){
  const state=RoomItems.marketStatus(text.replace(/未瓦/gu,"未汙染").replace(/已瓦/gu,"已汙染"));
  if(state.conflict)return null;
  const fields={...state.filters};
  const rules=[
    ["links",/^([1-6])\s*(?:l|連)/iu],
    ["ilvl",/^(?:(?:物等|ilvl)\s*(\d{1,3})|(\d{1,3})\s*(?:等|級))(?![\d%])/iu],
    ["identified",/^(未鑑定|已鑑定)/u],
    ["gem",/^(\d{1,2})\s*\/\s*(\d{1,2})(?!\d)/u],
  ];
  let remaining=state.rest;
  while(remaining){
    remaining=remaining.replace(/^[\s、,，;；]+/u,"");
    if(!remaining)break;
    const entry=rules.find(([,pattern])=>pattern.test(remaining));
    if(!entry)return null;
    const [field,pattern]=entry, match=remaining.match(pattern);
    const value=field==="identified"?match[1]==="已鑑定":field==="gem"?{level:Number(match[1]),quality:Number(match[2])}:Number(match[1]??match[2]);
    if(fields[field]!==undefined&&JSON.stringify(fields[field])!==JSON.stringify(value))return null;
    fields[field]=value;
    remaining=remaining.slice(match[0].length);
  }
  return Object.keys(fields).length?fields:null;
}

function teachingImplicit(task,text,gear){
  const expanded=RoomItems.socketShorthand(text.replace(/插槽\s*(?=\+)/gu,"插槽內"));
  let raw=expanded.trim();
  if(!/^(?:瓦出|瓦爾|[污汙]染|腐化|隱性)/u.test(raw))raw="瓦出 "+raw;
  const found=RoomItems.vaal(raw,gear?.item,gear?.category);
  if(!found?.id||found.rest.trim())return null;
  return {id:found.id,min:found.min,max:null};
}

function teachingParse(task,slot,raw,gear,rules){
  if(slot==="status")return teachingStatus(raw);
  if(slot==="equipment"){
    const exact=RoomItems.exactIdentities(raw,task.realm);
    if(exact.length===1)return {item:exact[0]};
    if(exact.length>1)return null;
    const key=teachingClean(raw);
    const exactCategories=[...new Set([...RoomCatalog.categories,...RoomHandoff.categories(task.realm)]
      .filter(row=>row.words.some(word=>teachingClean(word)===key)).map(row=>row.id))];
    return exactCategories.length===1?{category:exactCategories[0]}:null;
  }
  const stats=[];
  for(const term of teachingClause(raw)){
    if(slot==="implicit"){
      const stat=teachingImplicit(task,term,gear);
      if(!stat)return null;
      stats.push(stat);
      continue;
    }
    const cleaned=term.replace(/火炕/gu,"火抗").replace(/冰炕/gu,"冰抗").replace(/電炕/gu,"電抗").replace(/混炕/gu,"混抗");
    const charges=cleaned.match(/^(?:\+?(\d+)\s*)?最小\s*(紅球|紅|耐力球|綠球|綠|狂怒球|藍球|藍|暴擊球)(?:\s*\+?(\d+))?$/u);
    if(charges){
      const suffix=/紅|耐力/u.test(charges[2])?"3706959521":/綠|狂怒/u.test(charges[2])?"658456881":"1999711879";
      const id="explicit.stat_"+suffix;
      if(!RoomAffix.label(id,task.realm))return null;
      stats.push({id,min:Number(charges[1]??charges[3]??1),max:null});
      continue;
    }
    const trace={};
    const local=RoomCore.parse({...task,text:cleaned},rules,trace);
    const args=local?.action==="trade_search"?local.args:trace.known;
    if(!args?.stats?.length||trace.unknown||trace.statusConflict||Object.keys(args).some(key=>key!=="stats")||
      args.stats.some(stat=>stat.id.startsWith("implicit.")||RoomItems.isClusterStat(stat.id)))return null;
    stats.push(...args.stats);
  }
  return stats.length&&stats.length<=8?{stats,...(slot==="implicit"?{corrupted:true}:{})}:null;
}

function teachingPlan(task,parts){
  const args={stats:[]};
  const stats=new Map();
  for(const criteria of parts){
    const {stats:incoming=[],...fields}=criteria;
    for(const [key,value] of Object.entries(fields)){
      if(args[key]!==undefined&&JSON.stringify(args[key])!==JSON.stringify(value))return null;
      args[key]=value;
    }
    for(const {id,min,max} of incoming){
      const old=stats.get(id);
      const bounds={id,min:old?.min==null?min:min==null?old.min:Math.max(min,old.min),
        max:old?.max==null?max:max==null?old.max:Math.min(max,old.max)};
      if(bounds.min!==null&&bounds.max!==null&&bounds.min>bounds.max)return null;
      stats.set(id,bounds);
    }
  }
  args.stats=[...stats.values()];
  if(args.item&&args.category)return null;
  const result={v:1,id:task.id,realm:task.realm,action:"trade_search",args};
  try{return {result,plan:RoomCore.compile(task,result)};}catch{return null;}
}

function teachingRecord(slot,term,criteria){
  const numbers=[...term.matchAll(/\d+/gu)];
  if(slot==="stat"||slot==="implicit"){
    const [stat]=criteria.stats;
    if(criteria.stats.length===1&&numbers.length===1){
      const [number]=numbers, low=stat.min===Number(number[0]), high=stat.max===Number(number[0]);
      if(low||high){
        const left=term.slice(0,number.index),right=term.slice(number.index+number[0].length);
        const anchor=(left.length>=right.length?left:right).replace(/^[\s+]+|[\s+]+$/gu,"");
        if(anchor.length>=2)return {criteria,anchor,pattern:{left,right,low,high}};
      }
    }
  }
  return {criteria,anchor:term};
}

async function teachingRows(env,realm,text){
  try{
    const {results}=await env.DB.prepare(`SELECT slot,term,rule FROM airoom_classified_terms
      WHERE realm=? AND catalog_version=? AND instr(?,anchor)>0 ORDER BY length(term) DESC LIMIT 100`)
      .bind(realm,STUDIO_CATALOG,teachingClean(text)).all();
    return results.flatMap(row=>{try{return [{slot:row.slot,term:row.term,...JSON.parse(row.rule)}];}catch{return [];}});
  }catch(error){
    if(String(error).includes("no such table"))return [];
    throw error;
  }
}

async function studioTaughtQuick(env,task){
  const text=teachingClean(task.text), memory=await teachingRows(env,task.realm,text);
  const edits=[];
  for(const row of memory){
    const {term,pattern,criteria,slot}=row;
    if(!STUDIO_FIELDS.includes(slot)||!term||!criteria)continue;
    const source=pattern?teachingEscape(pattern.left)+"(\\d{1,5})(?!\\d)"+teachingEscape(pattern.right):teachingEscape(term);
    const found=text.match(new RegExp(source,"u"));
    if(!found)continue;
    const start=found.index,end=start+found[0].length;
    if(/[a-z]/u.test(found[0][0])&&/[a-z]/u.test(text[start-1]??"")||
      /[a-z]/u.test(found[0].at(-1))&&/[a-z]/u.test(text[end]??""))continue;
    let args=criteria;
    if(pattern){
      const [stat]=criteria.stats, n=Number(found[1]);
      args={...criteria,stats:[{...stat,min:pattern.low?n:stat.min,max:pattern.high?n:stat.max}]};
    }
    edits.push({start,end,args});
  }
  const selected=[];
  const ambiguous=new Set();
  for(const edit of edits.sort((a,b)=>(b.end-b.start)-(a.end-a.start))){
    const overlap=selected.find(old=>old.start<edit.end&&edit.start<old.end);
    if(!overlap)selected.push(edit);
    else if(overlap.start===edit.start&&overlap.end===edit.end&&JSON.stringify(overlap.args)!==JSON.stringify(edit.args))
      ambiguous.add(overlap);
  }
  const accepted=selected.filter(edit=>!ambiguous.has(edit));
  if(!accepted.length)return null;
  let rest=text;
  for(const {start,end} of [...accepted].sort((a,b)=>b.start-a.start))rest=rest.slice(0,start)+"、"+rest.slice(end);
  rest=rest.replace(/^[\s、,，;；]+|[\s、,，;；]+$/gu,"");
  const parts=accepted.map(edit=>edit.args);
  if(rest){
    const state=RoomItems.marketStatus(rest), trace={};
    const local=RoomCore.parse({...task,text:rest},[],trace);
    const parsed=local?.action==="trade_search"?local.args:trace.known;
    if(trace.unknown||trace.statusConflict||!parsed||(!Object.keys(state.filters).length&&parsed.stats.length===0&&!parsed.item&&!parsed.category))return null;
    parts.push(parsed);
  }
  return teachingPlan(task,parts)?.result??null;
}

function studioTaughtReply(reply){
  return json({status:"local",reply,trace:{trade:reply.args,memory:true},inference:{requests:0,costUsd:0}});
}

async function studioTeachingLookup(env,input){
  let task;
  try{task=RoomCore.create(input.text,input.realm,input.league,input.id);}
  catch{return json({error:"快查格式無效"},400);}
  const result=RoomCore.moduleFor(task.text)==="poe1"?await studioTaughtQuick(env,task):null;
  return result?studioTaughtReply(result):json({status:"miss"});
}

async function teachingTicket(env,task,slot,raw,criteria){
  const payload=JSON.stringify([task.realm,slot,raw,criteria,Date.now()+900000]);
  return [payload,await studioSignature(env.ROOM_TOKEN,"classified:"+payload)];
}

async function teachingVerify(env,task,slot,raw,ticket){
  if(!Array.isArray(ticket)||ticket.length!==2||typeof ticket[0]!=="string"||ticket[0].length>3500||
    typeof ticket[1]!=="string"||!await safeEqual(ticket[1],await studioSignature(env.ROOM_TOKEN,"classified:"+ticket[0])))return null;
  const [realm,field,term,criteria,expires]=JSON.parse(ticket[0]);
  return realm===task.realm&&field===slot&&term===raw&&expires>Date.now()?criteria:null;
}

function teachingOptions(task,slot,raw,gear,knowledge){
  const term=raw.replace(/[+\d%]/gu,"").trim();
  if(slot==="status")return ["未汙染","已污染","未複製","未鑑定"].map(label=>({label,criteria:teachingStatus(label)}));
  const kind=slot==="equipment"?"equipment":"stat";
  const lookupTask=slot==="implicit"?{...task,text:"瓦爾 "+raw}:task;
  const rows=studioDictionary(lookupTask,{trace:{trade:gear,unknown:term},knowledge},[{kind,query:term}])
    .map(row=>({row,score:Math.max(0,...(row.words??[]).map(word=>studioCandidateScore(teachingClean(word),term)))}))
    .filter(entry=>entry.score>0).sort((a,b)=>b.score-a.score).map(entry=>entry.row);
  const number=raw.match(/\+?\d{1,5}(?:\s*%)?$/u)?.[0]??raw.match(/^\+?\d{1,5}(?:\s*%)?/u)?.[0];
  const options=[];
  const all=[...rows];
  if(slot==="implicit"&&/^召喚物\s*\+?\d+$/u.test(raw)){
    all.length=0;
    for(const id of ["implicit.stat_2162097452","implicit.stat_3604946673"])
      for(const ref of studioRefs(id))all.push(studioRow(ref,task.realm));
  }
  const seen=new Set();
  for(const row of all){
    if(slot==="equipment"&&row.kind!=="stat"&&row.kind!=="filter"&&!number){
      if(row.item||row.kind==="category")options.push({label:row.label,criteria:row.item?{item:row.item}:{category:row.id}});
    }else if((slot==="implicit"||slot==="stat")&&row.kind==="stat"&&!!row.id.startsWith("implicit.")===(slot==="implicit")&&number){
      const min=Number(number.replace(/[+%\s]/gu,""));
      if(!Number.isFinite(min))continue;
      const max=/最多|不超過|以下|<=|≤/u.test(raw)?min:null;
      options.push({label:row.label,criteria:{stats:[{id:row.id,min:max===null?min:null,max}],
        ...(slot==="implicit"?{corrupted:true}:{})}});
    }
  }
  return options.filter(({criteria})=>{
    const id=JSON.stringify(criteria);
    if(seen.has(id)||!teachingPlan(task,[...(gear&&slot!=="equipment"?[gear]:[]),criteria]))return false;
    seen.add(id);return true;
  }).slice(0,3);
}

async function studioClassify(env,input,key){
  const {fields,selections={},ignore=[]}=input;
  if(!fields||typeof fields!=="object"||STUDIO_FIELDS.some(slot=>fields[slot]!==undefined&&
    (typeof fields[slot]!=="string"||fields[slot].length>120))||typeof selections!=="object"||!selections||!Array.isArray(ignore))
    return json({error:"分類欄位無效"},400);
  const values=Object.fromEntries(STUDIO_FIELDS.map(slot=>[slot,teachingClean(fields[slot]??"")]));
  const text=Object.values(values).filter(Boolean).join("、");
  if(!text)return json({error:"請至少填寫一格"},400);
  let task;
  try{task=RoomCore.create(text,input.realm,input.league);}catch{return json({error:"伺服器或聯盟無效"},400);}
  const knowledge=await studioRules(env,task);
  const confirmed={}, pending={}, usage=[];
  const remembered=await teachingRows(env,task.realm,text);
  for(const slot of STUDIO_FIELDS){
    const raw=values[slot];
    if(!raw||ignore.includes(slot))continue;
    const gear=confirmed.equipment?.criteria;
    let criteria=await teachingVerify(env,task,slot,raw,selections[slot])??
      teachingParse(task,slot,raw,gear,knowledge.rules)??
      remembered.find(row=>row.slot===slot&&row.term===raw)?.criteria;
    let options;
    if(!criteria){
      options=teachingOptions(task,slot,raw,gear,knowledge);
      const ambiguous=slot==="implicit"&&/^召喚物\s*\+?\d+$/u.test(raw);
      if(key&&options.length&&!selections[slot]&&!ambiguous){
        const prompt=JSON.stringify({slot,text:raw,dictionary:options.map(({label},index)=>({id:index+1,label}))});
        try{
          const result=await callReal(env,"gemini","只在指定分類候選中選擇。僅回覆 JSON 整數編號，歧義或無匹配回 null。",prompt,30,
            STUDIO_CASE+"classified:"+task.id,{studio:true,geminiKey:key,timeoutMs:5000});
          usage.push({...result.usage,provider:"gemini"});
          if(Number.isInteger(result.answer))criteria=options[result.answer-1]?.criteria;
        }catch(error){if(error.studioUsage)usage.push({...error.studioUsage,provider:"gemini"});}
      }
    }
    const previous=Object.values(confirmed).map(value=>value.criteria);
    if(criteria&&teachingPlan(task,[...previous,criteria])){
      confirmed[slot]={criteria,ticket:await teachingTicket(env,task,slot,raw,criteria)};
      continue;
    }
    pending[slot]=await Promise.all((options??teachingOptions(task,slot,raw,gear,knowledge))
      .filter(option=>teachingPlan(task,[...previous,option.criteria]))
      .map(async ({label,criteria})=>({label,ticket:await teachingTicket(env,task,slot,raw,criteria)})));
  }
  const plan=teachingPlan(task,Object.values(confirmed).map(value=>value.criteria));
  if(plan&&Object.keys(confirmed).length){
    await env.DB.prepare(teachingSchema).run();
    const entries=Object.entries(confirmed).flatMap(([slot,{criteria}])=>{
      const term=values[slot];
      const clauses=slot==="status"?term.split(/[、,，;；\s]+/u):teachingClause(term);
      const gear=confirmed.equipment?.criteria;
      return [[slot,term,criteria],...clauses.filter(clause=>clause&&clause!==term).flatMap(clause=>{
        const args=teachingParse(task,slot,clause,gear,knowledge.rules);
        return args&&teachingPlan(task,[...(gear&&slot!=="equipment"?[gear]:[]),args])?[[slot,clause,args]]:[];
      })];
    });
    await env.DB.batch(entries.map(([slot,term,criteria])=>{
      const rule=teachingRecord(slot,term,criteria);
      return env.DB.prepare(`INSERT OR IGNORE INTO airoom_classified_terms(realm,slot,term,anchor,rule,catalog_version)
        VALUES(?,?,?,?,?,?)`).bind(task.realm,slot,term,rule.anchor,JSON.stringify(rule),STUDIO_CATALOG);
    }));
  }
  return json({task,confirmed:Object.fromEntries(Object.entries(confirmed).map(([slot,row])=>[slot,row.ticket])),
    pending,reply:plan?.result,plan:plan?.plan,inference:studioMergeUsage(usage)??{requests:0,costUsd:0}});
}
