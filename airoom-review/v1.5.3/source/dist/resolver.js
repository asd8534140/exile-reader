'use strict';
const C=RoomCore;
globalThis.RoomResolver={run(input) {
const {task,rules=[],scoped=[]}=input;
const t=C.create(task.text,task.realm,task.league,task.id,task.expires-1800000);
C.live(t);

function declaration(text) {
 return text.match(/^(.*?)\s*[（(]「([^」]+)」是「([^」]+)」(?:的別名)?[）)]\s*$/su);
}
function verification(task, proposal) {
  if(!proposal || Object.keys(proposal).sort().join(',')!=='kind,target,term')return null;
  // AI may propose an alias. The user's original declaration and the pinned catalog authorize it.
  const declared=declaration(task.text);
  if(!declared || declared[2]!==proposal.term||C.isRetired(proposal.term))return null;
  const catalogue=proposal.kind==='stat'?RoomCatalog.stats:proposal.kind==='category'?RoomCatalog.categories:[];
  const official=catalogue.find(row=>row.id===proposal.target && (row.label===declared[3] || row.words.includes(declared[3])));
  if(!official)return null;
  const evidence={...task,text:declared[1].trim()};
  if(!evidence.text.includes(declared[2]))return null;
  let rule;
  try{rule=C.rule(proposal.term,proposal.kind,proposal.target);}catch{return null;}
  const existing=rules.find(row=>row.t===rule.t);
  if(existing && (existing.k!==rule.k || existing.v!==rule.v))return null;
  const amended=C.parse(evidence,[rule,...rules]);
  const canonical=C.parse({...evidence,text:evidence.text.replaceAll(declared[2],official.label)},rules);
  if(amended?.action!=='trade_search' || JSON.stringify(amended)!==JSON.stringify(canonical))return null;
  return {rule,result:amended};
}

function resultForRange(t, range){
 return {v:1,id:t.id,realm:t.realm,action:'clarify',args:{text:'這個變體的功能藥劑數量為 '+range.min+'–'+range.max+' 瓶。'}};
}
function analyzeNamed(game){
 if(game!=='poe1')return null;
 const named=PoeNamed.analyze(t.text,scoped);
 if(!named)return null;
 const {item,variant}=named.known;
 const trace={known:{item,variant},unknown:named.unknown};
 const result=args=>C.validate(t,{v:1,id:t.id,realm:t.realm,action:'unique_trade',args});
 if(named.invalidRange)return {result:resultForRange(t,named.invalidRange),trace};
 if(input.op==='verify'){
  if(!named.unknown && named.args)return {result:result(named.args),trace};
  const rule=PoeNamed.evidence(named.known,input.proposal);
  if(rule){
   const verified=PoeNamed.analyze(t.text,[rule,...scoped]);
   return {result:result(verified.args),scopedRule:rule,trace};
  }
  return {result:{v:1,id:t.id,realm:t.realm,action:'clarify',
      args:{text:'已辨識物品與變體。「'+named.unknown.slice(0,100)+'」沒有可核對的正式條件。請補充它指的詞綴或數值。'}},trace};
 }
 if(named.args)return {result:result(named.args),trace};
 const record=PoeNamedCatalog.items.find(x=>x.key===item);
 const candidates=(record.variants[variant]?.rolls??[]).map(r=>({
    dimension:r.key,label:r.label,id:r.id,min:r.min,max:r.max,source:r.source
 }));
 const research={unknown:named.unknown,context:{item:record.tw,variant},candidates};
 const prompt='[game:poe1]\n只研究 unknown，不重拆物品或變體。只回 JSON。若足以核對，輸出 v,id,realm,action:"clarify",args:{text:理由},proposal:{dimension,number,suffix}。number 必須取原文。無法確認就不附 proposal。\n'
   +JSON.stringify({id:t.id,realm:t.realm,...research});
 return {prompt,trace,research};
}
function resolve(){
 const text=t.text.normalize('NFKC');
 const game=C.moduleFor(text);
 if(game==='poe2'||game==='torchlight'||/^(編年史|資料)[:：]/u.test(text.trim())){
  if(input.op!=='rules')return {result:C.parse(t,[])};
 }
 if(input.op==='rules')return rules.map(row=>C.rule(row.t,row.k,row.v));
 if(input.op==='proposal'){
  const declared=game==='poe1'&&declaration(t.text);
  if(!declared)return null;
  const candidates=[['stat',RoomCatalog.stats],['category',RoomCatalog.categories]].flatMap(([kind,rows])=>
    rows.filter(r=>r.label===declared[3]||r.words.includes(declared[3])).map(r=>({kind,r})));
  if(candidates.length!==1)return null;
  const [{kind,r}]=candidates;
  const verified=verification(t,{term:declared[2],kind,target:r.id});
  return verified?{...verified,label:r.label}:null;
 }
 if(game==='poe1'&&input.op!=='verify'&&C.isItemText(t.text))return {result:C.parse(t,rules)};
 const named=analyzeNamed(game);
 if(named)return named;
 if(input.op==='verify'){
   const verified=game==='poe1'?verification(t,input.proposal):null;
   if(verified)return verified;
   if(input.proposal)return {result:{v:1,id:t.id,realm:t.realm,action:'clarify',
     args:{text:'這條新詞的對應尚無法驗證。可補充你指的是哪一個正式條件。'}}};
   return {result:C.validate(t,input.reply)};
 }
 let result=null;
 const diagnosis={};
 if(game==='poe1')try{result=C.parse(t,rules,diagnosis);}catch(error){
   if(error.message==='任務已逾時，請重新提交')throw error;
 }
 if(!result&&game==='poe1'){
  const declared=declaration(t.text);
  const known=declared&&rules.find(row=>row.t===declared[2].toLowerCase());
  if(known)result=verification(t,{term:declared[2],kind:known.k,target:known.v})?.result??null;
 }
 if(result)return {result};
 const clarification=C.clarification(t,diagnosis);
 if(clarification)return {clarification,diagnosis};
 if(game==='poe1'){
   const study=RoomResearch.inspect(t,diagnosis,scoped);
   const local=RoomResearch.compile(t,study,new Map());
   const trace={trade:study.known,unknown:study.parts.filter(p=>!p.fixed).map(p=>p.raw).join('、')};
   if(local?.result)return {result:local.result,trace};
   return {study,trace,range:local?.range};
 }
 const request=C.automaticPrompt(t,game,rules,[]);
 const proposal=game==='poe1'?
   '\n如果原文用「（「別名」是「正式名稱」的別名）」明言對應，且別名用在需求內，你可在既有 JSON 外層附 proposal，格式 {"term":"別名","kind":"stat 或 category","target":"已知正式 ID"}。其餘情況不提供 proposal。':'';
 const workerPrompt='[game:'+game+']\n回答下方未能本機解析的需求，若需要額外資料請提問。只輸出 JSON，欄位為 v=1,id,realm,action,args；action 是 answer 或 clarify，args 只含 text。不輸出交易 ID、即時價格或虛構來源。\n'
  +JSON.stringify({id:t.id,realm:t.realm,unknown:t.text});
 return {prompt:request+proposal,workerPrompt,trace:diagnosis.unknown?{unknown:diagnosis.unknown}:undefined};
}
return resolve();
}};
