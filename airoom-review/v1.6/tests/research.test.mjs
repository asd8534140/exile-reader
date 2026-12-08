import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {join} from 'node:path';
import {DatabaseSync} from 'node:sqlite';
import test from 'node:test';
import {pathToFileURL} from 'node:url';
import {gunzipSync} from 'node:zlib';

const build = process.env.AIROOM_BUILD;
const worker = (await import(pathToFileURL(join(build,'worker-v1.5.mjs')))).default;
const migration = readFileSync(join(build,'d1-v1.5.sql'),'utf8');
const origin = 'https://airoom.example.test';
const life = 'pseudo.pseudo_total_life';
const resistance = 'pseudo.pseudo_total_fire_resistance';
const intent = (equipment, conditions, request='搜尋裝備') => ({equipment,conditions,request});
const draft = (intent,mappings=[],question=null) => ({intent,mappings,question});
const map = (source,term,kind='stat') => ({source,kind,term});

function adapt(db) {
  function prepare(sql, args=[]) {
    const statement = db.prepare(sql);
    const run = () => {
      const result = statement.run(...args);
      return {meta:{changes:result.changes,last_row_id:result.lastInsertRowid}};
    };
    return {bind:(...next)=>prepare(sql,next),first:async()=>statement.get(...args),
      all:async()=>({results:statement.all(...args)}),run};
  }
  return {prepare,async batch(statements) {
    db.exec('BEGIN');
    try {
      const result = statements.map(statement=>statement.run());
      db.exec('COMMIT');
      return result;
    } catch (error) {
      db.exec('ROLLBACK');
      throw error;
    }
  }};
}

async function harness(t,model,configure=()=>{}) {
  const db = new DatabaseSync(':memory:');
  db.exec(`CREATE TABLE ledger(id INTEGER PRIMARY KEY,ts REAL,provider TEXT,model TEXT,amount REAL,state TEXT,note TEXT);
    CREATE TABLE prices(key TEXT PRIMARY KEY,verified_on TEXT,source TEXT,in_per_mtok REAL,out_per_mtok REAL);
    INSERT INTO prices VALUES('anthropic/mock-claude','2026-11-29','fixture',3,15);
    INSERT INTO prices VALUES('openai/mock-gpt','2026-11-29','fixture',2,8);
    CREATE TABLE rate(bucket TEXT PRIMARY KEY,n INTEGER);
    CREATE TABLE rules(id INTEGER PRIMARY KEY,term TEXT,kind TEXT,value TEXT,status TEXT);
    INSERT INTO rules VALUES(1,'大生命池','stat','${life}','verified');
    INSERT INTO rules VALUES(2,'未核可生命池','stat','${life}','pending');`);
  db.exec(migration);
  const env = {DB:adapt(db),ROOM_TOKEN:'offline-fixture',ROOM_REAL_API:'1',
    ANTHROPIC_API_KEY:'offline-fixture',ANTHROPIC_MODEL:'mock-claude'};
  configure(db,env);
  const calls = [], work = [];
  const mock = t.mock.method(globalThis,'fetch',async (url,init)=>{
    const body=JSON.parse(init.body);
    const gemini=url.startsWith('https://generativelanguage.googleapis.com/');
    const user=gemini?body.contents[0].parts[0].text:body.messages.find(message=>message.role==='user').content;
    const context=JSON.parse(user.split('\n').at(-1));
    calls.push(context);
    const answer=await model(context,calls.length,url,body,init.headers);
    if (answer instanceof Response) return answer;
    if(gemini)return Response.json({candidates:[{content:{parts:[{text:JSON.stringify(answer)}]},finishReason:'STOP'}],
      usageMetadata:{promptTokenCount:120,candidatesTokenCount:60}});
    if (url==='https://api.openai.com/v1/chat/completions') {
      return Response.json({choices:[{message:{content:JSON.stringify(answer)},finish_reason:'stop'}],
        usage:{prompt_tokens:120,completion_tokens:60}});
    }
    assert.equal(url,'https://api.anthropic.com/v1/messages');
    return Response.json({content:[{type:'text',text:JSON.stringify(answer)}],stop_reason:'end_turn',
      usage:{input_tokens:120,output_tokens:60}});
  });
  t.after(()=>{mock.mock.restore();db.close();});
  let cookie;
  async function send(op, body, headers={}) {
    return worker.fetch(new Request(origin+'/api/studio/'+op,{method:'POST',
      headers:{Origin:origin,'Content-Type':'application/json',...(cookie?{Cookie:cookie}:{}),...headers},body:JSON.stringify(body)}),
      env,{waitUntil:promise=>work.push(promise)});
  }
  const login=await send('login',{code:env.ROOM_TOKEN});
  assert.equal(login.status,200);
  cookie=login.headers.get('Set-Cookie').split(';')[0];
  const api=async (op,data,headers)=>(await send(op,data,headers)).json();
  const finish=async id=>{await Promise.all(work.splice(0));return api('get',{id});};
  return {api,finish,calls,db};
}

const task = (text,realm='tw') => ({id:crypto.randomUUID(),expires:Date.now()+1800000,realm,league:'Standard',text});
const submit = async (h,request) => {
  assert.equal((await h.api('resolve',{...request,noAI:false})).status,'running');
  return h.finish(request.id);
};
const reply = async (h,request,last,answer) => {
  const result=await h.api('answer',{id:request.id,questionId:last.question.id,answer});
  return result.status==='running'?h.finish(request.id):result;
};
const saved = h => h.db.prepare("SELECT rule_json FROM airoom_v15_knowledge WHERE source='user-confirmed'").all()
  .map(row=>JSON.parse(row.rule_json));
const ledger = h => h.db.prepare('SELECT state,note FROM ledger ORDER BY id').all();

const workerGeminiKey='worker-offline-gemini-key';
const customGeminiKey='browser-offline-gemini-key';
const geminiModel='gemini-3.5-flash-lite';
const geminiURL='https://generativelanguage.googleapis.com/v1beta/models/'+geminiModel+':generateContent';
function geminiConfigured(_db,env) {
  Object.assign(env,{GEMINI_API_KEY:workerGeminiKey,AIROOM_V15_GPT:'1',
    OPENAI_API_KEY:'offline-fixture',OPENAI_MODEL:'mock-gpt'});
}

function pick(payload,source,id){
  const row=payload.dictionary.find(row=>row.id===id);
  assert.ok(row,'expected '+id+' in local dictionary');
  return [source,row.key];
}

test('workbench only escalates unresolved clauses to Gemini and settles D1',async t=>{
  const h=await harness(t,(payload,round,url,request,headers)=>{
    assert.equal(url,geminiURL);
    assert.equal(headers['x-goog-api-key'],workerGeminiKey);
    assert.equal(request.generationConfig.responseMimeType,'application/json');
    assert.equal(payload.text,query.text);
    assert.equal(payload.known.category,'accessory.ring');
    assert.deepEqual(payload.known.price,{currency:'divine',max:2});
    assert.deepEqual(payload.known.stats,[{id:resistance,min:29,max:null}]);
    assert.deepEqual(payload.unresolved.map(part=>part.text),['元氣額度最多87']);
    assert.ok(payload.dictionary.some(row=>row.id===life));
    return round===1?{l:[['s','最大生命']]}:{pick:[pick(payload,'元氣額度',life)]};
  },geminiConfigured);
  const opts={autoResearch:true,noAI:false};
  const local=await h.api('resolve',{...task('100血 紫晶戒指'),...opts});
  assert.equal(local.status,'local');
  assert.equal(local.inference.requests,0);
  const query=task('戒指、元氣額度最多87、火抗29，2D以內');
  assert.equal((await h.api('resolve',{...query,...opts})).status,'running');
  const result=await h.finish(query.id);
  assert.equal(result.status,'done');
  assert.equal(result.reply.id,query.id);
  assert.equal(result.question,undefined);
  const {query:compiled}=RoomCore.compile(RoomCore.create(query.text,query.realm,query.league,query.id),result.reply);
  assert.deepEqual(compiled.stats[0].filters,[{id:life,value:{max:87}},{id:resistance,value:{min:29}}]);
  const rows=h.db.prepare('SELECT provider,model,amount,state FROM ledger').all();
  assert.equal(rows.length,2);
  assert.ok(rows.every(row=>row.provider==='gemini'&&row.model===geminiModel&&row.state==='settled'));
  assert.equal(result.inference.requests,2);
  assert.equal(result.inference.costUsd,0);
  assert.equal(result.inference.costUsd,rows.reduce((total,row)=>total+row.amount,0));
  assert.deepEqual(saved(h),[]);
});

