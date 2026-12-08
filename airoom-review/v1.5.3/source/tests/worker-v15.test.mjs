// Local integration tests use the assembled Worker, SQLite and a stub for Anthropic.
import assert from 'node:assert/strict';
import { readFileSync, writeFileSync } from 'node:fs';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import test from 'node:test';
import { pathToFileURL } from 'node:url';

const output = process.env.AIROOM_BUILD;
const worker = (await import(pathToFileURL(join(output, 'worker-v1.5.mjs')))).default;
const migration = readFileSync(join(output, 'd1-v1.5.sql'), 'utf8');
const origin = 'https://worker.example.test';
const aliasPrompt = '戒指 最大血量80（「最大血量」是「最大生命」的別名）';

function makeDB(db) {
  const prepare = (sql, values = []) => ({
    bind: (...params) => prepare(sql, params),
    first: async () => db.prepare(sql).get(...values) ?? null,
    all: async () => ({ results: db.prepare(sql).all(...values) }),
    execute: () => {
      const row = db.prepare(sql).run(...values);
      return { meta: { changes: row.changes, last_row_id: row.lastInsertRowid } };
    },
    run: async () => prepare(sql, values).execute(),
  });
  return {
    prepare,
    async batch(statements) {
      db.exec('BEGIN');
      try {
        const result = statements.map(statement => statement.execute());
        db.exec('COMMIT');
        return result;
      } catch (error) {
        db.exec('ROLLBACK');
        throw error;
      }
    },
  };
}

async function setup(t, options = {}) {
  const scratch = mkdtempSync(join(tmpdir(), 'airoom-worker-test-'));
  const filename = join(scratch, 'room.sqlite');
  let db = new DatabaseSync(filename);
  db.exec(`
    CREATE TABLE ledger (id INTEGER PRIMARY KEY, ts REAL, provider TEXT, model TEXT,
      amount REAL, state TEXT, note TEXT);
    CREATE TABLE prices (key TEXT PRIMARY KEY, verified_on TEXT, source TEXT, in_per_mtok REAL, out_per_mtok REAL);
    INSERT INTO prices VALUES('anthropic/test-claude','2026-11-29','fixture',3,15);
    INSERT INTO prices VALUES('openai/test-gpt','2026-11-29','fixture',2,8);
    CREATE TABLE rate (bucket TEXT PRIMARY KEY,n INTEGER);
    CREATE TABLE nonces (nonce TEXT PRIMARY KEY,ts REAL);
    CREATE TABLE rules (id INTEGER PRIMARY KEY, term TEXT, kind TEXT, value TEXT, status TEXT);
    INSERT INTO rules VALUES(1,'最大生命池','stat','pseudo.pseudo_total_life','verified');
  `);
  db.exec(migration);
  db.exec(migration);
  if(options.retired){
    db.exec(`INSERT INTO airoom_v15_knowledge
       (collection,rule_key,rule_json,sources_json,source,catalog_version)
       VALUES('alias','澄曜生機','{"t":"澄曜生機","k":"stat","v":"pseudo.pseudo_total_life"}','[]','claude-verified','poe1-3.30');`);
    db.exec("INSERT INTO ledger(ts,provider,model,amount,state,note) VALUES(0,'anthropic','test-claude',0.001,'settled','acceptance evidence')");
  }
  const env = { DB: makeDB(db), ROOM_TOKEN: 'fixture-room-token', ROOM_REAL_API: '1',
    ANTHROPIC_API_KEY: 'fixture-provider-key', ANTHROPIC_MODEL: 'test-claude' };
  if(options.r8){
    const nativeFetch=globalThis.fetch.bind(globalThis);
    env.AIROOM_R8={fetch:async request=>nativeFetch(options.r8,{method:'POST',
      headers:{'Content-Type':'application/json'},body:await request.text()})};
  }
  if(options.gpt)Object.assign(env,{AIROOM_V15_GPT:'1',OPENAI_API_KEY:'fixture-provider-key',OPENAI_MODEL:'test-gpt'});
  const work = [];
  const calls = [];
  const intercept = t.mock.method(globalThis, 'fetch', async (url, init) => {
    const request = JSON.parse(init.body);
    const prompt = request.messages.find(message=>message.role==='user').content;
    const isGPT=url==='https://api.openai.com/v1/chat/completions';
    assert.ok(isGPT||url==='https://api.anthropic.com/v1/messages');
    const provider=isGPT?'openai':'anthropic';
    calls.push({url,prompt,provider,maxTokens:request.max_tokens??request.max_completion_tokens});
    if(options.gate)await options.gate;
    if(options.httpError)return Response.json({error:'fixture'},{status:options.httpError});
    const context=JSON.parse(prompt.split('\n').at(-1));
    const {id,realm}=context;
    const answer=options.researchAnswer?.(context,provider)??options.answer??
      {v:1,id,realm,action:'answer',args:{text:'一般遊戲知識'}};
    const text=options.raw??JSON.stringify(answer);
    if(isGPT)return Response.json({choices:[{message:{content:text},finish_reason:'stop'}],
      usage:{prompt_tokens:80,completion_tokens:30}});
    return Response.json({content:[{type:'text',text}],stop_reason:options.stopReason??'end_turn',
      usage:{input_tokens:options.inputTokens??90,output_tokens:options.outputTokens??32}});
  });
  t.after(() => { intercept.mock.restore(); db.close(); rmSync(scratch, { recursive: true, force: true }); });
  async function request(op, data, headers = {}) {
    const payload = ['resolve','app_resolve'].includes(op) && data ? {noAI:false,...data} : data;
    return (options.worker ?? worker).fetch(new Request(origin + '/api/studio/' + op, {
      method: data == null ? 'GET' : 'POST',
      headers: { Origin: origin, ...(data == null ? {} : { 'Content-Type': 'application/json' }), ...headers },
      body: payload == null ? undefined : JSON.stringify(payload),
    }), env, { waitUntil: promise => work.push(promise) });
  }
  async function login() {
    const r = await request('login', { code: env.ROOM_TOKEN });
    assert.equal(r.status, 200);
    const cookie = r.headers.get('Set-Cookie');
    assert.match(cookie, /HttpOnly; SameSite=Strict/);
    assert.ok(!cookie.includes(env.ROOM_TOKEN));
    return cookie.split(';')[0];
  }
  const cookie = await login();
  return {
    env, work, calls, request, web: (op, data) => request(op, data, { Cookie: cookie }),
    native: (op, data) => request('app_' + op, data, { Authorization: 'Bearer ' + env.ROOM_TOKEN,
      'X-Nonce': crypto.randomUUID(), 'X-Time': String(Date.now() / 1000) }),
    sql: sql => db.prepare(sql).all(),
    reopen: () => { db.close(); db = new DatabaseSync(filename); env.DB = makeDB(db); },
  };
}

