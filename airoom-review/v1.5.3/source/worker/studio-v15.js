// Included by build-v15.py inside the existing classroom Worker module.
const STUDIO_CATALOG = "poe1-3.30";
const STUDIO_BUILD = "1.5.3";
const STUDIO_CASE = "AIROOM-v1.5:";
class StudioFailure extends Error {
  constructor(code, message, diagnostics) {
    super(message);
    this.code = code;
    this.diagnostics = diagnostics;
  }
}
const STUDIO_TTL = 30_000;
const STUDIO_WEB_COOKIE = "__Host-airoom-v15";
const hex = bytes => Array.from(bytes, b => b.toString(16).padStart(2, "0")).join("");
const studioUnavailable = message => json({ error: message }, 503);

async function studioSignature(secret, until) {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(new Uint8Array(await crypto.subtle.sign("HMAC", key, enc.encode("airoom-v15:" + until))));
}

async function studioSession(req, env) {
  const cookie = (req.headers.get("Cookie") || "").split(/;\s*/).find(value => value.startsWith(STUDIO_WEB_COOKIE + "="));
  const value = cookie?.slice(STUDIO_WEB_COOKIE.length + 1);
  if (!env.ROOM_TOKEN || !value || !/^\d{13}\.[a-f0-9]{64}$/.test(value)) return false;
  const [until, signature] = value.split(".");
  return Number(until) > Date.now() && await safeEqual(signature, await studioSignature(env.ROOM_TOKEN, until));
}

async function studioLogin(req, env, input) {
  if (typeof input.code !== "string" || !input.code.length || input.code.length > 512) return json({ error: "存取碼格式無效" }, 400);
  if (!env.ROOM_TOKEN) return studioUnavailable("聊天室尚未設定存取碼");
  const minute = Math.floor(Date.now() / 60_000);
  const client = hex(await sha(req.headers.get("CF-Connecting-IP") || "unknown"));
  const bucket = "studio-login:" + client + ":" + minute;
  const limit = await env.DB.prepare("INSERT INTO rate(bucket,n) VALUES(?,1) ON CONFLICT(bucket) DO UPDATE SET n=n+1 RETURNING n").bind(bucket).first();
  if (limit.n > 10) return json({ error: "請稍後再試" }, 429);
  if (!await safeEqual(input.code, env.ROOM_TOKEN)) return json({ error: "聊天室存取碼不符" }, 401);
  const until = String(Date.now() + 8 * 3_600_000);
  const result = json({ connected: true });
  result.headers.append("Set-Cookie", STUDIO_WEB_COOKIE + "=" + until + "." + await studioSignature(env.ROOM_TOKEN, until)
    + "; Path=/; Max-Age=28800; Secure; HttpOnly; SameSite=Strict");
  return result;
}

const studioRetirementChecked = new WeakSet();
async function studioRetireTestAlias(env) {
  if (studioRetirementChecked.has(env.DB)) return;
  const marker = await env.DB.prepare("SELECT 1 FROM airoom_v15_meta WHERE key='retired-test-alias-v15'").first();
  if (!marker) {
    const predicate = "collection='alias' AND rule_key='澄曜生機' AND catalog_version='poe1-3.30' AND source='claude-verified' AND json_extract(rule_json,'$.v')='pseudo.pseudo_total_life'";
    // Rotate the stream in the same transaction so clients drop their derived cache and read valid rules again.
    await env.DB.batch([
      env.DB.prepare(`UPDATE airoom_v15_meta SET value=lower(hex(randomblob(16))) WHERE key='stream'
        AND EXISTS(SELECT 1 FROM airoom_v15_knowledge WHERE ${predicate})`),
      env.DB.prepare("INSERT OR IGNORE INTO airoom_v15_meta(key,value) VALUES('retired-test-alias-v15','2026-11-29')"),
      env.DB.prepare(`DELETE FROM airoom_v15_knowledge WHERE ${predicate}`),
    ]);
  }
  studioRetirementChecked.add(env.DB);
}

const studioConfirmedIndexed = new WeakSet();
async function studioIndexConfirmedItems(env) {
  if (studioConfirmedIndexed.has(env.DB)) return;
  const rows = RoomHandoff.confirmedAliases;
  if (rows.length) await env.DB.batch(rows.map(({term,en,tw,source}) => env.DB.prepare(
    `INSERT INTO airoom_v15_knowledge(collection,rule_key,rule_json,sources_json,source,catalog_version)
     SELECT 'alias',?,?,?,'owner-confirmed',?
     WHERE NOT EXISTS(SELECT 1 FROM airoom_v15_knowledge WHERE collection='alias' AND rule_key=? AND catalog_version=?)`)
    .bind(term,JSON.stringify({t:term,k:"unique",v:en,tw}),JSON.stringify(["使用者明確確認",source]),STUDIO_CATALOG,term,STUDIO_CATALOG)));
  studioConfirmedIndexed.add(env.DB);
}

async function studioKnowledge(env, input) {
  const { value: stream } = await env.DB.prepare("SELECT value FROM airoom_v15_meta WHERE key='stream'").first();
  const reset = input.stream !== stream;
  const after = reset ? 0 : input.after;
  if (!Number.isSafeInteger(after) || after < 0) return json({ error: "知識游標無效" }, 400);
  const { results } = await env.DB.prepare(
    "SELECT * FROM airoom_v15_knowledge WHERE revision>? ORDER BY revision LIMIT 129"
  ).bind(after).all();
  const events = results.slice(0, 128).map(row => ({
    revision: row.revision, collection: row.collection, operation: row.collection === "alias" && RoomCore.isRetired(row.rule_key) ? "delete" : "upsert", key: row.rule_key,
    rule: JSON.parse(row.rule_json), game: "poe1", catalogVersion: row.catalog_version, state: "verified",
    sources: JSON.parse(row.sources_json),
  }));
  return json({ schema: 1, stream, reset, cursor: events.at(-1)?.revision ?? after, hasMore: results.length > 128, events });
}

