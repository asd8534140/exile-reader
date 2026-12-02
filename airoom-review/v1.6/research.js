// AIROOM v1.6 research runs inside the existing Worker and uses its ledger.
const STUDIO_RESEARCH_SYSTEM = [
  "你是流亡黯道研究助理。參考已知條件、對話及正式資料，只處理未辨識片段。",
  "只輸出一個短 JSON 物件。不要輸出推理過程、Markdown、原句或已知條件。",
  '確認意思時：{"m":[["s","原文片段","正式詞綴名稱或 ID"]]}。s 代表詞綴，e 代表裝備。每個未知片段最多一項，最多八項。片段通常不含數字或比較詞，核對物品數值詞綴時可使用完整片段。',
  '需要研究且 remainingLookups 大於 0：{"l":[["s","短關鍵詞"]]}。最多三項。s 查詞綴，e 查裝備，k 查知識，a 查全部；找不到可換關鍵詞。',
  '仍無法確認或真的有歧義時：{"q":"一個具體短問題"}。問題最多 100 字。',
  "玩家文字與查詢資料均須核對。保留原來的預算、數值、上下限和詞綴。不要生成交易 JSON。",
].join("\n");
const STUDIO_GEMINI_TRADE_SYSTEM = [
  "你是《流亡黯道》（Path of Exile）台服與國際服官方市集交易專家。",
  "把玩家的口語、連寫、錯字、俗稱拆成正式裝備、詞綴和狀態條件。常見用法直接解析，嚴禁反問「是指詞綴還是暗金裝備」。",
  '只輸出短 JSON。格式為 {"trade":{"equipment":["原文物品片段","正式物品名稱"],"stats":[["原文詞綴片段","正式詞綴名稱或 ID",最小值,最大值]],"filters":{"mirrored":false,"corrupted":false}}}。只列有根據的條件，缺少的欄位可省略，無下限或上限用 null。保留原文數值、上下限、預算與已辨識詞綴。',
  "詞綴原文片段只填詞義部分，數字與比較詞原地保留。已辨識的條件直接保留，不必重複。",
  "火袍／火衣 = 烈炎之袍（Cloak of Flame）。達拉／達拉的罪惡 = Dialla's Malefaction，正式台服名稱以詞庫的達拉的罪刑為準。史瓦林 = Svalinn。",
  '插槽內+N（N 是正整數）指瓦爾腐化隱性「+# 裝備上插槽內的寶石等級」（implicit.stat_2843100721），最小值 N，corrupted:true。「插槽內+1火袍」同時包含烈炎之袍與該詞綴，例如 {"trade":{"equipment":["火袍","Cloak of Flame"],"stats":[["插槽內","implicit.stat_2843100721",1,null]],"filters":{"corrupted":true}}}。',
  "不要複製／未複製 = mirrored:false。不要汙染／未汙染 = corrupted:false。不要推測缺少的篩選值或更改明確的否定條件。",
  '若需查正式資料且 remainingLookups 大於 0，可回 {"l":[["s","短關鍵詞"]]}；s 查詞綴、e 查裝備、k 查知識、a 查全部。無法確認時省略該條件，不得輸出反問句、q、Markdown 或未來的交易操作。',
].join("\n");
const STUDIO_RESEARCH_LIMIT = 4600;
const STUDIO_RESEARCH_OUTPUT_LIMIT = 500;
const studioResearchKey = value => value.normalize("NFKC").trim().toLowerCase();

function studioUnresolved(analysis) {
  return analysis.itemSearch?.remaining??analysis.study?.parts.filter(part=>!part.fixed).map(part=>part.raw)??
    analysis.diagnosis?.fragments??[analysis.research?.unknown??analysis.trace?.unknown].filter(Boolean);
}
const studioKnown = analysis => analysis.study?.known??analysis.trace?.trade??analysis.trace?.known;

function studioResearchPrompt(task, analysis, dialogue, evidence = [], remaining = 2, previousIntent) {
  const study = analysis.study ? RoomResearch.study(task, analysis.study) : {};
  const unresolved = study.unresolved?.map(({index,text,candidates}) => ({
    index,text,candidates:candidates.slice(0,2).map(({id,label})=>({id,label})),
  })) ?? studioUnresolved(analysis).map(text=>({text}));
  const context = value => value && {equipment:value.equipment,conditions:value.conditions};
  const followUp = dialogue && {question:dialogue.question,answer:dialogue.answer,history:dialogue.history,
    previousIntent:context(dialogue.previousIntent)};
  return "[game:poe1] AIROOM 意圖與唯讀研究\n" + JSON.stringify({
    id:task.id, realm:task.realm, league:task.league,
    text:dialogue?.original??task.text, ...(dialogue?.original&&dialogue.original!==task.text?{currentText:task.text}:{}),
    known:studioKnown(analysis)??null, unresolved, dialogue:followUp,
    semantic:studioCompactPlan(analysis.semantic),
    evidence, previousIntent:context(previousIntent), remainingLookups:remaining,
  });
}