const task = (text, id = crypto.randomUUID()) => ({ id, text, realm: 'tw', league: '巫影密會', expires: Date.now() + 1_700_000 });
const data = response => response.json();

test('Cloud page, approved seed, range, and legacy room rules use zero Claude calls', async t => {
  const f = await setup(t);
  const page = await worker.fetch(new Request(origin + '/studio/'), f.env);
  assert.equal(page.status, 200);
  assert.doesNotMatch(await page.text(), /127\.0\.0\.1/);
  assert.match(await (await worker.fetch(new Request(origin + '/'), f.env)).text(), /教學聊天室/);
  for (const count of [2,3,4]) {
    const result = await f.web('resolve', task(count + '水穢生魔血')).then(data);
    assert.deepEqual(result.reply.args.rolls, [{ id:'explicit.stat_2651470813', min:count, max:count }]);
    assert.equal(result.inference.requests, 0);
  }
  const out = await f.web('resolve', task('5水穢生魔血')).then(data);
  assert.equal(out.reply.action, 'clarify');
  assert.match(out.reply.args.text, /2–4/);
  const legacy = await f.web('resolve', task('戒指 最大生命池90')).then(data);
  assert.equal(legacy.reply.args.stats[0].min, 90);
  assert.equal(f.calls.length, 0);
});

test('Auth, origin, and nonce protection retain the App path', async t => {
  const f = await setup(t);
  assert.equal((await f.request('resolve', task('4水穢生魔血'))).status, 401);
  assert.equal((await f.request('login', { code:f.env.ROOM_TOKEN }, { Origin:'https://other.example' })).status, 403);
  const first = await f.native('knowledge', { after:0 });
  assert.equal(first.status, 200);
  assert.equal((await first.json()).events[0].rule.suffix, '水');
});

test('Deduplicates concurrent general questions and settles usage once', async t => {
  let release;
  const gate = new Promise(done => { release = done; });
  const f = await setup(t, { gate });
  const a = task('一般問答：如何重置天賦？'), b = task(a.text);
  try {
    for (const status of await Promise.all([f.web('resolve', a).then(data), f.native('resolve', b).then(data)]))
      assert.equal(status.status, 'running');
  } finally {
    release();
  }
  await Promise.all(f.work);
  assert.equal(f.calls.length, 1);
  const results = await Promise.all([f.web('get', a).then(data), f.native('get', b).then(data)]);
  assert.deepEqual(results.map(x => x.inference.requests).sort(), [0,1]);
  const billed = results.find(x => x.inference.requests === 1);
  assert.equal(billed.inference.tokens.input_tokens, 90);
  assert.equal(billed.inference.costUsd, 0.00075);
  assert.deepEqual(results.map(x => x.reply.id), [a.id,b.id]);
  const [ledger] = f.sql('SELECT amount,state FROM ledger');
  assert.equal(ledger.amount, 0.00075);
  assert.equal(ledger.state, 'settled');
});