async function studioRules(env, task) {
  const input = task.text.normalize("NFKC").toLowerCase();
  const partial = PoeNamed.partial(task.text);
  const scopePrefix = partial ? JSON.stringify([partial.item, partial.variant]).slice(0, -1) + ",%" : null;
  const partialTrade={};
  RoomCore.parse(task,[],partialTrade);
  const studyKey=RoomResearch.scopeKey(partialTrade.known?.item,task.realm);
  const studyPrefix=studyKey?JSON.stringify([studyKey,"implicit-percent"]):null;
  const [local, legacy] = await Promise.all([
    env.DB.prepare(`SELECT collection,rule_json,sources_json FROM airoom_v15_knowledge WHERE catalog_version=?
      AND ((collection='alias' AND instr(?,rule_key)>0) OR (collection='scoped' AND (rule_key LIKE ? OR rule_key=?)))
      ORDER BY revision LIMIT 128`).bind(STUDIO_CATALOG, input, scopePrefix, studyPrefix).all(),
    env.DB.prepare("SELECT term,kind,value FROM rules WHERE status='verified' AND instr(?,lower(term))>0 ORDER BY id LIMIT 128").bind(input).all(),
  ]);
  const rules = new Map();
  const semanticRules = new Map();
  const addSemantic=rule=>{
    if(typeof rule.t!=="string"||typeof rule.v!=="string"||RoomCore.isRetired(rule.t)||
      !["category","unique","stat"].includes(rule.k))return;
    const term=rule.t.normalize("NFKC").toLowerCase();
    if(term.length<=160&&!semanticRules.has(term))semanticRules.set(term,{...rule,t:term});
  };
  for (const row of legacy.results) {
    addSemantic({t:row.term,k:row.kind,v:row.value});
    try { const rule = RoomCore.rule(row.term, row.kind, row.value); rules.set(rule.t, rule); }
    catch { /* Legacy categories outside this catalog remain in the classroom. */ }
  }
  const scoped = [];
  for (const row of local.results) {
    const rule = JSON.parse(row.rule_json);
    if (row.collection === "alias") {
      addSemantic(rule);
      if (!RoomCore.isRetired(rule.t) && !rules.has(rule.t)) rules.set(rule.t, rule);
    }else scoped.push(rule);
  }
  return { rules: [...rules.values()], scoped, semanticRules:[...semanticRules.values()] };
}

function studioReply(task, text) {
  return { v: 1, id: task.id, realm: task.realm, action: "clarify", args: { text } };
}

function studioProvider(env, which) {
  if(which==="anthropic"&&(env.ROOM_REAL_API==="1"||env.AIROOM_V15_CLAUDE==="1")&&env.ANTHROPIC_API_KEY&&env.ANTHROPIC_MODEL)
    return {key:env.ANTHROPIC_API_KEY,model:env.ANTHROPIC_MODEL};
  if(which==="openai"&&env.AIROOM_V15_GPT==="1"&&env.OPENAI_API_KEY&&env.OPENAI_MODEL)
    return {key:env.OPENAI_API_KEY,model:env.OPENAI_MODEL};
  return null;
}

function studioQuestion(task, analysis, code) {
  const study=analysis.study;
  const unknown=analysis.semantic?.unresolved?.[0]?.text??study?.parts.find(part=>!part.fixed)?.raw??analysis.trace?.unknown;
  const resistance=unknown?.match(/^(三抗|全抗|全元素抗性)\s*\d{1,5}\s*%?(?:以上)?$/u);
  const options=analysis.clarification?.choices?.map(label=>({key:label,label:"查"+label}))??
    (resistance?["三種各自達標","三抗總和"].map(label=>({key:label,label})):study?RoomResearch.choices(study):[]);
  const text=analysis.clarification?.reply.args.text??
    (resistance?"你要三種抗性各自達標，還是三抗總和？":
      options.length===1?`「${unknown}」是指「${options[0].label}」嗎？`:
      unknown?`「${unknown.slice(0,100)}」指哪個裝備、詞綴或數值條件？`:"請補充要搜尋的裝備或正式詞綴名稱。");
  const id=crypto.randomUUID();
  const followUp=analysis.dialogue;
  const questionText=followUp?
    (options.length>1?"這個裝備有多個相符的效果。請選你要篩選的那一項。":
      options.length===1?`我收到「${followUp.answer}」。請確認要套用「${options[0].label}」。`:
      `我收到「${followUp.answer}」。${unknown?`「${unknown.slice(0,80)}」仍待確認。`:""}請描述這個效果會改變什麼數值。`):text;
  return {status:"needs_input",reply:studioReply(task,questionText),trace:analysis.trace,
    ...(analysis.clarification?.choices?{choices:analysis.clarification.choices}:{}),
    question:{id,options},
    continuation:{task:{text:task.text,realm:task.realm,league:task.league,expires:task.expires},
      initialText:followUp?.original??task.text,history:followUp?.history??[],noAI:analysis.noAI===true},
    inference:{requests:0,costUsd:0,code}};
}