test('an unresolved cluster condition uses Gemini without unlocking the known base or passive count',async t=>{
  const h=await harness(t,(payload)=>{
    assert.equal(payload.known.item.type,'巨型星團珠寶');
    assert.deepEqual(payload.unresolved,[{text:'弓類威力'}]);
    return {pick:[pick(payload,'弓類威力','enchant.stat_3948993189|4')]};
  },geminiConfigured);
  const query=task('8天賦 大型星團珠寶 弓類威力');
  assert.equal((await h.api('resolve',{...query,autoResearch:true,noAI:false})).status,'running');
  const result=await h.finish(query.id);
  assert.equal(result.status,'done');
  assert.deepEqual(result.reply.args.stats,[
    {id:'enchant.stat_3086156145',min:8,max:8},{id:'enchant.stat_3948993189|4',min:null,max:null},
  ]);
});

test('Gemini abstention opens a question and the manual retry uses the same task and cumulative ledger',async t=>{
  const h=await harness(t,(payload,round,url,_request,headers)=>{
    assert.equal(url,geminiURL);
    assert.equal(headers['x-goog-api-key'],round===1?workerGeminiKey:customGeminiKey);
    return round===1?null:{pick:[pick(payload,'元氣額度',life)]};
  },geminiConfigured);
  const query=task('戒指 元氣額度80');
  const opts={...query,autoResearch:true,noAI:false};
  assert.equal((await h.api('resolve',opts)).status,'running');
  const pending=await h.finish(query.id);
  assert.equal(pending.status,'needs_input');
  assert.equal(pending.inference.requests,1);
  const click={id:query.id,questionId:pending.question.id};
  const auth={'X-AIROOM-Gemini-Key':customGeminiKey};
  assert.ok((await Promise.all([h.api('research',click,auth),h.api('research',click,auth)])).every(x=>['running','done'].includes(x.status)));
  const result=await h.finish(query.id);
  assert.equal(result.reply.id,query.id);
  assert.equal(result.status,'done');
  assert.equal(result.inference.requests,2);
  assert.equal(result.inference.costUsd,0);
  assert.equal(h.calls.length,2);
});

test('socket corruption shorthand and negative statuses compile directly in both realms',async t=>{
  const h=await harness(t,()=>assert.fail('catalogued terms must stay local'),geminiConfigured);
  for(const [text,realm,name,min,filters] of [
    ['插槽內+1火袍','tw','烈炎之袍',1,{corrupted:{option:'true'}}],
    ['火袍 未複製 插槽內＋2','international','Cloak of Flame',2,{corrupted:{option:'true'},mirrored:{option:'false'}}],
    ['達拉的罪惡 未汙染','tw','達拉的罪刑',null,{corrupted:{option:'false'}}],
    ['史瓦林 不要複製 不要汙染','tw','史瓦林',null,{mirrored:{option:'false'},corrupted:{option:'false'}}],
  ]){
    const req=task(text,realm);
    const outcome=await h.api('resolve',{...req,autoResearch:true,noAI:false});
    assert.equal(outcome.status,'local',text);
    const {query}=RoomCore.compile(RoomCore.create(text,realm,req.league,req.id),outcome.reply);
    assert.equal(query.name,name,text);
    assert.deepEqual(query.stats[0].filters,min===null?[]:[{id:'implicit.stat_2843100721',value:{min}}],text);
    assert.deepEqual(query.filters.misc_filters.filters,filters,text);
    assert.equal(outcome.inference.requests,0);
  }
  const conflicting=await h.api('resolve',{...task('火袍 插槽內+1 未汙染'),noAI:true});
  assert.equal(conflicting.status,'needs_input');
  assert.match(conflicting.reply.args.text,/狀態互相衝突/);
});

test('Gemini sees bilingual equipment, implicit stats and dedicated status options on its first request',async t=>{
  const h=await harness(t,(payload,_round,_url,body)=>{
    assert.match(body.systemInstruction.parts[0].text,/只能|只選/);
    assert.deepEqual(payload.lockedFilters,{mirrored:false});
    assert.equal(payload.dictionary.find(row=>row.id==='mirrored').kind,'filter');
    assert.ok(payload.dictionary.some(row=>row.id==='烈炎之袍'&&row.kind==='unique'));
    assert.ok(payload.dictionary.some(row=>row.id==='implicit.stat_2843100721'&&row.kind==='stat'));
    return {pick:[pick(payload,'烈炎支袍','烈炎之袍'),pick(payload,'插槽寶階','implicit.stat_2843100721'),
      pick(payload,'不要複製','mirrored'),['雲層未知','outside-dictionary']]};
  },geminiConfigured);
  const req=task('烈炎支袍 插槽寶階+2 不要複製 雲層未知');
  assert.equal((await h.api('resolve',{...req,autoResearch:true,noAI:false})).status,'running');
  const result=await h.finish(req.id);
  assert.equal(result.status,'done');
  assert.equal(result.question,undefined);
  assert.deepEqual(result.trace.unapplied,['雲層未知']);
  assert.deepEqual(result.reply.args,{item:{name:'烈炎之袍',type:'學者之袍'},corrupted:true,mirrored:false,
    stats:[{id:'implicit.stat_2843100721',min:2,max:null}]});
});

test('status-only dictionary matches can run and unsupported model output never opens a question',async t=>{
  const h=await harness(t,payload=>{
    if(payload.text.includes('未複製'))return {pick:[pick(payload,'未複製','mirrored')]};
    if(payload.text.includes('宮殿'))return {q:'是指哪件傳奇？'};
    return {pick:[['元氣額度','not-in-dictionary']]};
  },geminiConfigured);
  for(const [text,status] of [['未複製 迷霧詞','done'],['宮殿跳接','failed'],['紫晶戒指 元氣額度80','failed']]){
    const req=task(text);
    assert.equal((await h.api('resolve',{...req,autoResearch:true,noAI:false})).status,'running');
    const result=await h.finish(req.id);
    assert.equal(result.status,status,text);
    assert.equal(result.question,undefined);
    if(status==='done'){
      const compiled=RoomCore.compile(RoomCore.create(text,req.realm,req.league,req.id),result.reply).query;
      assert.deepEqual(compiled.filters.misc_filters.filters,{mirrored:{option:'false'}});
    }
  }
});

test('missing Gemini config and a quota error never fall back to a paid vendor',async t=>{
  const h=await harness(t,(_context,_round,url,_request,headers)=>{
    assert.equal(url,geminiURL);
    assert.equal(headers['x-goog-api-key'],customGeminiKey);
    return Response.json({}, {status:429});
  });
  const opts={autoResearch:true,noAI:false};
  const pending=await h.api('resolve',{...task('戒指 元氣額度80'),...opts});
  assert.equal(pending.status,'failed');
  assert.equal(pending.question,undefined);
  assert.equal(pending.inference.code,'api_config');
  assert.equal(pending.inference.requests,0);
  assert.deepEqual(ledger(h),[]);
  const query={...task('鞋 元氣額度80'),...opts};
  const auth={'X-AIROOM-Gemini-Key':customGeminiKey};
  assert.equal((await h.api('resolve',query,auth)).status,'running');
  const blocked=await h.finish(query.id);
  assert.equal(blocked.inference.code,'api_error');
  assert.match(blocked.inference.error,/Gemini 免費額度/);
  assert.equal(blocked.inference.requests,1);
  assert.equal(blocked.inference.reservedUsd,0);
  assert.equal(h.calls.length,1);
  const stored=h.db.prepare('SELECT * FROM airoom_v15_jobs').all();
  assert.ok(!JSON.stringify(stored).includes(customGeminiKey));
});