test('Confirms an explicit alias against the official catalog, then saves and reuses it without Claude', async t => {
  const f = await setup(t);
  const a = task(aliasPrompt);
  const proposal = await f.web('resolve', a).then(data);
  assert.equal(proposal.reply.action, 'clarify');
  assert.equal(proposal.confirmation.label, '最大生命');
  assert.equal(f.sql("SELECT count(*) AS count FROM airoom_v15_knowledge WHERE source<>'owner-confirmed'")[0].count, 1);
  const saved = await f.web('resolve', {...a,confirmAlias:true}).then(data);
  assert.equal(saved.inference.learned.t, '最大血量');
  f.reopen();
  const again = await f.native('resolve', task('戒指 最大血量92')).then(data);
  assert.equal(again.inference.requests, 0);
  assert.equal(again.reply.args.stats[0].min, 92);
  const full = await f.native('knowledge', { after:0 }).then(data);
  const delta = await f.native('knowledge', { stream:full.stream, after:1 }).then(data);
  assert.equal(delta.events.find(x=>x.rule.k==='stat').rule.t, '最大血量');
  assert.equal(f.calls.length, 0);
});

test('Equipment ambiguity, exact official bases and approved aliases use zero Claude calls', async t => {
  const f = await setup(t);
  const q = await f.web('resolve', task('箭袋 弓')).then(data);
  assert.equal(q.status,'needs_input');
  assert.equal(q.inference.code,'ambiguous_equipment');
  assert.deepEqual(q.choices,['箭袋','弓']);
  for(const [text,category] of [['弓','weapon.bow'],['箭袋','armour.quiver']]){
    const result=await f.web('resolve',task(text)).then(data);
    assert.equal(result.inference.requests,0);
    assert.equal(result.reply.args.category,category);
  }
  for(const [text,type] of [['脊弓','脊弓'],['Spine Bow','脊弓'],['刺鋒箭袋','刺鋒箭袋'],['油鞋','刺殺者之靴']]){
    const result=await f.web('resolve',task(text)).then(data);
    assert.equal(result.inference.requests,0);
    assert.equal(result.reply.args.item.type,type);
  }
  const unknown=await f.web('resolve',task('戒指 三抗100')).then(data);
  assert.equal(unknown.inference.code,'parse_failed');
  assert.match(unknown.reply.args.text,/總和/);
  assert.equal(f.calls.length,0);
  assert.equal(f.sql('SELECT * FROM ledger').length,0);
});

for (const sample of [
  {code:'response_truncated',raw:'{"v":1',stopReason:'max_tokens',inputTokens:227,outputTokens:500},
  {code:'invalid_json',raw:'{"v":1',stopReason:'end_turn'},
  {code:'validation_failed',answer:{v:1,action:'trade_search',args:{category:'weapon.bow'}}},
  {code:'api_error',httpError:429},
]) test('Separates Claude failures: '+sample.code, async t => {
  const f=await setup(t,sample);
  const query=task('一般問答：如何重置天賦？');
  assert.equal((await f.web('resolve',query).then(data)).status,'running');
  await Promise.all(f.work);
  const outcome=await f.web('get',query).then(data);
  assert.equal(outcome.status,'failed');
  assert.equal(outcome.inference.code,sample.code);
  assert.equal(f.calls[0].maxTokens,500);
  assert.equal(f.calls.length,1);
  assert.equal(f.sql("SELECT count(*) AS count FROM airoom_v15_knowledge WHERE source<>'owner-confirmed'")[0].count,1);
  assert.equal(outcome.diagnostics,undefined);
  if(sample.httpError){
    assert.match(outcome.inference.error,/HTTP 429/);
    assert.equal(outcome.inference.ledgerState,'reserved');
  }else{
    assert.equal(outcome.inference.ledgerState,'settled');
    assert.equal(outcome.inference.stopReason,sample.stopReason??'end_turn');
    assert.ok(JSON.parse(f.sql('SELECT outcome FROM airoom_v15_jobs')[0].outcome).diagnostics.rawReply);
  }
  if(sample.code==='response_truncated'){
    assert.equal(outcome.inference.tokens.input_tokens,227);
    assert.equal(outcome.inference.tokens.output_tokens,500);
  }
  if(sample.code==='validation_failed')assert.match(outcome.inference.validationReason,/一般問答/);
});