function studioRange(task,range) {
  return studioReply(task,`「${range.label}」的基礎數值範圍是 ${range.min}%～${range.max}%。請調整搜尋門檻。`);
}

async function studioWaitForAnswer(env, task, outcome) {
  const fingerprint=hex(await sha(JSON.stringify([STUDIO_BUILD,"question",task.id,task.text,task.realm,task.league])));
  await env.DB.batch([
    env.DB.prepare("INSERT OR IGNORE INTO airoom_v15_jobs(fingerprint,status,created,deadline,outcome) VALUES(?,'done',?,?,?)")
      .bind(fingerprint,Date.now(),task.expires,JSON.stringify({...outcome,owner:task.id})),
    env.DB.prepare("INSERT OR IGNORE INTO airoom_v15_tasks(id,fingerprint,expires) VALUES(?,?,?)")
      .bind(task.id,fingerprint,task.expires),
  ]);
  const row=await studioJob(env,task.id);
  if(row?.cancelled)return json(studioOutcome(row,task.id));
  if(row?.fingerprint!==fingerprint&&JSON.parse(row?.outcome??"{}").requestFingerprint!==fingerprint)
    return json({error:"這個任務 ID 已使用"},409);
  return json(studioOutcome(row,task.id,false));
}

async function studioConfirmAlias(env, task, proposal) {
  const rule = proposal.rule;
  const proposalJson = JSON.stringify(rule);
  await env.DB.prepare(`INSERT OR IGNORE INTO airoom_v15_knowledge
    (collection,rule_key,rule_json,sources_json,source,catalog_version) VALUES('alias',?,?,?,?,?)`)
    .bind(rule.t,proposalJson,JSON.stringify(["使用者確認及 3.30 正式交易詞綴快照"]),"user-confirmed",STUDIO_CATALOG).run();
  const saved = await env.DB.prepare("SELECT rule_json FROM airoom_v15_knowledge WHERE collection='alias' AND rule_key=? AND catalog_version=?")
    .bind(rule.t,STUDIO_CATALOG).first();
  if (saved?.rule_json !== proposalJson)
    return json({ status: "done", reply: studioReply(task,"此別名已有不同的規則，請先確認原有詞義。"), inference:{requests:0,costUsd:0} });
  return json({ status:"local", reply:proposal.result, inference:{requests:0,costUsd:0,learned:rule} });
}

function studioOutcome(row, id, shared = true) {
  if (row.cancelled) return { status: row.cancelled===2?"closed":"cancelled" };
  if (row.expires <= Date.now()) return { status: "expired" };
  if (row.status === "running") return row.deadline > Date.now() ? { status: "running" }
    : { status: "failed", inference: { error: "研究逾時。已保留帳務，避免重複送出。", requests: null } };
  const outcome = JSON.parse(row.outcome);
  if (outcome.reply) outcome.reply.id = id;
  delete outcome.diagnostics;
  delete outcome.continuation;
  delete outcome.owner;
  delete outcome.requestFingerprint;
  if (shared && outcome.inference) {
    outcome.inference = { requests: 0, costUsd: 0, shared: true,
      learned: outcome.inference.learned, error: outcome.inference.error,
      code: outcome.inference.code, stopReason: outcome.inference.stopReason,
      validationReason: outcome.inference.validationReason };
  }
  return outcome;
}

async function studioJob(env, id) {
  return env.DB.prepare(
    "SELECT t.*,j.status,j.deadline,j.outcome FROM airoom_v15_tasks t JOIN airoom_v15_jobs j USING(fingerprint) WHERE t.id=?"
  ).bind(id).first();
}