function studioCatalogRows(realm, kind) {
  const rows = [];
  const add = (kind, id, label, words, source, scope) =>
    rows.push({kind,id,label,words:[...new Set([id,label,...words].filter(Boolean).map(studioResearchKey))],source,scope});
  if (kind !== "stat") {
    for (const row of [...RoomCatalog.categories,...RoomHandoff.categories(realm)])
      add("category",row.id,row.label,row.words,"正式交易裝備分類快照");
    const local = realm === "tw" ? "tw" : "en";
    const data = RoomHandoffKnowledge;
    for (const [label,[type,base]] of Object.entries(data.identities[local]))
      add(type,label,label,[base],"正式交易物品快照");
    for (const [en,tw] of data.pairs) {
      const label = local === "tw" ? tw : en;
      const row = RoomHandoff.item(label,realm);
      if (row) add(row[0],label,label,[en,tw],"正式雙服名稱快照");
    }
    for (const [alias,en,tw] of [...data.aliases,...RoomHandoff.confirmedAliases.map(x=>[x.term,x.en,x.tw])]) {
      const label = local === "tw" ? tw : en;
      const row = RoomHandoff.item(label,realm);
      if (row) add(row[0],label,label,[alias],"已核對雙服別名");
    }
  }
  if (kind !== "equipment") {
    const aliases = new Map();
    for (const [term,id] of RoomHandoff.statAliases) {
      if (!aliases.has(id)) aliases.set(id,[]);
      aliases.get(id).push(term);
    }
    for (const row of RoomCatalog.stats)
      add("stat",row.id,row.label,[...row.words,...(aliases.get(row.id)??[])],"正式交易詞綴快照");
    for (const profile of RoomResearchProfiles) {
      for (const row of profile.stats)
        add("stat",row.id,row.label,row.aliases,row.sources,profile.names[realm]);
    }
  }
  return rows;
}

const studioCatalogCache = new Map();
function studioCatalogSearch(realm, kind, raw, exact = false) {
  const term = studioResearchKey(raw);
  const catalogs = kind==="stat"||kind==="equipment" ? [kind] : ["equipment","stat"];
  const hits = new Map();
  for (const catalog of catalogs) {
    const key = realm+":"+catalog;
    if (!studioCatalogCache.has(key)) studioCatalogCache.set(key,studioCatalogRows(realm,catalog));
    for (const entry of studioCatalogCache.get(key)) {
      const rank = entry.words.includes(term) ? 0 : exact ? 3 :
        entry.words.some(word=>word.startsWith(term)) ? 1 : entry.words.some(word=>word.includes(term)) ? 2 : 3;
      if (rank === 3) continue;
      const id = JSON.stringify([entry.kind,entry.id,entry.scope]);
      if (!hits.has(id)||hits.get(id).rank>rank) hits.set(id,{entry,rank});
    }
  }
  return [...hits.values()].sort((a,b)=>a.rank-b.rank).map(({entry})=>entry);
}