test('free local compound parsing, approved aliases and the validated trade format remain available',async t=>{
  const h=await harness(t,()=>assert.fail('unexpected model call'));
  const result=await h.api('resolve',task('戒指、80血 35總抗 17混抗，2D以內'));
  assert.equal(result.status,'local');
  assert.deepEqual(result.reply.args,{category:'accessory.ring',price:{currency:'divine',max:2},
    stats:[{id:life,min:80,max:null},{id:'pseudo.pseudo_total_resistance',min:35,max:null},
      {id:'pseudo.pseudo_total_chaos_resistance',min:17,max:null}]});
  const seed=await h.api('resolve',task('戒指 大生命池95'));
  assert.equal(seed.reply.args.stats[0].min,95);
  assert.equal(ledger(h).length,0);
});

test('compact research finds formal data without echoing the request or increasing the output budget',async t=>{
  const h=await harness(t,(payload,round,_url,request)=>{
    assert.equal(request.max_tokens,500);
    assert.match(request.system,/不要輸出推理過程、Markdown、原句或已知條件/);
    assert.doesNotMatch(request.system,/"intent"|"request"/);
    assert.equal(payload.original,undefined);
    assert.deepEqual(payload.unresolved.map(part=>part.text),['元氣額度最多87']);
    if (round===1) return {l:[['s','最大生命']]};
    assert.ok(payload.evidence[0].rows.some(row=>row.id===life));
    return {m:[['s','元氣額度',life]]};
  });
  const request=task('戒指、元氣額度最多87、火抗29，2D以內');
  const question=await submit(h,request);
  assert.equal(question.status,'needs_input');
  assert.equal(question.trace.intent.request,request.text);
  assert.ok(question.trace.intent.conditions.some(condition=>condition.includes('2 divine')));
  const result=await reply(h,request,question,'我指的是最大生命');
  assert.equal(result.status,'done');
  assert.deepEqual(result.reply.args,{category:'accessory.ring',price:{currency:'divine',max:2},
    stats:[{id:life,min:null,max:87},{id:resistance,min:29,max:null}]});
  assert.equal(h.calls.length,2);
});

test('formal clarification saves a verified alias without another model call',async t=>{
  const h=await harness(t,()=>({q:'續戰容量是最大生命還是能量護盾？'}));
  const request=task('鞋子、續戰容量88、跑速26，3D內');
  const first=await submit(h,request);
  assert.equal(first.status,'needs_input');
  const result=await reply(h,request,first,'我指的是最大生命');
  assert.equal(result.status,'done');
  assert.deepEqual(result.reply.args.stats.map(row=>row.min),[88,26]);
  assert.deepEqual(saved(h),[{t:'續戰容量',k:'stat',v:life}]);
  assert.equal(h.calls.length,1);
});

test('a reply at the token cap keeps the truncation status and never retries or learns',async t=>{
  const h=await harness(t,(_payload,_round,_url,request)=>{
    assert.equal(request.max_tokens,500);
    return Response.json({content:[{type:'text',text:'{"m":[["s","元氣額度","最大生命"]]}' }],
      stop_reason:'max_tokens',usage:{input_tokens:625,output_tokens:500}});
  });
  const result=await submit(h,task('戒指、元氣額度最多87、火抗29，2D以內'));
  assert.equal(result.inference.code,'response_truncated');
  assert.equal(result.status,'needs_input');
  assert.ok(result.question.id);
  assert.equal(result.tradePlan,undefined);
  assert.equal(h.calls.length,1);
  assert.equal(ledger(h).length,1);
  assert.deepEqual(saved(h),[]);
});

test('empty candidate scope can express intent, research official data, and validate only after confirmation',async t=>{
  const parsed=intent('戒指',['生命最多 87','火抗至少 29','不超過 2 神聖石']);
  const h=await harness(t,(payload,round)=>{
    assert.equal(payload.original,undefined);
    assert.deepEqual(payload.unresolved.map(part=>part.text),['元氣額度最多87']);
    if(round===1) {
      assert.deepEqual(payload.unresolved[0].candidates,[]);
      return {tool:'lookup',intent:parsed,queries:[{kind:'stat',query:'最大生命'},
        {kind:'equipment',query:'Widowhail'},{kind:'knowledge',query:'生命池'}]};
    }
    assert.ok(payload.evidence[0].rows.some(row=>row.id===life));
    assert.ok(payload.evidence[1].rows.some(row=>row.label==='鰥寡之托'));
    assert.ok(payload.evidence[2].rows.some(row=>row.rule?.t==='大生命池'));
    assert.ok(!payload.evidence[2].rows.some(row=>row.rule?.t==='未核可生命池'));
    return draft(parsed,[map('元氣額度',life)]);
  });
  const request=task('戒指、元氣額度最多87、火抗29，2D以內');
  const question=await submit(h,request);
  assert.equal(question.status,'needs_input');
  assert.deepEqual(question.trace.intent,parsed);
  assert.match(question.reply.args.text,/元氣額度.+最大生命/);
  assert.ok(question.question.options.some(o=>o.key==='確認本次'));
  assert.deepEqual(saved(h),[]);
  const result=await reply(h,request,question,'我指的是最大生命');
  assert.equal(result.status,'done');
  assert.deepEqual(result.reply.args,{category:'accessory.ring',price:{currency:'divine',max:2},
    stats:[{id:life,min:null,max:87},{id:resistance,min:29,max:null}]});
  assert.deepEqual(saved(h),[{t:'元氣額度',k:'stat',v:life}]);
  assert.equal(ledger(h).length,2);
  assert.ok(ledger(h).every(row=>row.state==='settled'&&row.note.startsWith('AIROOM-v1.5:')));
});

test('explicitly confirmed and replay-verified aliases generalize to other items and values',async t=>{
  const h=await harness(t,()=>draft(intent('腰帶',['生命至少 74']),[map('體魄總額','最大生命')]));
  const request=task('腰帶、體魄總額74');
  const question=await submit(h,request);
  assert.ok(question.question.options.some(o=>o.key==='確認並記住'));
  const done=await reply(h,request,question,'確認並記住');
  assert.equal(done.status,'done');
  assert.deepEqual(saved(h),[{t:'體魄總額',k:'stat',v:life}]);
  const replay=await h.api('resolve',task('手套、體魄總額96', 'international'));
  assert.equal(replay.status,'local');
  assert.deepEqual(replay.reply.args.stats,[{id:life,min:96,max:null}]);
  assert.equal(h.calls.length,1);
});

test('several meanings can be proposed together even with no preceding item match',async t=>{
  const h=await harness(t,()=>draft(intent('頭盔',['至少 84 生命']),[
    map('戴頭護具','頭盔','equipment'),map('生存儲備','最大生命')]));
  const request=task('戴頭護具、生存儲備84');
  const question=await submit(h,request);
  assert.match(question.reply.args.text,/戴頭護具.+頭盔.+生存儲備.+最大生命|生存儲備.+最大生命.+戴頭護具.+頭盔/);
  assert.deepEqual(question.question.options,[{key:'確認本次',label:'確認本次'}]);
  const result=await reply(h,request,question,'確認本次');
  assert.equal(result.reply.args.category,'armour.helmet');
  assert.equal(result.reply.args.stats[0].min,84);
  assert.deepEqual(saved(h),[]);
});