test('Existing and campaign budgets stop additional charges prior to fetch', async t => {
  const f = await setup(t);
  await f.env.DB.prepare("INSERT INTO ledger(ts,provider,model,amount,state,note) VALUES(0,'anthropic','test-claude',0.99,'reserved','AIROOM-v1.5:prior')").run();
  const query = task('一般問答：如何重置天賦？');
  await f.web('resolve', query);
  await Promise.all(f.work);
  const result = await f.web('get', query).then(data);
  assert.equal(result.status, 'failed');
  assert.match(result.inference.error, /額度不足/);
  assert.equal(f.calls.length, 0);
  await f.env.DB.prepare("UPDATE ledger SET amount=1.99,note='old classroom'").run();
  const newTask = task('一般問答：如何重置昇華？');
  await f.web('resolve', newTask);
  await Promise.all(f.work);
  const legacyLimit = await f.web('get', newTask).then(data);
  assert.equal(legacyLimit.status, 'failed');
  assert.equal(f.calls.length, 0);
});

test('Cancellation keeps billing real but suppresses writeback for a fully cancelled job', async t => {
  let release;
  const gate = new Promise(done => { release = done; });
  const f = await setup(t, { gate });
  const query = task('一般問答：如何重置天賦？');
  try {
    await f.native('resolve', query);
    assert.equal((await f.native('cancel', query).then(data)).status, 'cancelled');
  } finally {
    release();
  }
  await Promise.all(f.work);
  assert.equal((await f.native('get', query).then(data)).status, 'cancelled');
  assert.equal(f.sql("SELECT count(*) AS count FROM airoom_v15_knowledge WHERE source<>'owner-confirmed'")[0].count, 1);
});

test('User-confirmed Widowhail alias uses no paid API and is saved once with provenance', async t => {
 const f=await setup(t);
 for(const [text,realm,expected] of [
   ['箭袋弓','tw',{name:'鰥寡之托',type:'粗製弓'}],
   ['幫我查箭袋弓多少錢','tw',{name:'鰥寡之托',type:'粗製弓'}],
   ['箭袋弓','international',{name:'Widowhail',type:'Crude Bow'}],
   ['幫我買箭袋弓，2D以內','tw',{name:'鰥寡之托',type:'粗製弓'}],
 ]){
   const result=await f.native('resolve',{...task(text),realm}).then(data);
   assert.equal(result.status,'local',JSON.stringify(result));
   assert.equal(result.inference.requests,0);
   assert.deepEqual(result.reply.args.item,expected);
   if(text.includes('2D'))assert.deepEqual(result.reply.args.price,{currency:'divine',max:2});
 }
 const sync=await f.native('knowledge',{stream:null,after:0}).then(data);
 const selected=sync.events.filter(x=>x.key==='箭袋弓');
 assert.equal(selected.length,1);
 assert.deepEqual(selected[0].rule,{t:'箭袋弓',k:'unique',v:'Widowhail',tw:'鰥寡之托'});
 assert.equal(selected[0].state,'verified');
 assert.equal(f.calls.length,0);
 assert.equal(f.sql('SELECT * FROM ledger').length,0);
});

test('Retirement drops only the test alias and invalidates its old stream', async t => {
 const f=await setup(t,{retired:true});
 const stream=f.sql("SELECT value FROM airoom_v15_meta WHERE key='stream'")[0].value;
 const page=await f.native('knowledge',{stream,after:2}).then(data);
 assert.equal(page.reset,true,JSON.stringify(page));
 assert.notEqual(page.stream,stream);
 assert.deepEqual(page.events.map(x=>x.collection),['scoped','alias']);
 assert.deepEqual(page.events.map(x=>x.rule.t??x.rule.suffix),['水','箭袋弓']);
 assert.equal(f.sql('SELECT count(*) AS n FROM ledger')[0].n,1);
 assert.equal(f.calls.length,0);
});

test('Native price keeps the original item clipboard, even for a named unique', async t => {
 const f=await setup(t);
 const clipboard='稀有度：傳奇\n魔血\n重革腰帶\n--------\n物品等級：85';
 const result=await f.native('resolve',task('查價\n'+clipboard)).then(data);
 assert.equal(result.reply?.action,'price_item',JSON.stringify(result));
 assert.equal(result.reply.args.item,clipboard);
 assert.equal(f.calls.length,0);
});

// The archived Worker initializes older shared globals, so run this reproduction last.
const widowhailStat='explicit.stat_1200678966';
const matchWidowhail={verdict:'matched',matches:[{index:0,id:widowhailStat}]};
const scopedRows=f=>f.sql("SELECT rule_json,source FROM airoom_v15_knowledge WHERE collection='scoped' AND rule_key LIKE '%implicit-percent%'");