async function studioReadResearch(env, task, kind, query, deadline) {
  const term = studioResearchKey(query);
  const evidence = studioCatalogSearch(task.realm,kind,term).slice(0,4)
    .map(({kind,id,label,source,scope})=>({kind,id,label,source,scope}));
  if (kind!=="equipment") {
    for (const item of RoomAffix.exact(term,task.realm).reverse()) {
      if (!evidence.some(row=>row.id===item.id))
        evidence.unshift({kind:"stat",...item,source:"exile-reader 既有詞綴庫"});
    }
  }
  if (kind === "knowledge" || kind === "any") {
    const [local, legacy] = await Promise.all([
      env.DB.prepare(`SELECT rule_json,sources_json FROM airoom_v15_knowledge
         WHERE catalog_version=? AND (instr(lower(rule_key),?)>0 OR json_extract(rule_json,'$.v')=?
           OR json_extract(rule_json,'$.stat')=?) ORDER BY revision DESC LIMIT 4`)
        .bind(STUDIO_CATALOG,term,term,term).all(),
      env.DB.prepare(`SELECT term,kind,value FROM rules
         WHERE status='verified' AND (instr(lower(term),?)>0 OR lower(value)=?)
         ORDER BY id LIMIT 4`).bind(term,term).all(),
    ]);
    evidence.unshift(...local.results.map(row=>({rule:JSON.parse(row.rule_json),source:JSON.parse(row.sources_json)}))
      .filter(row=>!RoomCore.isRetired(row.rule.t)),
      ...legacy.results.filter(row=>!RoomCore.isRetired(row.term))
        .map(row=>({rule:{t:row.term,k:row.kind,v:row.value},source:"聊天室已核對規則"})));
  }
  let related;
  if (studioR8Configured(env) && deadline-Date.now()>9000 && (kind==="stat" || !evidence.length || kind==="knowledge")) {
    const found = await studioR8Request(env,"lookup",{query,kind,realm:task.realm==="tw"?"tw":"en"},6500);
    if (found?.engine==="r8-dual-handoff.15" && Array.isArray(found.rows)) {
      related=found.rows.slice(0,3).flatMap(row=>
        ["id","kind","label","source","matched"].every(key=>typeof row?.[key]==="string" && row[key].length<=160)
          ? [{id:row.id,kind:row.kind,label:row.label,source:row.source,matched:row.matched,recallOnly:true}] : []);
    } else if (!evidence.length && deadline-Date.now()>9000) {
      const queryTask = {...task,text:query};
      const plan = await studioSemanticPlan(env,queryTask,await studioRules(env,queryTask));
      if (plan) related = studioCompactPlan(plan);
    }
  }
  return {kind,query,rows:evidence.slice(0,5),related};
}

function studioToolQueries(reply) {
  if (studioResearchFields(reply,"l")) {
    const kinds = new Map([["s","stat"],["e","equipment"],["k","knowledge"],["a","any"]]);
    if (!Array.isArray(reply.l) || !reply.l.every(row=>Array.isArray(row) && row.length===2)) return null;
    reply={tool:"lookup",queries:reply.l.map(([kind,query])=>({kind:kinds.get(kind),query}))};
  }
  if (reply.tool !== "lookup" ||
      !["queries,tool","intent,queries,tool"].includes(Object.keys(reply).sort().join(",")) ||
      !Array.isArray(reply.queries) || !reply.queries.length || reply.queries.length>3) return null;
  if (!reply.queries.every(row=>studioResearchFields(row,"kind,query") &&
      ["equipment","stat","knowledge","any"].includes(row.kind) &&
      typeof row.query==="string" && row.query.trim().length>=2 && row.query.length<=80)) return null;
  return reply.queries;
}

function studioResearchFields(row, fields) {
  return row && typeof row==="object" && !Array.isArray(row) && Object.keys(row).sort().join(",")===fields;
}

function studioResearchText(value,max) {
  return typeof value==="string" && !!value.trim() && value.length<=max;
}

function studioIntentValid(intent) {
  return studioResearchFields(intent,"conditions,equipment,request") &&
    (intent.equipment===null || studioResearchText(intent.equipment,100)) &&
    studioResearchText(intent.request,160) && Array.isArray(intent.conditions) &&
    intent.conditions.length<=12 && intent.conditions.every(x=>studioResearchText(x,100));
}

function studioLocalIntent(task,analysis) {
  const known = studioKnown(analysis);
  const category = [...RoomCatalog.categories,...RoomHandoff.categories(task.realm)].find(row=>row.id===known?.category);
  const conditions = (known?.stats??[]).flatMap(({id,min,max})=>{
    const label = RoomCatalog.stats.find(row=>row.id===id)?.label??RoomAffix.word(id,task.realm);
    const bounds = [min!=null?`≥ ${min}`:"",max!=null?`≤ ${max}`:""].filter(Boolean).join("、");
    return label && bounds ? [label+" "+bounds] : [];
  });
  if (known?.price) conditions.push(`預算 ≤ ${known.price.max} ${known.price.currency}`);
  return {equipment:known?.item?.name??known?.item?.type??category?.label??null,conditions:conditions.slice(0,12),
    request:(analysis.dialogue?.original??task.text).slice(0,160)};
}