test('unverified follow-ups stay local, preserve history and never alter known bounds',async t=>{
  const h=await harness(t,()=>({q:'續戰容量是哪一個正式詞綴？'}));
  const request=task('鞋子、續戰容量88、跑速26，3D內');
  const texts=['先看續航','不要只有護盾','我通常要多扛一擊','主要看血條'];
  let progress=await submit(h,request);
  for(const answer of texts){
    progress=await reply(h,request,progress,answer);
    assert.equal(progress.status,'needs_input');
    assert.match(progress.reply.args.text,/輸入正式詞綴名稱或 ID/);
  }
  const done=await reply(h,request,progress,'最大生命');
  assert.equal(h.calls.length,1);
  assert.equal(done.reply.id,request.id);
  assert.deepEqual(done.reply.args.price,{currency:'divine',max:3});
  assert.deepEqual(done.reply.args.stats.map(x=>x.min),[88,26]);
  assert.deepEqual(saved(h),[{t:'續戰容量',k:'stat',v:life}]);
  const current=h.db.prepare('SELECT outcome FROM airoom_v15_tasks JOIN airoom_v15_jobs USING(fingerprint) WHERE id=?').get(request.id);
  assert.deepEqual(JSON.parse(current.outcome).taskContext.dialogue.history.map(turn=>turn.answer),[...texts,'最大生命']);
});

test('cannot manufacture IDs, replace numeric clauses, overwrite known conditions or directly send trade JSON',async t=>{
  const cases=[
    [map('耐性餘裕','explicit.stat_0000000000')],
    [map('耐性餘裕82','最大生命')],
    [map('火抗','最大生命'),map('耐性餘裕','最大生命')],
  ];
  for(const mappings of cases) {
    await t.test(JSON.stringify(mappings),async sub=>{
      const h=await harness(sub,()=>draft(intent('戒指',['耐性餘裕82']),mappings));
      const result=await submit(h,task('戒指、耐性餘裕82、火抗24'));
      assert.equal(result.status,'needs_input');
      assert.equal(result.reply.action,'clarify');
      assert.equal(result.question.options.length,0);
      assert.deepEqual(saved(h),[]);
    });
  }
  await t.test('outbound shape injection',async sub=>{
    const h=await harness(sub,()=>({action:'trade_search',args:{stats:[]}}));
    const result=await submit(h,task('戒指、耐性餘裕82'));
    assert.equal(result.inference.code,'validation_failed');
    assert.equal(result.reply.action,'clarify');
  });
});

test('respects campaign budget between tool rounds and keeps the first intent',async t=>{
  const parsed=intent('戒指',['生命至少90']);
  const h=await harness(t,()=>({tool:'lookup',intent:parsed,queries:[{kind:'stat',query:'最大生命'}]}),db=>{
    db.prepare("INSERT INTO ledger VALUES(1,0,'anthropic','mock-claude',0.9744,'settled','AIROOM-v1.5:prior')").run();
  });
  const result=await submit(h,task('戒指 盈餘生命90'));
  assert.equal(h.calls.length,1);
  assert.equal(result.inference.code,'budget_blocked');
  assert.deepEqual(result.trace.intent,parsed);
  assert.equal(ledger(h).length,2);
});

test('cancellation during research prevents the next model round and writeback',async t=>{
  let enter, release;
  const started=new Promise(resolve=>{enter=resolve;});
  const gate=new Promise(resolve=>{release=resolve;});
  const h=await harness(t,async ()=>{
    enter();
    await gate;
    return {tool:'lookup',queries:[{kind:'stat',query:'最大生命'}]};
  });
  const request=task('手套 體魄總量71');
  assert.equal((await h.api('resolve',{...request,noAI:false})).status,'running');
  await started;
  assert.equal((await h.api('cancel',request)).status,'cancelled');
  release();
  assert.equal((await h.finish(request.id)).status,'cancelled');
  assert.equal(h.calls.length,1);
  assert.equal(ledger(h)[0].state,'settled');
  assert.deepEqual(saved(h),[]);
});

test('supports two bounded research rounds for an uncovered term',async t=>{
  const h=await harness(t,(payload,round)=>{
    if(round===1)return {tool:'lookup',queries:[{kind:'equipment',query:'箭袋弓'}]};
    if(round===2) {
      assert.ok(payload.evidence[0].rows.some(row=>row.label==='鰥寡之托'));
      return {tool:'lookup',queries:[{kind:'stat',query:life}]};
    }
    assert.equal(payload.remainingLookups,0);
    assert.ok(payload.evidence[1].rows.some(row=>row.id===life));
    return {m:[['s','續戰額度',life]]};
  });
  const req=task('戒指、續戰額度83，2D以內');
  const question=await submit(h,req);
  const result=await reply(h,req,question,'確認本次');
  assert.deepEqual(result.reply.args.stats,[{id:life,min:83,max:null}]);
  assert.deepEqual(result.reply.args.price,{currency:'divine',max:2});
  assert.equal(ledger(h).length,3);
});

test('uses the original r8 for free trade plans and the full catalog for read-only model evidence',
  {skip:!process.env.AIROOM_R8_FIXTURE},async t=>{
  const fixture=JSON.parse(readFileSync(process.env.AIROOM_R8_FIXTURE,'utf8'));
  const routes=[];
  const h=await harness(t,(payload,round)=>{
    if(round===1)return {tool:'lookup',queries:[{kind:'stat',query:fixture.lookupQuery}]};
    assert.equal(payload.evidence[0].related[0].id,fixture.lookupQuery);
    assert.equal(payload.evidence[0].related[0].source,'official_snapshot');
    assert.equal(payload.evidence[0].related[0].recallOnly,true);
    return draft(intent('腰帶',['尚待確認的持球需求']),[],'你要最少耐力球，還是視為滿耐力球？');
  },(_db,env)=>{
    env.AIROOM_R8={fetch:async request=>{
      const path=new URL(request.url).pathname;
      const body=await request.json();
      routes.push(path);
      if(path==='/lookup') {
        assert.deepEqual(body,{kind:'stat',query:fixture.lookupQuery,realm:'tw'});
        return Response.json(fixture.lookup);
      }
      if(path==='/plan' && Object.hasOwn(fixture.plans,body.text))return Response.json(fixture.plans[body.text]);
      return new Response(null,{status:404});
    }};
  });
  const local=await h.api('resolve',task('法杖 物等83 沒瓦'));
  assert.equal(local.status,'local');
  assert.deepEqual(local.tradePlan.query.filters.misc_filters.filters,{ilvl:{min:83},corrupted:{option:'false'}});
  assert.equal(h.calls.length,0);
  const researched=await submit(h,task('腰帶、續戰強韌詞綴'));
  assert.equal(researched.status,'needs_input');
  assert.match(researched.reply.args.text,/耐力球/);
  assert.equal(researched.tradePlan,undefined);
  assert.deepEqual(routes,['/plan','/plan','/lookup']);
  assert.deepEqual(saved(h),[]);
});

test('GPT can independently continue research with the same evidence and budget accounting',async t=>{
  const parsed=intent('頭盔',['生命至少79']);
  const h=await harness(t,(payload,round,url)=>{
    if(round===1)return {tool:'lookup',queries:[{kind:'stat',query:'最大生命'}],intent:parsed};
    if(round===2) {
      assert.equal(url,'https://api.anthropic.com/v1/messages');
      assert.deepEqual(payload.previousIntent,{equipment:parsed.equipment,conditions:parsed.conditions});
      return draft(parsed,[],'這個詞指的是什麼效果？');
    }
    assert.equal(url,'https://api.openai.com/v1/chat/completions');
    assert.ok(payload.evidence[0].rows.some(row=>row.id===life));
    return draft(parsed,[map('健壯額度',life)]);
  },(_db,env)=>Object.assign(env,{AIROOM_V15_GPT:'1',OPENAI_API_KEY:'offline-fixture',OPENAI_MODEL:'mock-gpt'}));
  const request=task('頭盔 健壯額度79');
  const outcome=await submit(h,request);
  assert.match(outcome.reply.args.text,/健壯額度.+最大生命/);
  assert.deepEqual(outcome.inference.providers,['anthropic','anthropic','openai']);
  assert.equal(outcome.inference.requests,3);
  assert.equal(ledger(h).length,3);
  assert.deepEqual(saved(h),[]);
});

test('a stale confirmation cannot retarget an alias after verified knowledge changes',async t=>{
  const h=await harness(t,()=>draft(intent('頭盔',['生命至少78']),[map('精神量值','最大生命')]));
  const request=task('頭盔 精神量值78');
  const offered=await submit(h,request);
  h.db.exec("INSERT INTO rules VALUES(3,'精神量值','stat','pseudo.pseudo_total_mana','verified')");
  const response=await reply(h,request,offered,'確認並記住');
  assert.deepEqual(saved(h),[]);
  assert.ok(response.reply.action==='clarify' ||
    response.reply.args.stats.every(filter=>filter.id!=='pseudo.pseudo_total_mana'));
});

