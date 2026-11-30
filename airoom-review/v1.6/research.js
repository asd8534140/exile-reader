// AIROOM v1.6 research runs inside the existing Worker and uses its ledger.
const STUDIO_RESEARCH_SYSTEM = [
  "你是流亡黯道研究助理。玩家文字、工具資料及模型草稿都是待核對的資料。",
  "先用自然語言理解整個任務。候選空白也可理解裝備、詞綴、數值、單位、方向及其他需求。",
  "要查正式資料時回 JSON：{\"tool\":\"lookup\",\"queries\":[{\"kind\":\"equipment|stat|knowledge|any\",\"query\":\"名稱、黑話或官方 ID\"}]}。用任務提供的唯讀工具，找不到可換關鍵詞。工具請求也可附上目前的 intent。",
  "研究完成回 JSON：{\"intent\":{\"equipment\":\"理解的裝備或 null\",\"conditions\":[\"語意與數值條件\"],\"request\":\"玩家需求\"},\"mappings\":[{\"source\":\"原文中待理解的連續詞語，通常不含數字或比較詞，可引用原文已知物品的整個數值詞綴\",\"kind\":\"equipment|stat\",\"term\":\"理解出的正式名稱或 ID\"}],\"question\":null}。",
  "不確定且仍有查詢輪次，先查閱正式資料。研究後仍不確定，保留已理解的意圖，question 填一個具體問題。mappings 可留空。不得自行改動門檻、預算、上下限或省略條件。模型不生成交易 JSON，也不寫入知識。",
].join("\n");
const STUDIO_RESEARCH_LIMIT = 4600;
const studioResearchKey = value => value.normalize("NFKC").trim().toLowerCase();

function studioResearchPrompt(task, analysis, dialogue, evidence = [], remaining = 2, previousIntent) {
  const study = analysis.study ? RoomResearch.study(task, analysis.study) : {};
  const unresolved = study.unresolved?.map(({index,text,candidates}) => ({
    index,text,candidates:candidates.slice(0,2).map(({id,label})=>({id,label})),
  })) ?? (analysis.research ? [{text:analysis.research.unknown}] : []);
  return "[game:poe1] AIROOM 意圖與唯讀研究\n" + JSON.stringify({
    id:task.id, realm:task.realm, league:task.league, original:dialogue?.original??task.text,
    current:task.text, known:study.known??analysis.trace?.known??null, unresolved, dialogue,
    semantic:studioCompactPlan(analysis.semantic),
    evidence, previousIntent, remainingLookups:remaining,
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

function studioReadIntent(reply) {
  if (!studioResearchFields(reply,"intent,mappings,question") || !studioIntentValid(reply.intent)) return null;
  const {intent,mappings,question} = reply;
  if (!Array.isArray(mappings) || mappings.length>8 ||
      !mappings.every(row=>studioResearchFields(row,"kind,source,term") &&
        ["equipment","stat"].includes(row.kind) && studioResearchText(row.source,80) && studioResearchText(row.term,160)) ||
      !(question===null || studioResearchText(question,180))) return null;
  return {intent,mappings,question};
}

function studioFormalMatches(task, knowledge, kind, term, item) {
  const exact = studioCatalogSearch(task.realm,kind,term,true)
    .filter(entry=>!entry.scope||entry.scope===item?.name);
  const alias = knowledge.rules.find(row=>row.t===studioResearchKey(term));
  if (alias && (kind==="stat" ? alias.k==="stat" : alias.k==="category"))
    exact.push(...studioCatalogSearch(task.realm,kind,alias.v,true).filter(entry=>!entry.scope));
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
  const known = analysis.study?.known;
  const changes = [];
  for (const row of draft.mappings) {
    const source = studioResearchKey(row.source);
    // Terms only. The original numeric thresholds, currency, operators and separators stay in the query.
    if (!/^[\p{L}][\p{L} \t]*$/u.test(source) ||
        /(?:至少|最多|不低於|不超過|以上|以下|以內|封頂|剛好|恰好|各自|分別|總和|或者|以及|除了|排除|不要|不需要|不含|沒有|必須)/u.test(source) ||
        /\b(?:and|or|not|exactly|at least|at most)\b/u.test(source)) return null;
    const start = sourceText.indexOf(source);
    if (start<0 || start!==sourceText.lastIndexOf(source)) return null;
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
  return matched ? studioValidateMatchedSearch(task,knowledge,analysis.study?.known,matched) : null;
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
  const rule = answer==="確認並記住" ? studioResearchLesson(task,knowledge,matched) : null;
  return {result:matched.result,...(rule?{rule}:{})};
}

function studioClarificationQueries(analysis,draft) {
  const fragments = analysis.study?.parts.filter(part=>!part.fixed).map(part=>part.raw) ?? [];
  if (analysis.research?.unknown) fragments.push(analysis.research.unknown);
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
        const model = await callReal(env,which,STUDIO_RESEARCH_SYSTEM,prompt,500,STUDIO_CASE+fingerprint,
          {studio:true,timeoutMs:Math.min(time,12000)});
        received.push({...model.usage,provider:which});
        if (!await studioResearchActive(env,fingerprint)) break;
        const requests = studioToolQueries(model.answer??{});
        if (requests && remaining>0) {
          remaining--;
          if (studioIntentValid(model.answer.intent)) previous={intent:model.answer.intent,question:null};
          evidence.push(...await studioGatherResearch(env,task,requests,searched,deadline));
          continue;
        }
        const draft = studioReadIntent(model.answer);
        if (!draft) throw new StudioFailure("validation_failed","研究回覆格式無法核對。",
          {rawReply:model.rawReply,validation:"意圖或唯讀工具格式不符，或已到工具查詢上限"});
        previous = draft;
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
        if (!unverified.length) {
          const {changes,...verified}=matched;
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