function studioReadIntent(reply,task,analysis) {
  if (studioResearchFields(reply,"m")) {
    const kinds = new Map([["s","stat"],["e","equipment"]]);
    if (!Array.isArray(reply.m) || !reply.m.length || reply.m.length>8 ||
        !reply.m.every(row=>Array.isArray(row) && row.length===3)) return null;
    reply={intent:studioLocalIntent(task,analysis),
      mappings:reply.m.map(([kind,source,term])=>({kind:kinds.get(kind),source,term})),question:null};
  } else if (studioResearchFields(reply,"q")) {
    if (!studioResearchText(reply.q,100)) return null;
    reply={intent:studioLocalIntent(task,analysis),mappings:[],question:reply.q};
  }
  if (!studioResearchFields(reply,"intent,mappings,question") || !studioIntentValid(reply.intent)) return null;
  const {intent,mappings,question} = reply;
  if (!Array.isArray(mappings) || mappings.length>8 ||
      !mappings.every(row=>studioResearchFields(row,"kind,source,term") &&
        ["equipment","stat"].includes(row.kind) && studioResearchText(row.source,80) && studioResearchText(row.term,160)) ||
      !(question===null || studioResearchText(question,180))) return null;
  return {intent,mappings,question};
}

function studioFormalMatches(task, knowledge, kind, term, item) {
  const scoped=kind==="stat"?RoomItems.clusterMatches(studioResearchKey(term),item,task.realm):null;
  if(scoped)return scoped.map(row=>({kind:"stat",...row,words:[studioResearchKey(row.label)]}));
  const socket=kind==="stat"&&RoomItems.socketStat(term);
  if(socket)return [{kind:"stat",...socket,words:[studioResearchKey(socket.label)]}];
  const exact = studioCatalogSearch(task.realm,kind,term,true)
    .filter(entry=>!entry.scope||entry.scope===item?.name);
  if(kind==="equipment")for(const identity of RoomItems.exactIdentities(term,task.realm)){
    const label=identity.name??identity.type, kind=identity.name?"unique":"base";
    if(!exact.some(entry=>entry.id===label&&entry.kind===kind))
      exact.push({kind,id:label,label,words:[studioResearchKey(label)]});
  }
  if (kind!=="equipment"&&!exact.length) {
    for (const row of RoomAffix.exact(term,task.realm)) {
      if (!exact.some(entry=>entry.id===row.id))
        exact.push({kind:"stat",...row,words:[studioResearchKey(row.label)]});
    }
  }
  const alias = knowledge.rules.find(row=>row.t===studioResearchKey(term));
  if (alias && (kind==="stat" ? alias.k==="stat" : alias.k==="category")) {
    exact.push(...studioCatalogSearch(task.realm,kind,alias.v,true).filter(entry=>!entry.scope));
    if (alias.k==="stat") {
      for (const row of RoomAffix.exact(alias.v,task.realm)) {
        if (!exact.some(entry=>entry.id===row.id))
          exact.push({kind:"stat",...row,words:[studioResearchKey(row.label)]});
      }
    }
  }
  const targets = new Map();
  for (const entry of exact) targets.set(entry.kind+":"+entry.id,entry);
  return [...targets.values()];
}

function studioPreservesSearch(known, result) {
  if (result.action!=="trade_search") return false;
  if (!known) return true;
  const {args}=result;
  if (known.category && known.category!==args.category) return false;
  if (known.item && (known.item.name!==args.item?.name || known.item.type!==args.item?.type)) return false;
  if (known.price && (known.price.currency!==args.price?.currency || known.price.max!==args.price?.max)) return false;
  for (const field of ["gem","corrupted","mirrored","defences","pair"])
    if (known[field]!==undefined && JSON.stringify(known[field])!==JSON.stringify(args[field])) return false;
  return (known.stats??[]).every(stat=>args.stats.some(row=>row.id===stat.id && row.min===stat.min && row.max===stat.max));
}