test('free candidate researches a premature question and ignores old r8 configuration',
  {skip:!!process.env.AIROOM_R8_FIXTURE},async t=>{
    let r8Calls=0;
    const parsed=intent('鞋子',['氣力容量至少82']);
    const h=await harness(t,(payload,round)=>{
      if(round===1) {
        assert.deepEqual(payload.unresolved[0].candidates,[]);
        return draft(parsed,[map('氣力容量82','最大生命')],'你說的是生命嗎？');
      }
      assert.ok(payload.evidence.some(e=>e.rows.some(row=>row.id===life)));
      return draft(parsed,[map('氣力容量',life)]);
    },(_db,env)=>Object.assign(env,{
      AIROOM_R8:{fetch:async()=>{r8Calls++;return Response.json({unexpected:true});}},
      AIROOM_R8_URL:'https://r8-fixture.example.test/plan',AIROOM_R8_TOKEN:'offline-fixture',
    }));
    const request=task('鞋子、氣力容量82');
    const outcome=await submit(h,request);
    assert.equal(h.calls.length,2);
    assert.equal(r8Calls,0);
    assert.equal(outcome.status,'needs_input');
    assert.match(outcome.reply.args.text,/氣力容量.+最大生命/);
    assert.deepEqual(saved(h),[]);
    const confirmed=await reply(h,request,outcome,'確認並記住');
    assert.equal(confirmed.status,'done');
    const reused=await h.api('resolve',task('手套、氣力容量97'));
    assert.equal(reused.status,'local');
    assert.deepEqual(reused.reply.args.stats,[{id:life,min:97,max:null}]);
    assert.equal(h.calls.length,2);
    assert.equal(r8Calls,0);
  });

test('keeps the retired D1 record while excluding it from research results',
  {skip:!!process.env.AIROOM_R8_FIXTURE},async t=>{
    const h=await harness(t,(payload,round)=>{
      if(round===1)return {tool:'lookup',queries:[{kind:'knowledge',query:life}]};
      assert.ok(payload.evidence[0].rows.some(row=>row.rule?.t==='大生命池'));
      assert.ok(!payload.evidence[0].rows.some(row=>row.rule?.t==='澄曜生機'));
      return draft(intent('戒指',['耐性餘裕82']),[],'你想篩選哪項耐性？');
    },db=>{
      db.prepare(`INSERT INTO airoom_v15_knowledge(collection,rule_key,rule_json,sources_json,source,catalog_version)
        VALUES('alias',?,?,?,'claude-verified','poe1-3.30')`)
        .run('澄曜生機',JSON.stringify({t:'澄曜生機',k:'stat',v:life}),'[]');
    });
    const before=h.db.prepare("SELECT * FROM airoom_v15_knowledge WHERE rule_key='澄曜生機'").get();
    const outcome=await submit(h,task('戒指、耐性餘裕82'));
    assert.equal(outcome.status,'needs_input');
    assert.deepEqual(h.db.prepare("SELECT * FROM airoom_v15_knowledge WHERE rule_key='澄曜生機'").get(),before);
  });

test('reported inputs compile official trade JSON or resolve a unit locally',async t=>{
  const h=await harness(t,()=>assert.fail('known conditions must not use a model'));
  const widowhail = 'explicit.stat_1200678966';
  const pairs = [
    ['250趴 箭袋弓',{name:'鰥寡之托',type:'粗製弓',stats:{[widowhail]:250}}],
    ['250%以上的箭袋弓',{name:'鰥寡之托',type:'粗製弓',stats:{[widowhail]:250}}],
    ['3D內100血40總抗20混抗戒指',{category:'accessory.ring',price:{option:'divine',max:3},
      stats:{[life]:100,'pseudo.pseudo_total_resistance':40,'pseudo.pseudo_total_chaos_resistance':20}}],
    ['生命80 混抗20 全抗70 紫晶戒指',{type:'紫晶戒指',
      stats:{[life]:80,'pseudo.pseudo_total_chaos_resistance':20,'pseudo.pseudo_total_elemental_resistance':70}}],
    ['+1幽魂的魔符',{type:'食腐蟲后魔符',stats:{}}],
    ['+1藍球的魔符',{type:'反芻鳥魔符',stats:{}}],
    ['5D內87血34總抗19混抗戒指',{category:'accessory.ring',price:{option:'divine',max:5},
      stats:{[life]:87,'pseudo.pseudo_total_resistance':34,'pseudo.pseudo_total_chaos_resistance':19}}],
    ['魔符 +1綠球',{type:'眼鏡蛇魔符',stats:{}}],
    ['戒指 全域暴擊加成35',{category:'accessory.ring',stats:{'explicit.stat_3556824919':35}}],
    ['戒指 顯性全元素抗性35',{category:'accessory.ring',stats:{'explicit.stat_2901986750':35}}],
  ];
  for(const [text,expected] of pairs) {
    const request=task(text);
    const result=await h.api('resolve',request);
    assert.equal(result.status,'local',text);
    assert.ok(!result.trace?.unknown,text);
    const query=RoomCore.compile(RoomCore.create(text,request.realm,request.league,request.id),result.reply).query;
    assert.equal(query.name,expected.name,text);
    assert.equal(query.type,expected.type,text);
    assert.deepEqual(Object.fromEntries(query.stats[0].filters.map(f=>[f.id,f.value])),Object.fromEntries(Object.entries(expected.stats).map(([id,min])=>[id,{min}])),text);
    assert.equal(query.filters.type_filters?.filters.category.option,expected.category,text);
    assert.deepEqual(query.filters.trade_filters?.filters.price,expected.price,text);
    t.diagnostic(JSON.stringify({text,query}));
  }
  const request=task('245、箭袋弓');
  const question=await h.api('resolve',request);
  assert.equal(question.status,'needs_input');
  assert.equal(question.trace.unknown,'245');
  const done=await reply(h,request,question,'我是指剛好245%的意思');
  assert.equal(done.trace.unknown,undefined);
  const query=RoomCore.compile(RoomCore.create(request.text,'tw','Standard',request.id),done.reply).query;
  assert.deepEqual(query.stats[0].filters,[{id:widowhail,value:{min:245,max:245}}]);
  assert.equal(h.calls.length,0);
  assert.equal(ledger(h).length,0);
  t.diagnostic(JSON.stringify({text:request.text,query}));
});

test('replaces a verified percent fragment before asking about the next condition',async t=>{
  const h=await harness(t,()=>assert.fail('confirmed units and formal terms should resolve without a model'));
  const q=task('鰥寡之托、247、霧障額度9');
  const first=await h.api('resolve',{...q,noAI:true});
  assert.equal(first.status,'needs_input');
  assert.match(first.reply.args.text,/247/);
  const second=await reply(h,q,first,'我是指剛好247%的意思');
  assert.equal(second.status,'needs_input');
  assert.notEqual(second.question.id,first.question.id);
  assert.equal(second.trace.unknown,'霧障額度9');
  assert.match(second.reply.args.text,/「霧障額度9」仍待確認/);
  const done=await reply(h,q,second,'混沌抗性');
  assert.equal(done.status,'done');
  assert.equal(done.reply.id,q.id);
  assert.equal(done.trace.unknown,undefined);
  const query=RoomCore.compile(RoomCore.create(q.text,q.realm,q.league,q.id),done.reply).query;
  assert.deepEqual(Object.fromEntries(query.stats[0].filters.map(({id,value})=>[id,value])),{
    'pseudo.pseudo_total_chaos_resistance':{min:9},'explicit.stat_1200678966':{min:247,max:247},
  });
  assert.equal(ledger(h).length,0);
});