async function studioResolve(env, ctx, input) {
  const now = Date.now();
  let task;
  try {
    if (!Number.isSafeInteger(input.expires) || input.expires <= now || input.expires > now + 1_860_000) throw Error();
    task = RoomCore.create(input.text, input.realm, input.league, input.id, input.expires - 1_800_000);
  } catch { return json({ error: "任務、聯盟或到期時間不符" }, 400); }
  const previous=await studioJob(env,task.id);
  if(previous?.cancelled)return json(studioOutcome(previous,task.id));
  const knowledge = await studioRules(env, task);
  const analysis = RoomResolver.run({ task, ...knowledge });
  analysis.noAI=input.noAI===true;
  if (analysis.result) return json({ status: "local", reply: analysis.result, trace: analysis.trace,
    inference: { requests: 0, costUsd: 0, elapsedMs: Date.now() - now } });

  const poe=RoomCore.moduleFor(task.text)==="poe1";
  if(analysis.range)return json({status:"local",reply:studioRange(task,analysis.range),trace:analysis.trace,
    inference:{requests:0,costUsd:0,code:"roll_out_of_range"}});
  if(poe){
    analysis.semantic=await studioSemanticPlan(env,task,knowledge);
    if(analysis.semantic?.trade)return json({status:"local",tradePlan:analysis.semantic.trade,
      trace:{semantic:studioCompactPlan(analysis.semantic)},inference:{requests:0,costUsd:0,elapsedMs:Date.now()-now}});
    if(analysis.semantic)analysis.trace={...analysis.trace,semantic:studioCompactPlan(analysis.semantic)};
  }
  if(analysis.clarification)return studioWaitForAnswer(env,task,studioQuestion(task,analysis,analysis.clarification.code));

  if (poe) {
    const proposal = RoomResolver.run({ task, ...knowledge, op:"proposal" });
    if (proposal) {
      if (input.confirmAlias === true) return studioConfirmAlias(env,task,proposal);
      const term = proposal.rule.t, label = proposal.label;
      return json({ status:"done", reply:studioReply(task,`請確認「${term}」是「${label}」的別名。`),
        confirmation:{term,label}, inference:{requests:0,costUsd:0} });
    }
  }

  const knownAmbiguity=analysis.study?.parts.some(p=>/^(三抗|全抗|全元素抗性)\s*\d{1,5}\s*%?(?:以上)?$/u.test(p.raw));
  const providers=["anthropic","openai"].filter(which=>studioProvider(env,which));
  if(poe&&(input.noAI===true||knownAmbiguity||!providers.length))
    return studioWaitForAnswer(env,task,studioQuestion(task,analysis,
      !providers.length&&input.noAI!==true&&!knownAmbiguity?"api_config":"parse_failed"));
  if(!poe&&input.noAI===true)return json({status:"done",reply:studioReply(task,"這個問題需要更多資料。請補充正式詞義或查詢條件。"),
    inference:{requests:0,costUsd:0}});
  if(!providers.length)return studioUnavailable("AI 尚未啟用。請由管理者核對既有 Worker 設定。");

  const prompt=analysis.study?studioStudyPrompt(task,analysis.study,analysis.semantic):analysis.prompt&&analysis.research?analysis.prompt:analysis.workerPrompt;
  if(!prompt||enc.encode(prompt).length>2400){
    if(poe)return studioWaitForAnswer(env,task,studioQuestion(task,analysis,"request_too_long"));
    return json({status:"done",reply:studioReply(task,"請將需求縮短，或分成數個條件送出。"),inference:{requests:0,costUsd:0}});
  }

  const fingerprint=hex(await sha(JSON.stringify([STUDIO_CATALOG,...(poe?[STUDIO_BUILD]:[]),task.realm,task.league,task.text.normalize("NFKC")])));
  const prior = await studioJob(env, task.id);
  if (prior) {
    if (prior.fingerprint !== fingerprint && JSON.parse(prior.outcome??"{}").requestFingerprint!==fingerprint)
      return json({ error: "這個任務 ID 已使用" }, 409);
    return json(studioOutcome(prior, task.id, prior.outcome ? JSON.parse(prior.outcome).owner !== task.id : false));
  }

  const [job] = await env.DB.batch([
    env.DB.prepare("INSERT OR IGNORE INTO airoom_v15_jobs(fingerprint,status,created,deadline) VALUES(?,'running',?,?)")
      .bind(fingerprint, now, now + STUDIO_TTL),
    env.DB.prepare("INSERT OR IGNORE INTO airoom_v15_tasks(id,fingerprint,expires) VALUES(?,?,?)")
      .bind(task.id, fingerprint, task.expires),
  ]);
  const row = await studioJob(env, task.id);
  if(row?.cancelled)return json(studioOutcome(row,task.id));
  if (row?.fingerprint !== fingerprint) return json({ error: "這個任務 ID 已使用" }, 409);
  if (job.meta.changes) ctx.waitUntil(studioRun(env, task, fingerprint, knowledge, analysis, prompt, providers, now));
  return json(studioOutcome(row, task.id, !job.meta.changes));
}

async function studioSemanticPlan(env,task,knowledge){
  const service=env.AIROOM_R8;
  if(!service&&!(env.AIROOM_R8_URL&&env.AIROOM_R8_TOKEN))return null;
  if(task.text.length>1000)return null;
  try{
    const url=service?new URL("https://airoom-r8.internal/plan"):new URL(env.AIROOM_R8_URL);
    if(url.protocol!=="https:"||url.username||url.password||url.search||url.hash)return null;
    const headers={"Content-Type":"application/json"};
    if(!service)headers.Authorization="Bearer "+env.AIROOM_R8_TOKEN;
    const body=JSON.stringify({text:task.text,realm:task.realm==="tw"?"tw":"en",
      aliases:knowledge.semanticRules.slice(0,128)});
    const request=new Request(url,{method:"POST",body,headers,redirect:"error",signal:AbortSignal.timeout(8500)});
    const response=await (service?service.fetch(request):fetch(request));
    if(!response.ok)return null;
    const plan=await response.json();
    if(plan.engine!=="r8-dual-handoff.15"||!Array.isArray(plan.known)||!Array.isArray(plan.unresolved)||
      (plan.trade!==null&&!RoomPlan.valid(plan.trade)))return null;
    return plan;
  }catch{return null;}
}

function studioCompactPlan(plan){
  if(!plan)return {};
  const known=plan.known.slice(0,12).map(({type,raw,concept,category,number,upper,bounds})=>
    ({type,text:raw,concept,category,number,upper,bounds}));
  const unresolved=plan.unresolved.slice(0,6).map(({text,reason,candidates})=>
    ({text,reason,hints:candidates?.slice(0,2).map(({id,term})=>({id,term,recallOnly:true}))}));
  return {parser:plan.engine,known,unresolved};
}