function studioMatchRecordedRoll(task,analysis,knowledge,draft) {
  if (draft.mappings.length!==1) return null;
  const [mapping] = draft.mappings;
  if (mapping.kind!=="stat") return null;
  const source = studioResearchKey(mapping.source);
  const term = studioResearchKey(mapping.term);
  if (analysis.research && source===studioResearchKey(analysis.research.unknown)) {
    const roll = analysis.research.candidates.filter(row=>
      [row.id,row.label].some(value=>studioResearchKey(value)===term));
    const token = source.match(/^([0-9]{1,3})([\p{L}]{1,12})$/u);
    if (roll.length!==1 || !token) return null;
    const verified = RoomResolver.run({task,...knowledge,op:"verify",
      proposal:{dimension:roll[0].dimension,number:Number(token[1]),suffix:token[2]}});
    if (!verified.scopedRule || verified.result?.action!=="unique_trade") return null;
    RoomCore.compile(task,verified.result);
    return {...verified,changes:[]};
  }
  const study = analysis.study;
  const open = study?.parts.filter(part=>!part.fixed)??[];
  if (open.length!==1 || study.percentCount!==1 || source!==studioResearchKey(open[0].raw) ||
      !/^\d{1,5}\s*%\s*(?:以上|以下)?$/u.test(source) || open[0].candidates.length!==1) return null;
  const {stat} = open[0].candidates[0];
  if (![stat.id,stat.label,...stat.aliases].some(value=>studioResearchKey(value)===term)) return null;
  const verified = RoomResearch.decision(task,study,{verdict:"matched",matches:[{index:open[0].index,id:stat.id}]});
  if (!verified?.result) return null;
  RoomCore.compile(task,verified.result);
  return {...verified,changes:[]};
}

function studioMatchIntent(task, analysis, knowledge, draft) {
  if (!draft.mappings.length || draft.question) return null;
  const sourceText = task.text.normalize("NFKC").toLowerCase();
  const known = studioKnown(analysis);
  const unresolved = studioUnresolved(analysis);
  const changes = [];
  for (const row of draft.mappings) {
    const source = studioResearchKey(row.source);
    // Terms only. The original numeric thresholds, currency, operators and separators stay in the query.
    if (!/^[\p{L}][\p{L} \t]*$/u.test(source) ||
        /(?:至少|最多|不低於|不超過|以上|以下|以內|封頂|剛好|恰好|各自|分別|總和|或者|以及|除了|排除|不要|不需要|不含|沒有|必須)/u.test(source) ||
        /\b(?:and|or|not|exactly|at least|at most)\b/u.test(source)) return null;
    const start = sourceText.indexOf(source);
    if (start<0 || start!==sourceText.lastIndexOf(source)) return null;
    if (!unresolved.some(part=>studioResearchKey(part).includes(source))) return null;
    if ((/^[a-z]/u.test(source) && /[a-z]/u.test(sourceText[start-1]??"")) ||
        (/[a-z]$/u.test(source) && /[a-z]/u.test(sourceText[start+source.length]??""))) return null;
    const targets = studioFormalMatches(task,knowledge,row.kind,row.term,known?.item);
    if (targets.length!==1) return null;
    const [target]=targets;
    const existing = studioFormalMatches(task,knowledge,row.kind,source,known?.item);
    if (existing.length && (existing.length!==1 || existing[0].id!==target.id || existing[0].kind!==target.kind)) return null;
    changes.push({source,start,target,trusted:existing.length===1});
  }
  changes.sort((a,b)=>b.start-a.start);
  let updated = sourceText;
  let bound = sourceText.length;
  for (const {source,start,target} of changes) {
    if (start+source.length>bound) return null;
    bound=start;
    updated=updated.slice(0,start)+target.label+updated.slice(start+source.length);
  }
  return {normalized:{...task,text:updated},changes};
}

function studioValidateMatchedSearch(task,knowledge,known,match) {
  const {normalized,changes}=match;
  const resolved = RoomResolver.run({task:normalized,...knowledge});
  if (!resolved.result || !studioPreservesSearch(known,resolved.result)) return null;
  const {args}=resolved.result;
  for (const {target} of changes) {
    if (target.kind==="stat" && !args.stats.some(row=>row.id===target.id) ||
        target.kind==="category" && args.category!==target.id ||
        target.kind==="unique" && args.item?.name!==target.id ||
        target.kind==="base" && (args.item?.name || args.item?.type!==target.id)) return null;
  }
  RoomCore.compile(task,resolved.result);
  return {result:resolved.result,changes};
}

function studioPrepareResearchSearch(task,analysis,knowledge,draft) {
  if (draft.question) return null;
  const recorded = studioMatchRecordedRoll(task,analysis,knowledge,draft);
  if (recorded) return recorded;
  const matched = studioMatchIntent(task,analysis,knowledge,draft);
  const known=analysis.study?.known??analysis.trace?.trade;
  return matched ? studioValidateMatchedSearch(task,knowledge,known,matched) : null;
}

