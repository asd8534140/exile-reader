import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {join} from 'node:path';
import {DatabaseSync} from 'node:sqlite';
import test from 'node:test';
import {pathToFileURL} from 'node:url';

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
    const user=body.messages.find(message=>message.role==='user').content;
    const context=JSON.parse(user.split('\n').at(-1));
    calls.push(context);
    const answer=await model(context,calls.length,url,body);
    if (answer instanceof Response) return answer;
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
  async function send(op, body) {
    return worker.fetch(new Request(origin+'/api/studio/'+op,{method:'POST',
      headers:{Origin:origin,'Content-Type':'application/json',...(cookie?{Cookie:cookie}:{})},body:JSON.stringify(body)}),
      env,{waitUntil:promise=>work.push(promise)});
  }
  const login=await send('login',{code:env.ROOM_TOKEN});
  assert.equal(login.status,200);
  cookie=login.headers.get('Set-Cookie').split(';')[0];
  const api=async (op,data)=>(await send(op,data)).json();
  const finish=async id=>{await Promise.all(work.splice(0));return api('get',{id});};
  return {api,finish,calls,db};
}

const task = (text,realm='tw') => ({id:crypto.randomUUID(),expires:Date.now()+1800000,realm,league:'Standard',text});
const submit = async (h,request) => {
  assert.equal((await h.api('resolve',request)).status,'running');
  return h.finish(request.id);
};
const reply = async (h,request,last,answer) => {
  const result=await h.api('answer',{id:request.id,questionId:last.question.id,answer});
  return result.status==='running'?h.finish(request.id):result;
};
const saved = h => h.db.prepare("SELECT rule_json FROM airoom_v15_knowledge WHERE source='user-confirmed'").all()
  .map(row=>JSON.parse(row.rule_json));
const ledger = h => h.db.prepare('SELECT state,note FROM ledger ORDER BY id').all();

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
    assert.equal(payload.original,'戒指、元氣額度最多87、火抗29，2D以內');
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

test('compact questions preserve context for short natural language answers',async t=>{
  const h=await harness(t,(payload,round)=>{
    if (round===1) return {q:'續戰容量是最大生命還是能量護盾？'};
    assert.equal(payload.dialogue.answer,'只看血量');
    assert.equal(payload.dialogue.original,'鞋子、續戰容量88、跑速26，3D內');
    assert.ok(payload.dialogue.previousIntent.conditions.length);
    return {m:[['s','續戰容量',life]]};
  });
  const request=task('鞋子、續戰容量88、跑速26，3D內');
  const first=await submit(h,request);
  assert.equal(first.status,'needs_input');
  assert.match(first.reply.args.text,/續戰容量是最大生命還是能量護盾/);
  const second=await reply(h,request,first,'只看血量');
  const result=await reply(h,request,second,'確認本次');
  assert.equal(result.status,'done');
  assert.deepEqual(result.reply.args.stats.map(row=>row.min),[88,26]);
});

test('a reply at the token cap keeps the truncation status and never retries or learns',async t=>{
  const h=await harness(t,(_payload,_round,_url,request)=>{
    assert.equal(request.max_tokens,500);
    return Response.json({content:[{type:'text',text:'{"m":[["s","元氣額度","最大生命"]]}' }],
      stop_reason:'max_tokens',usage:{input_tokens:625,output_tokens:500}});
  });
  const result=await submit(h,task('戒指、元氣額度最多87、火抗29，2D以內'));
  assert.equal(result.inference.code,'response_truncated');
  assert.equal(result.tradePlan,undefined);
  assert.equal(h.calls.length,1);
  assert.equal(ledger(h).length,1);
  assert.deepEqual(saved(h),[]);
});

test('empty candidate scope can express intent, research official data, and validate only after confirmation',async t=>{
  const parsed=intent('戒指',['生命最多 87','火抗至少 29','不超過 2 神聖石']);
  const h=await harness(t,(payload,round)=>{
    assert.equal(payload.original,'戒指、元氣額度最多87、火抗29，2D以內');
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
  assert.deepEqual(saved(h),[]);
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

test('keeps full ordered task history and previously understood conditions through freeform replies',async t=>{
  const texts=['先看續航','不要只有護盾','我通常要多扛一擊','主要看血條'];
  const h=await harness(t,(payload,round)=>{
    assert.equal(payload.original,'鞋子、續戰容量88、跑速26，3D內');
    if(round>1) {
      assert.deepEqual(payload.dialogue.history.map(x=>x.answer),texts.slice(0,round-1));
      assert.ok(payload.dialogue.previousIntent.conditions.length);
    }
    const parsed=intent('鞋子',['88 的續戰數值','跑速26','3神聖石上限']);
    if(round<=4)return draft(parsed,[],`請說明效果第 ${round} 點。`);
    return draft(parsed,[map('續戰容量','最大生命')]);
  });
  const request=task('鞋子、續戰容量88、跑速26，3D內');
  let progress=await submit(h,request);
  for(const answer of texts)progress=await reply(h,request,progress,answer);
  assert.equal(h.calls.length,5);
  assert.equal(progress.inference.requests,5);
  assert.match(progress.reply.args.text,/續戰容量.+最大生命/);
  const done=await reply(h,request,progress,'對的');
  assert.deepEqual(done.reply.args.price,{currency:'divine',max:3});
  assert.deepEqual(done.reply.args.stats.map(x=>x.min),[88,26]);
  assert.deepEqual(saved(h),[]);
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
  assert.equal((await h.api('resolve',request)).status,'running');
  await started;
  assert.equal((await h.api('cancel',request)).status,'cancelled');
  release();
  assert.equal((await h.finish(request.id)).status,'cancelled');
  assert.equal(h.calls.length,1);
  assert.equal(ledger(h)[0].state,'settled');
  assert.deepEqual(saved(h),[]);
});

test('supports two bounded research rounds and independently validates the original roll',async t=>{
  const h=await harness(t,(payload,round)=>{
    if(round===1)return {tool:'lookup',queries:[{kind:'equipment',query:'箭袋弓'}]};
    if(round===2) {
      assert.ok(payload.evidence[0].rows.some(row=>row.label==='鰥寡之托'));
      return {tool:'lookup',queries:[{kind:'stat',query:'explicit.stat_1200678966'}]};
    }
    assert.equal(payload.remainingLookups,0);
    assert.ok(payload.evidence[1].rows.some(row=>row.id==='explicit.stat_1200678966'));
    return draft(intent('鰥寡之托',['原文百分比下限']),
      [map('243%以上','explicit.stat_1200678966')]);
  });
  const result=await submit(h,task('幫我找243%以上的箭袋弓，2D以內'));
  assert.deepEqual(result.reply.args.stats,[{id:'explicit.stat_1200678966',min:243,max:null}]);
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
      assert.deepEqual(payload.previousIntent,parsed);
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