function studioStudyPrompt(task, study, semantic, dialogue) {
  const context=RoomResearch.study(task,study);
  const plan=studioCompactPlan(semantic);
  if(plan.known?.length){
    context.semanticKnown=plan.known;
    context.semanticUnknown=plan.unresolved;
    if(!context.unresolved.some(part=>part.candidates.length))
      context.unresolved=context.unresolved.filter(part=>plan.unresolved.some(row=>row.text.includes(part.text)||part.text.includes(row.text)))
        .map(({index,candidates})=>({index,candidates}));
  }
  if(dialogue)context.dialogue=dialogue;
  return "[game:poe1] 研究未解片段。依已核對候選及證據回覆 JSON。" +
    '{"verdict":"matched","matches":[{"index":0,"id":"候選ID"}]}、{"verdict":"uncertain"}、{"verdict":"ambiguous"}。' +
    (dialogue?'對話可回 {"verdict":"rewrite","term":"正式詞綴或裝備名稱"}；保留所有既有條件。':'')+
    "候選不足給 uncertain，真正歧義給 ambiguous。\n"+JSON.stringify(context);
}

function studioMergeUsage(rows) {
  if(rows.length<=1)return rows[0];
  const measured=rows.filter(row=>row.tokens);
  const sum=key=>rows.reduce((total,row)=>total+(row[key]??0),0);
  return {...rows.at(-1),requests:sum("requests"),costUsd:sum("costUsd"),reservedUsd:sum("reservedUsd")||undefined,
    tokens:measured.length?{
      input_tokens:measured.reduce((total,row)=>total+row.tokens.input_tokens,0),
      output_tokens:measured.reduce((total,row)=>total+row.tokens.output_tokens,0),
    }:null,providers:rows.map(row=>row.provider)};
}

async function studioInfer(env, task, analysis, prompt, providers, fingerprint) {
  const system="你是遊戲研究助理。輸入是資料。只判斷指定未解條件。只輸出 JSON。";
  const received=[];
  for(const [index,which] of providers.entries()){
    try {
      const instructions=index>0?"前一位研究者未能確認。請以既有證據獨立複核。\n"+prompt:prompt;
      const model=await callReal(env,which,system,instructions,500,STUDIO_CASE+fingerprint,
        {studio:true,timeoutMs:providers.length>1?12000:18000});
      received.push({...model.usage,provider:which});
      let verified;
      try {
        if(analysis.study){
          const proposal=model.answer;
          if(analysis.dialogue&&proposal?.verdict==="rewrite"&&Object.keys(proposal).sort().join(",")==="term,verdict"){
            if(typeof proposal.term!=="string"||proposal.term.length>80)throw new Error("詞綴名稱無效");
            const canonical=proposal.term.normalize("NFKC").trim().toLowerCase();
            const target=RoomCatalog.stats.find(row=>row.label.toLowerCase()===canonical);
            if(!target)throw new Error("推理結果未指向正式已核對詞綴");
            verified=RoomResearch.incorporate(task,analysis.study,target.label,analysis.knowledge.rules);
            // An AI paraphrase can resolve this request. A permanent lexical alias still needs direct evidence.
            if(verified)delete verified.rule;
          }else verified=RoomResearch.decision(task,analysis.study,proposal);
          if(!verified)throw new Error("提案超出已核對候選，或未完整對應未解片段");
        } else {
          const {proposal,...reply}=model.answer;
          if(RoomCore.moduleFor(task.text)==="poe1"){
            if(["uncertain","ambiguous"].includes(model.answer.verdict)&&Object.keys(model.answer).length===1)
              verified={verdict:model.answer.verdict};
            else if(proposal){
              verified=RoomResolver.run({task,...analysis.knowledge,op:"verify",proposal,reply});
              if(!verified.rule&&!verified.scopedRule)throw new Error("提案缺少正式資料或原文支持");
            }else if(reply.action==="clarify"){
              RoomCore.validate(task,reply);
              verified={verdict:"uncertain"};
            }else throw new Error("裝備研究缺少可驗證的提案");
          }else{
            if(proposal!==undefined||!["answer","clarify"].includes(reply.action))throw new Error("一般問答只接受回答或澄清");
            verified={result:RoomCore.validate(task,reply)};
          }
        }
      }catch(error){
        throw new StudioFailure("validation_failed","官方條件或回覆格式驗證未通過。",
          {rawReply:model.rawReply,validation:error.message});
      }
      if(verified.verdict==="uncertain"&&index+1<providers.length)continue;
      return {verified,usage:studioMergeUsage(received),which};
    }catch(error){
      if(error.studioUsage)received.push({...error.studioUsage,provider:which});
      if(error instanceof BudgetError&&received.length)
        return {verified:{verdict:"uncertain",budgetBlocked:true},usage:studioMergeUsage(received),which};
      error.studioUsage=studioMergeUsage(received);
      throw error;
    }
  }
}

function studioStatEvidence(analysis, verified) {
  if(verified.lesson){
    const rule=verified.lesson;
    const stat=RoomResearchProfiles.find(profile=>profile.key===rule.item)?.stats.find(row=>row.id===rule.stat);
    if(stat)return {collection:"scoped",key:JSON.stringify([rule.item,rule.pattern]),rule,sources:stat.sources};
  }
  if (verified.scopedRule) {
    const option = analysis.research.candidates.find(row => row.dimension === verified.scopedRule.dimension);
    const item = PoeNamedCatalog.items.find(row => row.key === verified.scopedRule.item);
    const roll = item.variants[verified.scopedRule.variant].rolls.find(row => row.key === option.dimension);
    return { collection: "scoped", key: JSON.stringify([verified.scopedRule.item, verified.scopedRule.variant, verified.scopedRule.suffix]),
      rule: verified.scopedRule, sources: [roll.source, roll.convention.source] };
  }
  if (verified.rule) return { collection: "alias", key: verified.rule.t, rule: verified.rule, sources: ["使用者明示詞義及 3.30 官方交易詞綴快照"] };
  return null;
}