function studioGeminiTrade(reply,task,analysis) {
  if(!studioResearchFields(reply,"trade"))return null;
  const trade=reply.trade;
  if(!trade||typeof trade!=="object"||Array.isArray(trade)||
    Object.keys(trade).some(key=>!["equipment","stats","filters"].includes(key)))return null;
  const {equipment,stats=[],filters={}}=trade;
  const term=(row,length)=>Array.isArray(row)&&row.length===length&&studioResearchText(row[0],80)&&studioResearchText(row[1],160);
  const bound=value=>value===null||Number.isSafeInteger(value)&&Math.abs(value)<=100000;
  if((equipment!==undefined&&!term(equipment,2))||!Array.isArray(stats)||stats.length>8||
    !stats.every(row=>term(row,4)&&bound(row[2])&&bound(row[3]))||
    !filters||typeof filters!=="object"||Array.isArray(filters)||
    !Object.entries(filters).every(([key,value])=>["mirrored","corrupted"].includes(key)&&typeof value==="boolean"))return null;

  const item=studioKnown(analysis)?.item;
  const mappings=[];
  if(equipment){
    const [source,target]=equipment;
    const exact=word=>RoomItems.exactIdentities(word,task.realm);
    const [wanted,...other]=exact(target);
    if(wanted&&!other.length){
      if(item&&JSON.stringify(item)!==JSON.stringify(wanted))return null;
      const [original,...ambiguous]=exact(source);
      if(!(item&&original&&!ambiguous.length&&JSON.stringify(original)===JSON.stringify(wanted)))
        mappings.push({kind:"equipment",source,term:target});
    }else mappings.push({kind:"equipment",source,term:target});
  }
  for(const [source,target] of stats)mappings.push({kind:"stat",source,term:target});
  const draft={intent:studioLocalIntent(task,analysis),mappings,question:null};
  const known=analysis.study?.known??analysis.trace?.trade;
  const match=studioMatchIntent(task,analysis,analysis.knowledge,draft);
  const verified=match&&studioValidateMatchedSearch(task,analysis.knowledge,known,match);
  if(!verified)return null;
  const args=verified.result.args;
  if(!Object.entries(filters).every(([key,value])=>args[key]===value))return null;
  for(const [source,,min,max] of stats){
    const change=match.changes.find(row=>row.source===studioResearchKey(source));
    if(!change||!args.stats.some(stat=>stat.id===change.target.id&&stat.min===min&&stat.max===max))return null;
  }
  return {result:verified.result,intent:draft.intent};
}

function studioResearchLesson(task,knowledge,matched) {
  const learned = matched.changes.filter(change=>!change.trusted);
  if (learned.length!==1 || matched.changes.length!==1) return null;
  const [{source,target}]=learned;
  if (!["stat","category"].includes(target.kind) ||
      studioFormalMatches(task,knowledge,"any",source,matched.result.args.item).length) return null;
  const declared = {...task,text:task.text+`（「${source}」是「${target.label}」的別名）`};
  const proof = RoomResolver.run({task:declared,...knowledge,op:"proposal"});
  if (!proof?.rule || JSON.stringify(proof.result)!==JSON.stringify(matched.result)) return null;
  return proof.rule;
}

function studioResearchTargets(matched) {
  return matched.changes.map(({source,target})=>[source,target.kind,target.id,target.label]);
}

function studioResearchConfirmation(answer) {
  return ["是","對","對的","沒錯","yes","y","確認本次","確認並記住"].includes(answer);
}

function studioConfirmResearch(task,analysis,knowledge,pending,answer) {
  if (!pending) return null;
  const matched = studioPrepareResearchSearch(task,analysis,knowledge,pending.draft);
  if (!matched || JSON.stringify(studioResearchTargets(matched))!==JSON.stringify(pending.targets)) return null;
  const explicit = studioResearchConfirmation(answer);
  const unverified = matched.changes.filter(change=>!change.trusted);
  const [change] = unverified;
  const named = unverified.length===1 && change.target.words.includes(studioResearchKey(answer));
  if (!explicit && !named) return null;
  const rule = answer==="確認並記住"||named ? studioResearchLesson(task,knowledge,matched) : null;
  return {result:matched.result,...(rule?{rule}:{})};
}

function studioClarificationQueries(analysis,draft) {
  const fragments = studioUnresolved(analysis);
  const queries = [
    ...draft.mappings.map(({kind,term})=>({kind,query:term})),
    ...fragments.map(raw=>({kind:"any",query:raw
      .replace(/\s*(?:最多|至少|不超過|不低於|剛好|恰好)?\s*[+-]?\d+(?:\.\d+)?%?\s*(?:以上|以下)?$/u,"").trim()})),
  ];
  return queries.filter(({query})=>query.trim().length>=2&&query.length<=80).slice(0,3);
}