test('Unresolved Widowhail is studied with just the saved identity and 250 percent, then replayed locally',async t=>{
  const f=await setup(t,{gpt:true,researchAnswer:(ctx,provider)=>{
    assert.equal(provider,'anthropic');
    assert.deepEqual(ctx.known,{item:{type:'粗製弓',name:'鰥寡之托'},stats:[]});
    assert.equal(ctx.unresolved[0].text,'250%以上');
    assert.deepEqual(ctx.unresolved[0].candidates[0].bounds,{min:250,max:null,unit:'%'});
    assert.match(ctx.unresolved[0].candidates[0].sources.join(' '),/handoff.15/);
    return matchWidowhail;
  }});
  const q=task('250%以上的箭袋弓');
  assert.equal((await f.web('resolve',q).then(data)).status,'running');
  await Promise.all(f.work);
  const result=await f.web('get',{id:q.id}).then(data);
  assert.equal(result.status,'done');
  assert.deepEqual(result.reply.args,{item:{type:'粗製弓',name:'鰥寡之托'},
    stats:[{id:widowhailStat,min:250,max:null}]});
  assert.equal(result.inference.requests,1);
  assert.equal(f.calls.length,1);
  assert.deepEqual(scopedRows(f).map(row=>[JSON.parse(row.rule_json),row.source]),
    [[{item:'widowhail',pattern:'implicit-percent',stat:widowhailStat},'claude-verified']]);
  const sync=await f.native('knowledge',{after:0}).then(data);
  assert.ok(sync.events.some(e=>e.collection==='scoped'&&e.rule.stat===widowhailStat));
  f.reopen();
  for(const [phrase,min,max,realm] of [
    ['幫我買箭袋弓，240%以下，2D以內',null,240,'tw'],
    ['箭袋弓 230%至240%',230,240,'tw'],
    ['Widowhail 240%以上',240,null,'international'],
  ]){
    const replay=await f.native('resolve',{...task(phrase),realm}).then(data);
    assert.equal(replay.status,'local',phrase);
    assert.equal(replay.inference.requests,0,phrase);
    assert.deepEqual(replay.reply.args.stats,[{id:widowhailStat,min,max}],phrase);
    if(phrase.includes('2D'))assert.deepEqual(replay.reply.args.price,{currency:'divine',max:2});
  }
  assert.equal(f.calls.length,1);
  assert.equal(f.sql('SELECT count(*) AS n FROM ledger')[0].n,1);
});

test('Formal wording and changed value can parse locally without a learned pattern',async t=>{
  const f=await setup(t);
  const out=await f.web('resolve',task('箭袋弓 箭袋詞綴效果230%以上')).then(data);
  assert.deepEqual(out.reply.args.stats,[{id:widowhailStat,min:230,max:null}]);
  assert.equal(f.calls.length,0);
});

test('AI uncertainty can be answered in the same task after refresh without another call',async t=>{
  const f=await setup(t,{researchAnswer:()=>({verdict:'uncertain'})});
  const q=task('幫我買250%以上的箭袋弓，2D以內');
  await f.web('resolve',q);
  await Promise.all(f.work);
  f.reopen();
  const paused=await f.web('get',{id:q.id}).then(data);
  assert.equal(paused.status,'needs_input');
  assert.equal(paused.inference.code,'ai_uncertain');
  assert.match(paused.reply.args.text,/250%.*箭袋詞綴效果/);
  assert.equal(paused.continuation,undefined);
  const patch={id:q.id,questionId:paused.question.id,answer:'是'};
  const continued=await f.native('answer',patch).then(data);
  assert.equal(continued.status,'done');
  assert.equal(continued.reply.id,q.id);
  assert.deepEqual(continued.reply.args.stats,[{id:widowhailStat,min:250,max:null}]);
  assert.deepEqual(continued.reply.args.price,{currency:'divine',max:2});
  assert.equal(continued.inference.requests,1);
  const repeat=await f.native('answer',patch).then(data);
  assert.deepEqual(repeat,continued);
  assert.equal(f.calls.length,1);
  assert.equal(scopedRows(f)[0].source,'user-confirmed');
});

test('GPT only reviews an unresolved Claude decision and stays inside the same two ledger records',async t=>{
  const f=await setup(t,{gpt:true,researchAnswer:(_,provider)=>
    provider==='anthropic'?{verdict:'uncertain'}:matchWidowhail});
  const q=task('250%以上的箭袋弓');
  await f.web('resolve',q);
  await Promise.all(f.work);
  const resolved=await f.web('get',{id:q.id}).then(data);
  assert.equal(resolved.reply.action,'trade_search');
  assert.deepEqual(resolved.inference.providers,['anthropic','openai']);
  assert.equal(resolved.inference.requests,2);
  assert.match(f.calls[1].prompt,/前一位研究者未能確認/);
  assert.equal(scopedRows(f)[0].source,'gpt-verified');
  assert.deepEqual(f.sql('SELECT provider,state FROM ledger ORDER BY id').map(x=>[x.provider,x.state]),
    [['anthropic','settled'],['openai','settled']]);
});

test('An unsupported stat ID triggers validation failure and no learning',async t=>{
  const f=await setup(t,{gpt:true,researchAnswer:()=>({verdict:'matched',matches:[{index:0,id:'explicit.stat_123'}]})});
  const q=task('250%以上的箭袋弓');
  await f.web('resolve',q);
  await Promise.all(f.work);
  const result=await f.web('get',{id:q.id}).then(data);
  assert.equal(result.status,'needs_input');
  assert.equal(result.inference.code,'validation_failed');
  assert.equal(result.reply.action,'clarify');
  assert.equal(f.calls.length,1);
  assert.deepEqual(scopedRows(f),[]);
});