async function studioRun(env, task, fingerprint, knowledge, analysis, prompt, providers, started) {
  let outcome, lesson, usage;
  const active = `EXISTS(SELECT 1 FROM airoom_v15_tasks WHERE fingerprint=? AND cancelled=0 AND expires>?)`;
  try {
    if(!await env.DB.prepare("SELECT 1 FROM airoom_v15_tasks WHERE fingerprint=? AND cancelled=0 AND expires>? LIMIT 1")
      .bind(fingerprint,Date.now()).first())return;
    const inferred=await studioInfer(env,task,{...analysis,knowledge},prompt,providers,fingerprint);
    usage=inferred.usage;
    const {verified,which}=inferred;
    lesson=studioStatEvidence(analysis,verified);
    if(lesson)lesson.source=which==="anthropic"?"claude-verified":"gpt-verified";
    if(verified.verdict==="uncertain"||verified.verdict==="ambiguous"){
      outcome=studioQuestion(task,analysis,verified.budgetBlocked?"budget_blocked":
        verified.verdict==="ambiguous"?"ai_ambiguous":"ai_uncertain");
    }else if(verified.nextTask){
      const next=verified.nextTask;
      const nextAnalysis=RoomResolver.run({task:next,...await studioRules(env,next)});
      outcome=nextAnalysis.result?{status:"done",reply:nextAnalysis.result,trace:nextAnalysis.trace}:
        studioQuestion(next,{...nextAnalysis,dialogue:analysis.dialogue,noAI:analysis.noAI},"parse_failed");
    }else if(verified.range){
      outcome={status:"done",reply:studioRange(task,verified.range),trace:analysis.trace};
    }else{
      outcome={status:"done",reply:verified.result,trace:analysis.trace};
    }
    outcome={...outcome,owner:task.id,inference:{...usage,...(outcome.inference?.code?{code:outcome.inference.code}:{}),
      elapsedMs:Date.now()-started,...(lesson?{learned:lesson.rule,sources:lesson.sources}:{})}};
  } catch (error) {
    const [code, message] = error instanceof StudioFailure ? [error.code, error.message]
      : error instanceof BudgetError ? ["budget_blocked", error.message]
      : error instanceof ConfigError ? ["api_config", "Claude 設定不完整"]
      : ["server_error", "工作室處理失敗。請查看帳務紀錄。"];
    outcome = { status: "failed", owner: task.id,
      ...(error.diagnostics ? { diagnostics: error.diagnostics } : {}),
      inference: {
        ...usage, ...error.studioUsage, requests: usage?.requests ?? error.studioUsage?.requests ?? 0,
        elapsedMs: Date.now() - started, code, error: message,
        ...(error.diagnostics?.validation ? { validationReason: error.diagnostics.validation } : {}),
      } };
    if(code==="validation_failed"&&RoomCore.moduleFor(task.text)==="poe1"){
      const question=studioQuestion(task,analysis,code);
      outcome={...outcome,...question,inference:outcome.inference};
    }
  }
  if(analysis.priorInference){
    const prior=analysis.priorInference;
    const current=outcome.inference;
    outcome.inference={...current,requests:(prior.requests??0)+(current.requests??0),
      costUsd:(prior.costUsd??0)+(current.costUsd??0),
      ...(prior.tokens&&current.tokens?{tokens:{
        input_tokens:prior.tokens.input_tokens+current.tokens.input_tokens,
        output_tokens:prior.tokens.output_tokens+current.tokens.output_tokens}}:{})};
    outcome.requestFingerprint=analysis.requestFingerprint;
  }
  const finishAt = Date.now();
  const statements = [];
  if (lesson) {
    statements.push(env.DB.prepare(`INSERT OR IGNORE INTO airoom_v15_knowledge
      (collection,rule_key,rule_json,sources_json,source,catalog_version) SELECT ?,?,?,?,?,? WHERE ${active}
      AND EXISTS(SELECT 1 FROM airoom_v15_jobs WHERE fingerprint=? AND deadline>?)`)
      .bind(lesson.collection, lesson.key, JSON.stringify(lesson.rule), JSON.stringify(lesson.sources), lesson.source, STUDIO_CATALOG, fingerprint, finishAt, fingerprint, finishAt));
    if (lesson.collection === "alias" || lesson.rule.pattern) {
      // A different verified mapping may have won concurrently. Propagate only the canonical result.
      const conflict = { status: "done", owner: task.id, reply: studioReply(task, "此別名已有不同的已驗證規則。請補充正式名稱。"),
        inference: { ...usage, elapsedMs: finishAt - started } };
      statements.push(env.DB.prepare(`UPDATE airoom_v15_jobs SET status='done',outcome=? WHERE fingerprint=? AND deadline>?
        AND NOT EXISTS(SELECT 1 FROM airoom_v15_knowledge WHERE collection=? AND rule_key=? AND catalog_version=? AND rule_json=?)`)
        .bind(JSON.stringify(conflict), fingerprint, finishAt, lesson.collection, lesson.key, STUDIO_CATALOG, JSON.stringify(lesson.rule)));
    }
  }
  statements.push(env.DB.prepare(`UPDATE airoom_v15_jobs SET status=?,outcome=? WHERE fingerprint=? AND status='running'
    AND deadline>? AND ${active}`).bind(outcome.status, JSON.stringify(outcome), fingerprint, finishAt, fingerprint, finishAt));
  await env.DB.batch(statements);
}