test('keeps a known suffix after an unknown adjacent clause and resumes a truncated task',async t=>{
  const h=await harness(t,(payload)=>{
    assert.deepEqual(payload.unresolved.map(p=>p.text),['霧障額度9']);
    assert.deepEqual(payload.known.stats.map(p=>p.min),[70,30]);
    return Response.json({content:[{type:'text',text:'{"m":[["s","霧障'}],
      stop_reason:'max_tokens',usage:{input_tokens:625,output_tokens:500}});
  });
  const req=task('生命70霧障額度9火抗30的戒指');
  const question=await submit(h,req);
  assert.equal(question.status,'needs_input');
  assert.equal(question.inference.stopReason,'max_tokens');
  const done=await reply(h,req,question,'我指的是混沌抗性');
  assert.equal(done.status,'done');
  const query=RoomCore.compile(RoomCore.create(req.text,'tw','Standard',req.id),done.reply).query;
  assert.deepEqual(Object.fromEntries(query.stats[0].filters.map(f=>[f.id,f.value.min])),
    {[life]:70,[resistance]:30,'pseudo.pseudo_total_chaos_resistance':9});
  assert.equal(h.calls.length,1);
});

test('verifies and reuses a newly confirmed alias from the mounted official catalog',async t=>{
  const crit='explicit.stat_3556824919';
  const h=await harness(t,(payload,round)=>{
    assert.deepEqual(payload.unresolved.map(part=>part.text),['刀鋒倍率37']);
    if(round===1)return {l:[['s','全域暴擊加成']]};
    assert.ok(payload.evidence[0].rows.some(row=>row.id===crit));
    return {m:[['s','刀鋒倍率',crit]]};
  });
  const request=task('戒指 刀鋒倍率37');
  const question=await submit(h,request);
  assert.equal(question.status,'needs_input');
  assert.equal(saved(h).length,0);
  const done=await reply(h,request,question,'確認並記住');
  assert.equal(done.status,'done');
  assert.deepEqual(saved(h),[{t:'刀鋒倍率',k:'stat',v:crit}]);
  const replay=task('48刀鋒倍率項鍊');
  const local=await h.api('resolve',replay);
  assert.equal(local.status,'local');
  const query=RoomCore.compile(RoomCore.create(replay.text,'tw','Standard',replay.id),local.reply).query;
  assert.deepEqual(query.stats[0].filters,[{id:crit,value:{min:48}}]);
  assert.equal(query.filters.type_filters.filters.category.option,'accessory.amulet');
  assert.equal(h.calls.length,2);
});

test('charge slang and confirmed mounted aliases bind to the appropriate official stat without a model',async t=>{
  const h=await harness(t,()=>assert.fail('no model for local charge or follow-up'));
  for(const [text,realm,id] of [
    ['失落同心 最大爆球','tw','implicit.stat_227523295'],
    ['失落同心 最大藍球','international','implicit.stat_227523295'],
    ['頭盔 +1爆球','tw','explicit.stat_227523295'],
    ['衣服 1紅球','tw','explicit.stat_1515657623'],
    ['手套 最大綠球','tw','explicit.stat_4078695'],
  ]){
    const result=await h.api('resolve',task(text,realm));
    assert.equal(result.status,'local',text);
    assert.deepEqual(result.reply.args.stats,[{id,min:1,max:null}]);
  }
  const request=task('失落同心 窯光容量');
  const pending=await h.api('resolve',{...request,noAI:true});
  const done=await reply(h,request,pending,'+# 最大暴擊球');
  assert.equal(done.reply.id,request.id);
  assert.equal(done.status,'done');
  assert.equal(done.trace.unknown,undefined);
  assert.deepEqual(saved(h),[{t:'窯光容量',k:'stat',v:'explicit.stat_227523295'}]);
  const replay=await h.api('resolve',task('失落同心 窯光容量1','international'));
  assert.equal(replay.status,'local');
  assert.deepEqual(replay.reply.args.stats,[{id:'implicit.stat_227523295',min:1,max:null}]);
  assert.equal(h.calls.length,0);
  assert.equal(ledger(h).length,0);
});

test('buyout quotes use only official realms and fixed purchase prices',async t=>{
  const calls=[];
  t.mock.method(globalThis,'fetch',async (url,init)=>{
    calls.push(String(url));
    if(init?.method==='POST'){
      const {query}=JSON.parse(init.body);
      assert.equal(query.status.option,'securable');
      assert.equal(query.filters.trade_filters.filters.sale_type.option,'priced');
      return Response.json({id:'query-id',result:['trade-id'],total:1});
    }
    return Response.json({result:[
      {listing:{price:{type:'~b/o',amount:7,currency:'divine'}}},
      {listing:{price:{type:'offer',amount:1,currency:'chaos'}}},
      {listing:{price:{type:'~price',amount:0,currency:'divine'}}},
    ]});
  });
  const plan={query:{name:'Lost Unity',stats:[{type:'and',filters:[]}],filters:{},status:{option:'online'}},sort:{price:'asc'}};
  const quote=await worker.fetch(new Request(origin+'/api/studio/buyout',{
    method:'POST',headers:{Origin:origin},body:JSON.stringify({realm:'international',plan})}),{},{});
  assert.deepEqual(await quote.json(),{status:'ok',id:'query-id',prices:[{amount:7,currency:'divine'}]});
  assert.deepEqual(calls,[
    'https://www.pathofexile.com/api/trade/search/Covens',
    'https://www.pathofexile.com/api/trade/fetch/trade-id?query=query-id',
  ]);
});

test('the mounted item catalogue compiles exact gem, cluster and Vaal searches on the local path',async t=>{
  const h=await harness(t,()=>assert.fail('known items must stay local'));
  for(const [text,realm,expected] of [
    ['21等 20品 啟蒙','tw',{type:'啟蒙輔助',misc:{gem_level:{min:21,max:21},quality:{min:20,max:20}},stats:[]}],
    ['賦予 4級 20%','international',{type:'Empower Support',misc:{gem_level:{min:4,max:4},quality:{min:20,max:20}},stats:[]}],
    ['8天賦 大型星團珠寶 弓類傷害','tw',{type:'巨型星團珠寶',stats:[
      {id:'enchant.stat_3086156145',value:{min:8,max:8}},{id:'enchant.stat_3948993189',value:{option:4}}]}],
    ['中型星團珠寶 4天賦 投射物傷害','tw',{type:'中型星團珠寶',stats:[
      {id:'enchant.stat_3086156145',value:{min:4,max:4}},{id:'enchant.stat_3948993189',value:{option:32}}]}],
    ['獵首 瓦出力量','tw',{name:'獵首',type:'皮革腰帶',misc:{corrupted:{option:'true'}},stats:[
      {id:'implicit.stat_734614379',value:{min:1}}]}],
    ['Headhunter 污染 敏捷5%','international',{name:'Headhunter',type:'Leather Belt',misc:{corrupted:{option:'true'}},stats:[
      {id:'implicit.stat_4139681126',value:{min:5}}]}],
    ['月光長弓','tw',{type:'月光長弓',stats:[]}],
  ]){
    const q=task(text,realm);
    const result=await h.api('resolve',q);
    assert.equal(result.status,'local',text);
    assert.equal(result.reply.action,'trade_search',text);
    assert.equal(result.inference.requests,0,text);
    const {query}=RoomCore.compile(RoomCore.create(text,realm,q.league,q.id),result.reply);
    assert.equal(query.type,expected.type,text);
    assert.equal(query.name,expected.name,text);
    assert.deepEqual(query.stats[0].filters,expected.stats,text);
    assert.deepEqual(query.filters.misc_filters?.filters,expected.misc,text);
  }
  assert.equal(h.calls.length,0);
  assert.equal(ledger(h).length,0);
});