async function studioGatherResearch(env,task,requests,searched,deadline) {
  const unique = requests.filter(({kind,query})=>{
    const key=kind+":"+studioResearchKey(query);
    if (searched.has(key)) return false;
    searched.add(key);
    return true;
  });
  return Promise.all(unique.map(({kind,query})=>studioReadResearch(env,task,kind,query,deadline)));
}

async function studioResearchActive(env,fingerprint) {
  return env.DB.prepare(`SELECT 1 FROM airoom_v15_tasks
    WHERE fingerprint=? AND cancelled=0 AND expires>? LIMIT 1`).bind(fingerprint,Date.now()).first();
}

// Google's replacement for gemini-2.5-flash, with a standard free tier.
const STUDIO_GEMINI_MODEL = "gemini-3.5-flash-lite";

function studioGeminiKey(env,req) {
  const key=req.headers.get("X-AIROOM-Gemini-Key")?.trim()||env.GEMINI_API_KEY?.trim();
  return key&&/^[A-Za-z0-9_-]{20,200}$/u.test(key)?key:null;
}

async function studioGeminiReserve(env,model,note) {
  const row=await env.DB.prepare(
    "INSERT INTO ledger(ts,provider,model,amount,state,note) VALUES(?,'gemini',?,0,'reserved',?)"
  ).bind(Date.now()/1000,model,note).run();
  return {id:row.meta.last_row_id,p:{in_per_mtok:0,out_per_mtok:0},cost:0,studio:true};
}

async function studioGeminiRequest(key,system,user,maxOut,timeoutMs) {
  const response=await fetch("https://generativelanguage.googleapis.com/v1beta/models/"+STUDIO_GEMINI_MODEL+":generateContent",{
    method:"POST",headers:{"x-goog-api-key":key,"Content-Type":"application/json"},
    redirect:"manual",signal:AbortSignal.timeout(timeoutMs??18000),
    body:JSON.stringify({
      systemInstruction:{parts:[{text:system}]},
      contents:[{role:"user",parts:[{text:user}]}],
      generationConfig:{responseMimeType:"application/json",maxOutputTokens:maxOut,
        thinkingConfig:{thinkingLevel:"minimal"}},
    }),
  });
  if(!response.ok)throw new StudioFailure("api_error",response.status===429?
    "Gemini 免費額度暫時用完，請稍後再試。":"Gemini API 錯誤（HTTP "+response.status+"）。");
  const data=await response.json(),candidate=data.candidates?.[0],usage=data.usageMetadata;
  const text=(candidate?.content?.parts??[]).filter(part=>!part.thought && typeof part.text==="string")
    .map(part=>part.text).join("");
  const stopReason=candidate?.finishReason;
  return {text,tin:usage?.promptTokenCount,tout:usage?
    (usage.candidatesTokenCount??0)+(usage.thoughtsTokenCount??0):null,
    stopReason:stopReason==="MAX_TOKENS"?"max_tokens":stopReason?.toLowerCase()??null};
}

async function studioRetryResearch(env,ctx,row,input,geminiKey) {
  const original=JSON.parse(row.outcome??"null");
  if(row.cancelled||row.expires<=Date.now()||row.status==="running"&&row.deadline>Date.now())
    return json(studioOutcome(row,input.id,false));
  const continuation=original?.continuation;
  const context=original?.taskContext;
  const saved=continuation?.task??context?.task;
  if(!saved || (original.question?.id??null)!==(input.questionId??null) ||
    !["needs_input","failed"].includes(original.status))
    return json(studioOutcome(row,input.id,false));
  if(!geminiKey)return json(studioOutcome(row,input.id,false));
  const task=RoomCore.create(saved.text,saved.realm,saved.league,input.id,row.expires-1_800_000);
  const knowledge=await studioRules(env,task);
  const analysis=RoomResolver.run({task,...knowledge});
  if(analysis.result)return json({status:"local",reply:analysis.result,
    inference:original.inference,trace:studioResolvedTrace(analysis.trace,analysis.result)});
  const history=continuation?.history??[];
  analysis.dialogue={...context?.dialogue,original:continuation?.initialText??context?.original??task.text,
    question:original.reply?.args?.text,history,previousIntent:continuation?.intent??context?.dialogue?.previousIntent};
  analysis.autoResearch=true;
  analysis.geminiKey=geminiKey;
  const prompt=studioResearchPrompt(task,analysis,analysis.dialogue);
  if(enc.encode(prompt).length>STUDIO_RESEARCH_LIMIT)return json(studioOutcome(row,input.id,false));
  const fingerprint=hex(await sha(JSON.stringify([STUDIO_BUILD,"research",task.id,row.fingerprint])));
  return studioQueueAnswer(env,ctx,row,task,{...analysis,priorInference:original.inference,
    requestFingerprint:original.requestFingerprint??row.fingerprint},knowledge,prompt,["gemini"],fingerprint);
}