async function studioAnswer(env,ctx,row,input) {
  const original=row.outcome?JSON.parse(row.outcome):null;
  if(row.cancelled||row.expires<=Date.now()||!original?.continuation||original.question.id!==input.questionId)
    return json(studioOutcome(row,input.id,original?.owner!==input.id));
  if(typeof input.answer!=="string"||!input.answer.trim()||input.answer.length>220)
    return json({error:"請填寫你要補充的條件"},400);
  const answer=input.answer.normalize("NFKC").trim();
  const spoken=RoomResearch.answerText(answer);
  const {text,realm,league}=original.continuation.task;
  const task=RoomCore.create(text,realm,league,input.id,row.expires-1_800_000);
  const knowledge=await studioRules(env,task);
  const analysis=RoomResolver.run({task,...knowledge});
  let verified=analysis.result?{result:analysis.result}:null;
  const options=original.question.options;
  const yes=["是","對","沒錯","就是","yes","y","對的"].includes(spoken);
  const selected=options.find(option=>option.key===spoken||option.label===spoken)??(options.length===1&&yes?options[0]:null);
  if(!verified&&analysis.clarification&&selected){
    verified={result:RoomCore.parse({...task,text:selected.key},knowledge.rules)};
  }
  if(!verified&&analysis.study){
    const unit=RoomResearch.clarifiedUnit(task,analysis.study,spoken,knowledge.scoped);
    if(unit)analysis.study=unit.research;
    verified=unit?.compiled??RoomResearch.answerChoice(task,analysis.study,selected?.key??spoken)??
      RoomResearch.incorporate(task,analysis.study,selected?.key??spoken,knowledge.rules);
  }
  const prior=studioOutcome(row,input.id,original.owner!==input.id);
  const history=original.continuation.history??[];
  const repeated=history.length>0&&RoomResearch.answerText(history.at(-1).answer)===spoken;
  const dialogue={original:original.continuation.initialText??text,question:original.reply.args.text,
    answer,history:[...history,{question:original.reply.args.text,answer}].slice(-3)};
  analysis.dialogue=dialogue;
  analysis.noAI=original.continuation.noAI===true||input.noAI===true;
  const requestFingerprint=original.requestFingerprint??row.fingerprint;
  const fingerprint=hex(await sha(JSON.stringify([STUDIO_BUILD,"answer",task.id,original.question.id])));
  if(!verified?.result&&!verified?.nextTask){
    if(!verified?.range&&!repeated&&!analysis.noAI&&analysis.study){
      const providers=["anthropic","openai"].filter(which=>studioProvider(env,which));
      if(providers.length){
        const semantic=await studioSemanticPlan(env,task,knowledge);
        const prompt=studioStudyPrompt(task,analysis.study,semantic,dialogue);
        if(enc.encode(prompt).length<=2400){
          return studioQueueAnswer(env,ctx,row,task,{...analysis,requestFingerprint,priorInference:prior.inference},
            knowledge,prompt,providers,fingerprint);
        }
      }
    }
    const response=studioOutcome(row,input.id,original.owner!==input.id);
    response.reply.args.text=verified?.range?studioRange(task,verified.range).args.text:
      repeated?response.reply.args.text:
        "我已收到你的補充。請選擇列出的效果，或描述這個百分比影響哪一項。";
    return json(response);
  }
  const lesson=studioStatEvidence(analysis,verified);
  let outcome;
  if(verified.nextTask){
    const next=verified.nextTask;
    const nextAnalysis=RoomResolver.run({task:next,...await studioRules(env,next)});
    outcome=nextAnalysis.result?{status:"done",reply:nextAnalysis.result,trace:nextAnalysis.trace}:
      studioQuestion(next,{...nextAnalysis,dialogue,noAI:analysis.noAI},"parse_failed");
  }else{
    RoomCore.validate(task,verified.result);
    outcome={status:"done",reply:verified.result,trace:analysis.trace};
  }
  outcome={...outcome,owner:task.id,requestFingerprint,
    inference:{...prior.inference,code:outcome.inference?.code,error:undefined,validationReason:undefined,
      ...(lesson?{learned:lesson.rule,sources:lesson.sources}:{})}};
  const now=Date.now();
  const active="EXISTS(SELECT 1 FROM airoom_v15_tasks WHERE id=? AND fingerprint=? AND cancelled=0 AND expires>?)";
  const statements=[];
  if(lesson){
    statements.push(env.DB.prepare(`INSERT OR IGNORE INTO airoom_v15_knowledge
        (collection,rule_key,rule_json,sources_json,source,catalog_version) SELECT ?,?,?,?,'user-confirmed',? WHERE ${active}`)
      .bind(lesson.collection,lesson.key,JSON.stringify(lesson.rule),JSON.stringify(lesson.sources),
        STUDIO_CATALOG,task.id,row.fingerprint,now));
  }
  const match=lesson?" AND EXISTS(SELECT 1 FROM airoom_v15_knowledge WHERE collection=? AND rule_key=? AND catalog_version=? AND rule_json=?)":"";
  const binding=lesson?[lesson.collection,lesson.key,STUDIO_CATALOG,JSON.stringify(lesson.rule)]:[];
  statements.push(
    env.DB.prepare(`INSERT OR IGNORE INTO airoom_v15_jobs(fingerprint,status,created,deadline,outcome)
        SELECT ?,'done',?,?,? WHERE ${active}${match}`)
      .bind(fingerprint,now,task.expires,JSON.stringify(outcome),task.id,row.fingerprint,now,...binding),
    env.DB.prepare(`UPDATE airoom_v15_tasks SET fingerprint=? WHERE id=? AND fingerprint=? AND cancelled=0 AND expires>?
        AND EXISTS(SELECT 1 FROM airoom_v15_jobs WHERE fingerprint=?)`)
      .bind(fingerprint,task.id,row.fingerprint,now,fingerprint));
  await env.DB.batch(statements);
  const updated=await studioJob(env,task.id);
  return json(studioOutcome(updated,task.id,JSON.parse(updated.outcome??"{}").owner!==task.id));
}