test('the four-stage pipeline locks before interpreting text in eight representative requests',async t=>{
  const h=await harness(t,()=>assert.fail('local parsing and incompatible corruptions never use the model'));
  const affix=(id,min,max)=>({id,value:max===undefined?{min}:{min,max}});
  const cluster=option=>({id:'enchant.stat_3948993189',value:{option}});
  for(const [text,expected] of [
    ['血90 全抗80 混抗25 跑速30 異色鞋',{type:'異色鞋',stats:[affix(life,90),
      affix('pseudo.pseudo_total_elemental_resistance',80),affix('pseudo.pseudo_total_chaos_resistance',25),
      affix('pseudo.pseudo_increased_movement_speed',30)]}],
    ['血90全抗80混抗25跑速30異色鞋',{type:'異色鞋',stats:[affix(life,90),
      affix('pseudo.pseudo_total_elemental_resistance',80),affix('pseudo.pseudo_total_chaos_resistance',25),
      affix('pseudo.pseudo_increased_movement_speed',30)]}],
    ['中型星團 召喚物生命',{type:'中型星團珠寶',stats:[cluster(30)]}],
    ['8天賦 大型星團珠寶 弓類傷害',{type:'巨型星團珠寶',stats:[affix('enchant.stat_3086156145',8,8),cluster(4)]}],
    ['小型星團 火焰抗性',{type:'小型星團珠寶',stats:[cluster(46)]}],
    ['21等 20品 啟蒙',{type:'啟蒙輔助',stats:[],misc:{gem_level:{min:21,max:21},quality:{min:20,max:20}}}],
    ['獵首 瓦出力量',{name:'獵首',type:'皮革腰帶',stats:[affix('implicit.stat_734614379',1)],misc:{corrupted:{option:'true'}}}],
    ['法血 4水',{name:'魔血',stats:[affix('explicit.stat_2651470813',4,4)],misc:{mutated:{option:'false'}}}],
    ['失落同心 最大爆球',{name:'失落同心',type:'無形之戒',stats:[affix('implicit.stat_227523295',1)]}],
    ['250趴 箭袋弓',{name:'鰥寡之托',type:'粗製弓',stats:[affix('explicit.stat_1200678966',250)]}],
  ]){
    const req=task(text);
    const result=await h.api('resolve',req);
    assert.equal(result.status,'local',text);
    assert.equal(result.inference.requests,0,text);
    const {query}=RoomCore.compile(RoomCore.create(text,req.realm,req.league,req.id),result.reply);
    assert.equal(query.type,expected.type,text);
    assert.equal(query.name,expected.name,text);
    assert.deepEqual(query.stats[0].filters,expected.stats,text);
    assert.deepEqual(query.filters.misc_filters?.filters,expected.misc,text);
  }
  const incompatible=await h.api('resolve',task('獵首 瓦出撲殺'));
  assert.equal(incompatible.status,'needs_input');
  assert.equal(incompatible.inference.requests,0);
  assert.equal(incompatible.trace.trade.item.name,'獵首');
  assert.match(incompatible.reply.args.text,/腰帶的瓦爾隱性詞綴池沒有撲殺/);
  assert.equal(h.calls.length,0);
  assert.equal(ledger(h).length,0);
});

test('cluster clarification replays in its scope and writes only a verified scoped stat to D1',async t=>{
  const h=await harness(t,()=>assert.fail('a cluster question never uses the model'));
  const req=task('4天賦 中型星團 靈植養分');
  const pending=await h.api('resolve',req);
  assert.equal(pending.status,'needs_input');
  assert.equal(pending.trace.trade.item.type,'中型星團珠寶');
  const done=await reply(h,req,pending,'召喚物生命');
  assert.equal(done.status,'done');
  assert.equal(done.trace.unknown,undefined);
  assert.deepEqual(saved(h),[{t:'靈植養分',k:'stat',v:'enchant.stat_3948993189|30'}]);
  const replay=await h.api('resolve',task('中型星團 靈植養分 5天賦'));
  assert.equal(replay.status,'local');
  assert.deepEqual(replay.reply.args.stats,[{id:'enchant.stat_3948993189|30',min:null,max:null},
    {id:'enchant.stat_3086156145',min:5,max:5}]);
  for(const text of ['大型星團 靈植養分','頭盔 靈植養分','頭盔 召喚物生命']){
    const partial=await h.api('resolve',{...task(text),noAI:true});
    assert.equal(partial.status,'needs_input');
    assert.deepEqual(partial.trace.trade.stats,[]);
  }
  assert.equal(h.calls.length,0);
});

test('defence classes, bidirectional amounts and unique-only modifiers compile with zero paid calls',async t=>{
  const h=await harness(t,()=>assert.fail('these locally verified queries must not use a model'));
  const min=(id,value)=>({id,value:{min:value}});
  const allocation=(id,option=23572)=>({id:'explicit.stat_'+id,value:{option}});
  const source=[
    ['護甲底子鞋 30跑',{category:'armour.boots',defences:{ar:{min:1}},stats:[min('pseudo.pseudo_increased_movement_speed',30)]}],
    ['護甲鞋 30跑',{category:'armour.boots',defences:{ar:{min:1}},stats:[min('pseudo.pseudo_increased_movement_speed',30)]}],
    ['閃避頭',{category:'armour.helmet',defences:{ev:{min:1}},stats:[]}],
    ['ES胸',{category:'armour.chest',defences:{es:{min:1}},stats:[]}],
    ['護甲ES盾',{category:'armour.shield',defences:{ar:{min:1},es:{min:1}},stats:[]}],
    ['閃避ES裝盾',{category:'armour.shield',defences:{ev:{min:1},es:{min:1}},stats:[]}],
    ['護甲閃避基底頭',{category:'armour.helmet',defences:{ar:{min:1},ev:{min:1}},stats:[]}],
    ['護甲ES基底手',{category:'armour.gloves',defences:{ar:{min:1},es:{min:1}},stats:[]}],
    ['能量護盾裝胸',{category:'armour.chest',defences:{es:{min:1}},stats:[]}],
    ['閃避底子手',{category:'armour.gloves',defences:{ev:{min:1}},stats:[]}],
    ['血100全抗90混沌抗25紫晶戒指',{type:'紫晶戒指',stats:[
      min(life,100),min('pseudo.pseudo_total_elemental_resistance',90),min('pseudo.pseudo_total_chaos_resistance',25)]}],
    ['1200血900全抗25混沌抗30跑紫晶戒指',{type:'紫晶戒指',stats:[
      min(life,1200),min('pseudo.pseudo_total_elemental_resistance',900),min('pseudo.pseudo_total_chaos_resistance',25),
      min('pseudo.pseudo_increased_movement_speed',30)]}],
    ['血1200全抗900混沌抗25跑30紫晶戒指',{type:'紫晶戒指',stats:[
      min(life,1200),min('pseudo.pseudo_total_elemental_resistance',900),min('pseudo.pseudo_total_chaos_resistance',25),
      min('pseudo.pseudo_increased_movement_speed',30)]}],
    ['三項 憎恨基礎暴率 紀律擊回',{name:'看守之眼',type:'三相珠寶',stats:[
      {id:'explicit.stat_2753985507'},{id:'explicit.stat_3765507527'}]}],
    ['三項 受元素淨化影響時，1% 全部最大元素抗性',{name:'看守之眼',type:'三相珠寶',stats:[
      min('explicit.stat_3234824465',1)]}],
    ['三項珠寶 使用驕傲時有 10% 機率造成兩倍傷害',{name:'看守之眼',type:'三相珠寶',stats:[
      min('explicit.stat_3371719014',10)]}],
    ['藍王對碰 屍骨盟約',{name:'禁忌血肉',type:'鈷藍珠寶',stats:[allocation('2460506030')]}],
    ['紅王對碰 屍骨盟約',{name:'禁忌烈焰',type:'赤紅珠寶',stats:[allocation('1190333629')]}],
    ['對碰 屍骨盟約',{category:'jewel',group:'count',stats:[allocation('2460506030'),allocation('1190333629')]}],
    ['對碰',{category:'jewel',group:'count',stats:[{id:'explicit.stat_2460506030'},{id:'explicit.stat_1190333629'}]}],
    ['三球鞋',{name:'芮勒蓋許的急躁',type:'儀式短靴',stats:[]}],
    ['大CI',{name:'薛朗的護身長袍',type:'秘術長衣',stats:[]}],
    ['軍團珠寶',{type:'永恆珠寶',stats:[]}],
    ['獵首 瓦出力量',{name:'獵首',type:'皮革腰帶',corrupted:true,stats:[min('implicit.stat_734614379',1)]}],
    ['獵首 瓦爾 火焰抗性 16%',{name:'獵首',type:'皮革腰帶',corrupted:true,stats:[min('implicit.stat_3372524247',16)]}],
    ['護甲手 污染寶石等級+1',{category:'armour.gloves',defences:{ar:{min:1}},corrupted:true,stats:[
      min('implicit.stat_2843100721',1)]}],
    ['鈷藍珠寶 隱性免疫腐化之血',{type:'鈷藍珠寶',corrupted:true,stats:[{id:'implicit.stat_1658498488'}]}],
    ['紫晶戒指 生命110 大抗80 攻速15 20施速 爆傷30 40暴率',{type:'紫晶戒指',stats:[
      min(life,110),min('pseudo.pseudo_total_elemental_resistance',80),min('pseudo.pseudo_total_attack_speed',15),
      min('pseudo.pseudo_total_cast_speed',20),min('pseudo.pseudo_global_critical_strike_multiplier',30),
      min('pseudo.pseudo_global_critical_strike_chance',40)]}],
  ];
  for(const [text,expected] of source){
    const req=task(text);
    const result=await h.api('resolve',req);
    assert.equal(result.status,'local',text);
    assert.equal(result.inference.requests,0,text);
    const {query}=RoomCore.compile(RoomCore.create(text,req.realm,req.league,req.id),result.reply);
    assert.equal(query.name,expected.name,text);
    assert.equal(query.type,expected.type,text);
    assert.equal(query.filters.type_filters?.filters.category.option,expected.category,text);
    assert.deepEqual(query.filters.armour_filters?.filters,expected.defences,text);
    assert.equal(query.filters.misc_filters?.filters.corrupted?.option,expected.corrupted?'true':undefined,text);
    assert.equal(query.stats[0].type,expected.group??'and',text);
    assert.deepEqual(query.stats[0].filters,expected.stats,text);
  }
  for(const text of ['獵首 瓦出撲殺','獵首 瓦出免疫腐化之血',
    '獵首 受元素淨化影響時 1% 全部最大元素抗性','三項 Always Scorch while affected by Anger']){
    const result=await h.api('resolve',{...task(text),noAI:true});
    assert.equal(result.status,'needs_input',text);
    assert.equal(result.inference.requests,0,text);
  }
  assert.deepEqual(h.calls,[]);
  assert.deepEqual(ledger(h),[]);
});