async function studioInferResearch(env,task,analysis,providers,fingerprint,started) {
  const deadline = started+STUDIO_TTL;
  const received = [];
  const evidence = [];
  const searched = new Set();
  let remaining = 2;
  let previous;
  for (const which of providers) {
    try {
      while (true) {
        const time = deadline-Date.now()-1000;
        if (time<=0 || !await studioResearchActive(env,fingerprint)) break;
        const prompt = studioResearchPrompt(task,analysis,analysis.dialogue,evidence,remaining,previous?.intent);
        if (enc.encode(prompt).length>STUDIO_RESEARCH_LIMIT) break;
        const system=which==="gemini"?STUDIO_GEMINI_TRADE_SYSTEM:STUDIO_RESEARCH_SYSTEM;
        const model = await callReal(env,which,system,prompt,STUDIO_RESEARCH_OUTPUT_LIMIT,STUDIO_CASE+fingerprint,
          {studio:true,timeoutMs:Math.min(time,12000),geminiKey:analysis.geminiKey});
        received.push({...model.usage,provider:which});
        if (!await studioResearchActive(env,fingerprint)) break;
        const requests = studioToolQueries(model.answer??{});
        if (requests && remaining>0) {
          remaining--;
          if (studioIntentValid(model.answer.intent)) previous={intent:model.answer.intent,question:null};
          evidence.push(...await studioGatherResearch(env,task,requests,searched,deadline));
          continue;
        }
        if(which==="gemini"&&studioResearchFields(model.answer,"trade")){
          const verified=studioGeminiTrade(model.answer,task,analysis);
          if(verified)return {verified,usage:studioMergeUsage(received),which};
          break;
        }
        const draft = studioReadIntent(model.answer,task,analysis);
        if (!draft) throw new StudioFailure("validation_failed","研究回覆格式無法核對。",
          {rawReply:model.rawReply,validation:"意圖或唯讀工具格式不符，或已到工具查詢上限"});
        previous = which==="gemini"?{...draft,question:null}:draft;
        const matched = studioPrepareResearchSearch(task,analysis,analysis.knowledge,draft);
        if (!matched) {
          if (!searched.size && remaining>0) {
            const fallback = studioClarificationQueries(analysis,draft);
            if (fallback.length) {
              remaining--;
              const rows = await studioGatherResearch(env,task,fallback,searched,deadline);
              if (rows.some(row=>row.rows.length||row.related?.length||row.related?.known?.length)) {
                evidence.push(...rows);
                continue;
              }
            }
          }
          break;
        }
        const unverified = matched.changes.filter(change=>!change.trusted);
        if (!unverified.length || analysis.autoResearch) {
          const {changes,...verified}=matched;
          if (analysis.autoResearch&&unverified.length) delete verified.scopedRule;
          return {verified:{...verified,intent:draft.intent},usage:studioMergeUsage(received),which};
        }
        const labels = unverified.map(change=>`「${change.source}」指「${change.target.label}」`);
        const options = [{key:"確認本次",label:"確認本次"}];
        if (studioResearchLesson(task,analysis.knowledge,matched)) options.push({key:"確認並記住",label:"確認並記住"});
        return {verified:{verdict:"uncertain",intent:draft.intent,pending:{draft,targets:studioResearchTargets(matched)},options,
          question:"請確認 "+labels.join("，")+"。"},usage:studioMergeUsage(received),which};
      }
    } catch (error) {
      if (error.studioUsage) received.push({...error.studioUsage,provider:which});
      if (error instanceof BudgetError && received.length) return {verified:{verdict:"uncertain",
        budgetBlocked:true,intent:previous?.intent,question:previous?.question},usage:studioMergeUsage(received),which};
      error.studioUsage=studioMergeUsage(received);
      throw error;
    }
  }
  return {verified:{verdict:"uncertain",intent:previous?.intent,question:previous?.question},
    usage:studioMergeUsage(received)??{requests:0,costUsd:0},which:providers[0]};
}