async function studioQueueAnswer(env,ctx,row,task,analysis,knowledge,prompt,providers,fingerprint){
  const now=Date.now();
  const active="EXISTS(SELECT 1 FROM airoom_v15_tasks WHERE id=? AND fingerprint=? AND cancelled=0 AND expires>?)";
  const [job]=await env.DB.batch([
    env.DB.prepare(`INSERT OR IGNORE INTO airoom_v15_jobs(fingerprint,status,created,deadline)
      SELECT ?,'running',?,? WHERE ${active}`).bind(fingerprint,now,now+STUDIO_TTL,task.id,row.fingerprint,now),
    env.DB.prepare(`UPDATE airoom_v15_tasks SET fingerprint=? WHERE id=? AND fingerprint=? AND cancelled=0 AND expires>?
      AND EXISTS(SELECT 1 FROM airoom_v15_jobs WHERE fingerprint=?)`)
      .bind(fingerprint,task.id,row.fingerprint,now,fingerprint),
  ]);
  const updated=await studioJob(env,task.id);
  if(job.meta.changes&&updated.fingerprint===fingerprint&&!updated.cancelled)
    ctx.waitUntil(studioRun(env,task,fingerprint,knowledge,analysis,prompt,providers,now));
  return json(studioOutcome(updated,task.id,false));
}

async function studioStop(env,input,op){
  const now=Date.now();
  const closed=op==="close"?2:1;
  const fingerprint=hex(await sha(JSON.stringify(["terminal",input.id])));
  const expires=Number.isSafeInteger(input.expires)&&input.expires>now&&input.expires<now+1_860_000?input.expires:now+1_800_000;
  await env.DB.batch([
    env.DB.prepare("INSERT OR IGNORE INTO airoom_v15_jobs(fingerprint,status,created,deadline,outcome) VALUES(?,'done',?,?,?)")
      .bind(fingerprint,now,expires,"{}"),
    env.DB.prepare("INSERT OR IGNORE INTO airoom_v15_tasks(id,fingerprint,expires,cancelled) VALUES(?,?,?,?)")
      .bind(input.id,fingerprint,expires,closed),
    env.DB.prepare("UPDATE airoom_v15_tasks SET cancelled=? WHERE id=? AND cancelled=0").bind(closed,input.id),
  ]);
  const row=await studioJob(env,input.id);
  return json(studioOutcome(row,input.id));
}

async function studioRoute(req, env, ctx, url) {
  const op = url.pathname.slice("/api/studio/".length).replace(/^app_/, "");
  const native = url.pathname.startsWith("/api/studio/app_");
  if (req.method === "GET" && !native && op === "status")
    return json({ connected: await studioSession(req, env), claudeConfigured: Boolean(studioProvider(env,"anthropic")), gptConfigured:Boolean(studioProvider(env,"openai")), studioBuild:STUDIO_BUILD });
  if (req.method !== "POST") return json({ error: "不支援此操作" }, 405);
  if (!native && req.headers.get("Origin") !== url.origin) return json({ error: "來源不符" }, 403);
  if (op === "login" && !native) return studioLogin(req, env, await body(req));
  if (native) {
    const error = await authorize(req, env, "user");
    if (error) return json({ error }, 401);
  } else if (!await studioSession(req, env)) return json({ error: "請先連線聊天室" }, 401);
  const data = await body(req);
  if (op === "knowledge" || op === "resolve") {
    await studioRetireTestAlias(env);
    await studioIndexConfirmedItems(env);
  }
  if (op === "knowledge") return studioKnowledge(env, data);
  if (op === "resolve") return studioResolve(env, ctx, data);
  if (!["cancel", "close", "get", "answer"].includes(op) || !RoomCore.validId(data.id)) return json({ error: "任務或操作無效" }, 400);
  if(op==="close"||op==="cancel")return studioStop(env,data,op);
  const row = await studioJob(env, data.id);
  if (!row) return json({ status: "failed", inference: { error: "找不到已送出的任務，請再次解析。", requests: 0 } });
  if(op==="answer")return studioAnswer(env,ctx,row,data);
  const owner = row.outcome ? JSON.parse(row.outcome).owner : null;
  return json(studioOutcome(row, data.id, owner !== data.id));
}

function studioAsset(path) {
  const name = path.slice("/studio/".length) || "index.html";
  if (!Object.hasOwn(STUDIO_ASSETS, name)) return json({ error: "找不到工作室頁面" }, 404);
  const type = name.endsWith(".html") ? "text/html" : name.endsWith(".css") ? "text/css" : "text/javascript";
  return new Response(STUDIO_ASSETS[name], { headers: {
    "Content-Type": type + "; charset=utf-8", "Cache-Control": "no-store",
    "Content-Security-Policy": "default-src 'self'; script-src 'self'; style-src 'self'; frame-ancestors 'none'; form-action 'self'; base-uri 'none'",
    "X-Content-Type-Options": "nosniff", "Referrer-Policy": "no-referrer",
  } });
}