test('Multiple valid item dimensions cannot be chosen by AI certainty alone or stored as implicit',async t=>{
  const f=await setup(t,{gpt:true,researchAnswer:ctx=>({
    verdict:'matched',matches:[{index:0,id:ctx.unresolved[0].candidates[0].id}]} )});
  const q=task('5%以上的堅銅戰罩');
  await f.web('resolve',q);
  await Promise.all(f.work);
  const paused=await f.web('get',{id:q.id}).then(data);
  assert.equal(paused.inference.code,'ai_ambiguous');
  assert.equal(paused.question.options.length,2);
  const resumed=await f.web('answer',{id:q.id,questionId:paused.question.id,answer:'explicit.stat_1978899297'}).then(data);
  assert.deepEqual(resumed.reply.args.stats,[{id:'explicit.stat_1978899297',min:5,max:null}]);
  assert.equal(f.calls.length,1);
  assert.deepEqual(scopedRows(f),[]);
});

test('A short answer teaches a reusable existing stat while preserving fire resistance and price',async t=>{
  const f=await setup(t,{researchAnswer:()=>({verdict:'uncertain'})});
  const q=task('戒指 最大血量80、火抗30，2D以內');
  await f.web('resolve',q);
  await Promise.all(f.work);
  const paused=await f.web('get',{id:q.id}).then(data);
  assert.equal(paused.trace.trade.stats[0].min,30);
  assert.equal(paused.trace.trade.price.max,2);
  const response=await f.web('answer',{id:q.id,questionId:paused.question.id,answer:'最大生命'}).then(data);
  assert.equal(response.reply.id,q.id);
  assert.deepEqual(response.reply.args.stats,[
    {id:'pseudo.pseudo_total_life',min:80,max:null},{id:'pseudo.pseudo_total_fire_resistance',min:30,max:null}]);
  assert.equal(response.reply.args.price.max,2);
  const replay=await f.web('resolve',task('腰帶 最大血量90')).then(data);
  assert.equal(replay.reply.args.stats[0].min,90);
  assert.equal(f.calls.length,1);
});

test('Known true ambiguity and noAI both resume without any provider',async t=>{
  const f=await setup(t,{gpt:true});
  const res=task('戒指 三抗100，2D以內');
  const paused=await f.web('resolve',res).then(data);
  const combined=await f.web('answer',{id:res.id,questionId:paused.question.id,answer:'三抗總和'}).then(data);
  assert.equal(combined.reply.args.stats[0].min,100);
  assert.equal(combined.reply.args.price.max,2);
  const bow=task('250、箭袋弓');
  const guarded=await f.web('resolve',{...bow,noAI:true}).then(data);
  assert.equal(guarded.status,'needs_input');
  assert.equal(f.calls.length,0);
  assert.equal(f.sql('SELECT count(*) AS n FROM ledger')[0].n,0);
});

test('Answers missing clauses in order while preserving upper bounds and known stats',async t=>{
  const f=await setup(t,{researchAnswer:()=>({verdict:'uncertain'})});
  const q=task('戒指 最大血量最多80、混沌防護20 火抗30，2D以內');
  await f.web('resolve',q);
  await Promise.all(f.work);
  const initial=await f.web('get',{id:q.id}).then(data);
  assert.equal(initial.trace.trade.stats[0].min,30);
  const next=await f.web('answer',{id:q.id,questionId:initial.question.id,answer:'最大生命'}).then(data);
  assert.notEqual(next.question.id,initial.question.id);
  assert.match(next.reply.args.text,/混沌防護20/);
  const final=await f.web('answer',{id:q.id,questionId:next.question.id,answer:'混沌抗性'}).then(data);
  assert.equal(final.reply.id,q.id);
  assert.deepEqual(final.reply.args.stats,[
    {id:'pseudo.pseudo_total_life',min:null,max:80},
    {id:'pseudo.pseudo_total_chaos_resistance',min:20,max:null},
    {id:'pseudo.pseudo_total_fire_resistance',min:30,max:null},
  ]);
  assert.equal(final.reply.args.price.max,2);
  assert.equal(f.calls.length,1);
});

test('Optional GPT is blocked by its existing provider budget after Claude abstains',async t=>{
  const f=await setup(t,{gpt:true,researchAnswer:()=>({verdict:'uncertain'})});
  await f.env.DB.prepare("INSERT INTO ledger(ts,provider,model,amount,state,note) VALUES(0,'openai','test-gpt',2,'settled','earlier')").run();
  const q=task('250%以上的箭袋弓');
  await f.web('resolve',q);
  await Promise.all(f.work);
  const result=await f.web('get',{id:q.id}).then(data);
  assert.equal(result.inference.code,'budget_blocked');
  assert.equal(result.inference.requests,1);
  assert.equal(result.reply.action,'clarify');
  assert.equal(f.calls.length,1);
});