test('every local Watcher aura stat can resolve by its official name in both languages',()=>{
  const catalogue=new URL('../catalog/',import.meta.url);
  const ids=new Set(JSON.parse(readFileSync(new URL('watchers-eye-ids.json',catalogue),'utf8')));
  const rows=gunzipSync(readFileSync(new URL('stat-catalog.tsv.gz',catalogue))).toString().split('\n');
  for(const row of rows){
    const [id,,tw,,en]=row.split('\t');
    if(!ids.delete(id))continue;
    for(const [name,label] of [['看守之眼',tw],["Watcher's Eye",en]]){
      const found=RoomItems.exclusive(label.normalize('NFKC').toLowerCase(),{name});
      assert.equal(found?.id,id,label);
    }
  }
  assert.deepEqual([...ids],[]);
});

test('classified fields teach validated criteria and quick search reuses clauses at new amounts',async t=>{
  const h=await harness(t,()=>assert.fail('local teaching and learned quick search use no Gemini'),geminiConfigured);
  const fields={equipment:'火袍',implicit:'插槽+1',stat:'血100、火炕40、最小紅球',status:'6L 未複製 未鑑定 85等'};
  const classified=await h.api('classify',{realm:'tw',league:'Standard',fields});
  assert.deepEqual(classified.pending,{});
  assert.equal(classified.plan.query.name,'烈炎之袍');
  assert.deepEqual(classified.plan.query.filters.misc_filters.filters,{
    corrupted:{option:'true'},mirrored:{option:'false'},identified:{option:'false'},ilvl:{min:85},
  });
  assert.deepEqual(classified.plan.query.filters.socket_filters.filters,{links:{min:6}});
  const cached=h.db.prepare('SELECT slot,term FROM airoom_classified_terms').all();
  assert.ok(cached.some(row=>row.slot==='stat'&&row.term==='火炕40'));
  const known=task('火袍');
  const direct=await h.api('memory',known);
  assert.equal(direct.trace.memory,true);
  assert.equal(direct.reply.id,known.id);
  assert.equal((await h.api('resolve',known)).trace.memory,true);
  assert.deepEqual(await h.api('memory',task('裂地裝備')), {status:'miss'});
  const req=task('火袍 插槽+2 血110 火炕45 最小紅球 6L 未複製');
  const result=await h.api('resolve',{...req,noAI:false,autoResearch:true});
  assert.equal(result.status,'local');
  assert.equal(result.trace.memory,true);
  assert.deepEqual(Object.fromEntries(result.reply.args.stats.map(row=>[row.id,row.min])),{
    'implicit.stat_2843100721':2,[life]:110,[resistance]:45,'explicit.stat_3706959521':1,
  });
  assert.equal(result.reply.args.mirrored,false);
  assert.equal(result.inference.requests,0);
});

test('scope-specific ambiguous Vaal choices preserve the other fields and only confirmed choices are taught',async t=>{
  const h=await harness(t,()=>assert.fail('known ambiguity must be offered for confirmation'),geminiConfigured);
  const fields={equipment:'火袍',implicit:'召喚物+1',stat:'血80',status:'未複製'};
  const req={realm:'tw',league:'Standard',fields};
  const pending=await h.api('classify',req);
  assert.equal(pending.plan.query.name,'烈炎之袍');
  assert.deepEqual(Object.keys(pending.pending),['implicit']);
  assert.equal(pending.pending.implicit.length,2);
  assert.ok(pending.pending.implicit.every(option=>/召喚物/u.test(option.label)));
  assert.equal(h.db.prepare("SELECT COUNT(*) AS n FROM airoom_classified_terms WHERE slot='implicit'").get().n,0);
  const choice=pending.pending.implicit.find(option=>option.label.includes('插槽'));
  const forged=[choice.ticket[0].replace('3604946673','0000000000'),choice.ticket[1]];
  const rejected=await h.api('classify',{...req,selections:{...pending.confirmed,implicit:forged}});
  assert.ok(rejected.pending.implicit);
  const accepted=await h.api('classify',{...req,selections:{...pending.confirmed,implicit:choice.ticket}});
  assert.deepEqual(accepted.pending,{});
  assert.ok(accepted.reply.args.stats.some(row=>row.id==='implicit.stat_3604946673'));
  const quick=await h.api('resolve',{...task('火袍 召喚物+2 未複製'),noAI:false,autoResearch:true});
  assert.equal(quick.status,'local');
  assert.ok(quick.reply.args.stats.some(row=>row.id==='implicit.stat_3604946673'&&row.min===2));
  assert.equal(quick.inference.requests,0);
});

test('classification cannot borrow another slot and only offers the relevant dictionary to Gemini',async t=>{
  const h=await harness(t,payload=>{
    assert.deepEqual(Object.keys(payload),['slot','text','dictionary']);
    assert.equal(payload.slot,'equipment');
    assert.equal(payload.text,'烈炎支袍');
    return payload.dictionary.find(row=>row.label==='烈炎之袍')?.id??null;
  },geminiConfigured);
  const accepted=await h.api('classify',{realm:'tw',league:'Standard',fields:{equipment:'烈炎支袍'}});
  assert.equal(accepted.reply.args.item.name,'烈炎之袍');
  assert.equal(h.calls.length,1);
  const slots=await h.api('classify',{realm:'tw',league:'Standard',fields:{equipment:'火袍',stat:'未汙染',status:'6L'}});
  assert.deepEqual(Object.keys(slots.pending),['stat']);
  assert.ok(!slots.reply.args.corrupted);
  assert.equal(slots.reply.args.links,6);
});