test('Number-first composite shopping keeps independent affix amounts and the leading price',async t=>{
  const f=await setup(t);
  const q=task('3D以內的100血 40總抗 20混抗的戒指');
  const result=await f.web('resolve',q).then(data);
  assert.equal(result.status,'local');
  assert.deepEqual(result.reply.args,{
    category:'accessory.ring',price:{currency:'divine',max:3},
    stats:[{id:'pseudo.pseudo_total_life',min:100,max:null},
      {id:'pseudo.pseudo_total_resistance',min:40,max:null},
      {id:'pseudo.pseudo_total_chaos_resistance',min:20,max:null}]});
  assert.equal(f.calls.length,0);
});

test('Short percent replies resume the same task and teach a scope, across separate uniques',async t=>{
  const f=await setup(t);
  for(const [text,answer,min,id,replay,upper] of [
    ['245、箭袋弓','245%的意思',245,widowhailStat,'箭袋弓 232%～242%',242],
    ['37、金縷帽','我指的是37趴啦',37,'explicit.stat_2901986750','金縷帽 38%～40%',40],
  ]){
    const taskInput=task(text);
    const open=await f.web('resolve',{...taskInput,noAI:true}).then(data);
    assert.equal(open.status,'needs_input');
    const result=await f.web('answer',{id:taskInput.id,questionId:open.question.id,answer}).then(data);
    assert.equal(result.status,'done');
    assert.equal(result.reply.id,taskInput.id);
    assert.deepEqual(result.reply.args.stats,[{id,min,max:null}]);
    const replayed=await f.web('resolve',task(replay)).then(data);
    assert.equal(replayed.reply.args.stats[0].max,upper);
    assert.equal(replayed.inference.requests,0);
  }
  assert.equal(scopedRows(f).length,2);
  assert.ok(scopedRows(f).every(row=>!/[0-9]{2,3}[%]/u.test(row.rule_json)));
  assert.equal(f.calls.length,0);
});

test('Unresolved conversational answer is inferred with all context and a fixed amount',async t=>{
  const prompts=[];
  const f=await setup(t,{researchAnswer:context=>{
    prompts.push(context);
    return context.dialogue?{verdict:'rewrite',term:'最大生命'}:{verdict:'uncertain'};
  }});
  const raw='戒指 生命容量90、火抗22，2D以內';
  const req=task(raw);
  await f.web('resolve',req);
  await Promise.all(f.work);
  const question=await f.web('get',{id:req.id}).then(data);
  const answer='就是能幫我多扛幾下的那個';
  const payload={id:req.id,questionId:question.question.id,answer};
  const pending=await f.web('answer',payload).then(data);
  assert.equal(pending.status,'running');
  await f.web('answer',payload);
  await Promise.all(f.work);
  const done=await f.web('get',{id:req.id}).then(data);
  assert.equal(done.status,'done');
  assert.equal(done.reply.id,req.id);
  assert.deepEqual(done.reply.args.stats,[{id:'pseudo.pseudo_total_life',min:90,max:null},
    {id:'pseudo.pseudo_total_fire_resistance',min:22,max:null}]);
  assert.equal(done.reply.args.price.max,2);
  assert.equal(prompts.length,2);
  assert.equal(prompts[1].dialogue.original,raw);
  assert.equal(prompts[1].dialogue.answer,answer);
  assert.equal(prompts[1].dialogue.question,question.reply.args.text);
  assert.deepEqual(prompts[1].known.price,{currency:'divine',max:2});
  assert.equal(prompts[0].unresolved.length,1);
  assert.doesNotMatch(prompts[0].unresolved[0].text,/火抗|2d/i);
  assert.equal(done.inference.requests,2);
  if(process.env.AIROOM_AUDIT_DIR)writeFileSync(join(process.env.AIROOM_AUDIT_DIR,'follow-up-prompt.json'),
    JSON.stringify({mode:'offline_fetch_intercept',sent:prompts[1],result:done.reply.args},null,2)+'\n');
  assert.equal(f.sql("SELECT count(*) AS n FROM airoom_v15_knowledge WHERE rule_key='生命容量'")[0].n,0);
});

test('AI abstention does not repeat the same question or rebill the same follow-up',async t=>{
  const f=await setup(t,{researchAnswer:()=>({verdict:'uncertain'})});
  const req=task('戒指 生命容量90');
  await f.web('resolve',req);
  await Promise.all(f.work);
  const first=await f.web('get',{id:req.id}).then(data);
  const answer='撐得久一點';
  await f.web('answer',{id:req.id,questionId:first.question.id,answer});
  await Promise.all(f.work);
  const next=await f.web('get',{id:req.id}).then(data);
  assert.notEqual(next.question.id,first.question.id);
  assert.notEqual(next.reply.args.text,first.reply.args.text);
  assert.match(next.reply.args.text,/撐得久一點/);
  await f.web('answer',{id:req.id,questionId:next.question.id,answer});
  await Promise.all(f.work);
  assert.equal(f.calls.length,2);
});

test('Close and cancel are terminal and suppress work even if the request arrives later',async t=>{
  const f=await setup(t,{researchAnswer:()=>({verdict:'uncertain'})});
  for(const [op,status] of [['close','closed'],['cancel','cancelled']]){
    const req=task('一般問答：如何解鎖異界天賦？');
    assert.equal((await f.web(op,{id:req.id,expires:req.expires}).then(data)).status,status);
    assert.equal((await f.web('resolve',req).then(data)).status,status);
    assert.equal((await f.web('get',{id:req.id}).then(data)).status,status);
  }
  assert.equal(f.calls.length,0);
});

test('Full r8 Worker binding returns compiled panel filters and provides partial context to AI',{
  skip:!process.env.AIROOM_R8_TEST,
},async t=>{
  const f=await setup(t,{r8:process.env.AIROOM_R8_TEST,researchAnswer:()=>({verdict:'uncertain'})});
  const r8=await f.web('resolve',task('法杖 物等83 沒瓦')).then(data);
  assert.equal(r8.status,'local');
  assert.equal(r8.trace.semantic.parser,'r8-dual-handoff.15');
  assert.deepEqual(r8.tradePlan.query.filters.misc_filters.filters,
    {ilvl:{min:83},corrupted:{option:'false'}});
  assert.equal(f.calls.length,0);
  const req=task('胸甲、物等89、已瓦、蒼霧引航');
  await f.web('resolve',req);
  await Promise.all(f.work);
  const out=await f.web('get',{id:req.id}).then(data);
  assert.equal(out.status,'needs_input');
  const sent=JSON.parse(f.calls[0].prompt.split('\n').at(-1));
  assert.ok(sent.semanticKnown.some(node=>node.type==='PANEL'));
  assert.ok(sent.semanticUnknown.some(node=>node.text.includes('蒼霧引航')));
  assert.ok(!sent.semanticUnknown.some(node=>node.text.includes('物等89')||node.text.includes('已瓦')));
});

test('Original v1.5 discards the stop reason and raw response for this exact input', {
  skip:!process.env.AIROOM_PREVIOUS_BUILD,
}, async t => {
  const original=(await import(pathToFileURL(join(process.env.AIROOM_PREVIOUS_BUILD,'worker-v1.5.mjs')))).default;
  const f=await setup(t,{worker:original,raw:'{"v":1',stopReason:'max_tokens',inputTokens:227,outputTokens:500});
  await f.env.DB.prepare("UPDATE prices SET in_per_mtok=0.1,out_per_mtok=0.5 WHERE key='anthropic/test-claude'").run();
  const q=task('箭袋弓');
  assert.equal((await f.web('resolve',q).then(data)).status,'running');
  await Promise.all(f.work);
  const row=JSON.parse(f.sql('SELECT outcome FROM airoom_v15_jobs')[0].outcome);
  assert.equal(f.calls.length,1);
  assert.equal(f.calls[0].maxTokens,500);
  assert.equal(row.inference.error,'Claude 回覆或驗證失敗。請查看帳務紀錄。');
  assert.deepEqual(row.inference.tokens,{input_tokens:227,output_tokens:500});
  assert.equal(row.inference.costUsd.toFixed(6),'0.000273');
  assert.equal(row.inference.stopReason,undefined);
  assert.equal(row.diagnostics,undefined);
});



test('Frozen v1.5.2 outbound Claude prompt reproduces the reported whole-fragment failure',{
  skip:!process.env.AIROOM_V152_BUILD,
},async t=>{
  const legacy152=(await import(pathToFileURL(join(process.env.AIROOM_V152_BUILD,'worker-v1.5.mjs')))).default;
  const f=await setup(t,{worker:legacy152,researchAnswer:()=>({verdict:'uncertain'})});
  const q=task('3D以內的100血 40總抗 20混抗的戒指');
  await f.web('resolve',q);
  await Promise.all(f.work);
  const submitted=JSON.parse(f.calls[0].prompt.split('\n').at(-1));
  assert.deepEqual(submitted.known.stats,[]);
  assert.equal(submitted.unresolved.length,1);
  assert.match(submitted.unresolved[0].text,/100血 40總抗 20混抗/);
  if(process.env.AIROOM_AUDIT_DIR)writeFileSync(join(process.env.AIROOM_AUDIT_DIR,'v152-prompt-replay.json'),
    JSON.stringify({mode:'offline_fetch_intercept',message:f.calls[0].prompt,sent:submitted},null,2)+'\n');
});
