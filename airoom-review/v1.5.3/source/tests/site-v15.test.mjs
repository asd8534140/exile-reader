// DOM harness for the exact production files pulled through owner-authorized Sites service access.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { createContext, runInContext } from 'node:vm';
import test from 'node:test';

const dist = process.env.AIROOM_SITE_ASSETS || new URL('../dist/', import.meta.url).pathname;
const html = readFileSync(join(dist, 'index.html'), 'utf8');

function page(storage = new Map(), cloudFetch) {
  const element = tag => ({
    tag, value: '', children: [],
    append(child) { this.children.push(child); },
    focus() {},
    replaceChildren() { this.children.length = 0; },
  });
  const nodes = new Map([...html.matchAll(/\bid="([^"]+)"/g)].map(([,id]) => [id, element(id)]));
  nodes.get('realm').value = 'tw';
  nodes.get('league').value = '巫影密會';
  const context = createContext({
    document: {
      getElementById: id => nodes.get(id),
      createElement: element,
      querySelectorAll: () => [],
      addEventListener() {},
    },
    window: { addEventListener() {} },
    location: { origin: 'https://exile-airoom-mobile.amazingelm32.chatgpt.site', protocol: 'https:', pathname: cloudFetch?'/studio/':'/', port: '' },
    localStorage: { setItem: (k,v) => storage.set(k,v), getItem: k => storage.get(k), removeItem: k => storage.delete(k) },
    navigator: {}, performance, crypto, structuredClone, AbortSignal, setTimeout: () => {}, clearTimeout: () => {},
    fetch: cloudFetch??(() => { throw Error('Unexpected outbound request'); }),
  });
  for (const [,script] of html.matchAll(/<script src="([^"]+)"/g)) {
    runInContext(readFileSync(join(dist, script), 'utf8'), context, { filename: script });
  }
  const flatten = n => [n,...n.children.flatMap(flatten)];
  return {
    ready:()=>runInContext('probeCloud()',context),
    poll:()=>runInContext('refreshJobs()',context),
    answer(text) {
      const form=flatten(nodes.get('result')).find(n=>n.tag==='form'&&n.children.at(-1)?.textContent==='送出回答');
      const field=flatten(form).find(n=>n.tag==='textarea');
      assert.equal(field.value,'');
      field.value=text;
      return form.onsubmit({preventDefault(){}});
    },
    inspect() {
      const [task]=JSON.parse(storage.get('exile-room-v1')).tasks;
      const link=flatten(nodes.get('result')).find(n=>n.textContent==='在官方交易站搜尋');
      return {task,link:link?.href};
    },
    press(label) { return flatten(nodes.get('result')).find(n=>n.tag==='button'&&n.textContent===label).onclick(); },
    async submit(text) {
      nodes.get('sentence').value = text;
      await nodes.get('submit').onclick();
      const [task] = JSON.parse(storage.get('exile-room-v1')).tasks;
      const link = flatten(nodes.get('result')).find(n => n.textContent === '在官方交易站搜尋');
      return { task, link: link?.href, rendered: flatten(nodes.get('result')).map(n => n.textContent).filter(Boolean).join(' ') };
    },
  };
}
test('Published form resolves the verified usage and reuses it after a fresh page load', async () => {
  assert.doesNotMatch(html, /127\.0\.0\.1/);
  const storage = new Map();
  const initial = page(storage);
  for (const count of [4,2,3]) {
    const opened = count === 4 ? initial : page(storage);
    const result = await opened.submit(count + '水穢生魔血');
    const search = JSON.parse(new URL(result.link).searchParams.get('q'));
    assert.equal(search.query.name, '魔血');
    assert.equal(search.query.filters.misc_filters.filters.mutated.option, 'true');
    assert.deepEqual(search.query.stats[0].filters, [{ id:'explicit.stat_2651470813', value:{ min:count,max:count } }]);
    assert.equal(result.task.modelRequests, 0);
    assert.match(result.rendered, new RegExp(count + ' 瓶'));
  }
});
test('Static Site distinguishes unknown requests and locally rejects out-of-range known values', async () => {
  const studio = page();
  const unknown = await studio.submit('穢生魔血 三未知條件');
  assert.equal(unknown.task.result, null);
  assert.match(unknown.rendered, /可補上正式名稱/);
  const range = await studio.submit('5水穢生魔血');
  assert.equal(range.task.result.action, 'clarify');
  assert.equal(range.task.modelRequests, 0);
  assert.equal(range.link, undefined);
});

test('Separate requests for quiver/bow ask with usable offline choices and preserves the original task', async () => {
  const storage=new Map();
  const studio=page(storage);
  const original=await studio.submit('箭袋 弓');
  assert.equal(original.task.result.action,'clarify');
  assert.equal(original.task.modelRequests,0);
  assert.match(original.rendered,/查箭袋.*查弓/);
  assert.match(original.rendered,/補充查詢條件/);
  await studio.press('查箭袋');
  const [answer,question]=JSON.parse(storage.get('exile-room-v1')).tasks;
  assert.equal(answer.result.args.category,'armour.quiver');
  assert.equal(question.text,'箭袋 弓');
  assert.equal((await studio.submit('脊弓')).task.result.args.item.type,'脊弓');
});


test('Confirmed 箭袋弓 resolves to the Taiwan unique and compiles offline', async () => {
  const studio=page();
  const result=await studio.submit('箭袋弓');
  assert.equal(result.task.result.action,'trade_search');
  assert.equal(result.task.modelRequests,0);
  const search=JSON.parse(new URL(result.link).searchParams.get('q'));
  assert.equal(search.query.name,'鰥寡之托');
  assert.equal(search.query.type,'粗製弓');
});


test('Cloud form sends only the short answer and renders the original task with an official trade query',async()=>{
  const recorded=[];
  let id;
  const questionId=crypto.randomUUID();
  const storage=new Map();
  const studio=page(storage,async(path,init)=>{
    if(path.endsWith('/status'))return Response.json({connected:true,claudeConfigured:true,studioBuild:'1.5.2'});
    const payload=JSON.parse(init.body);
    if(path.endsWith('/knowledge'))return Response.json({schema:1,stream:'test',cursor:0,reset:true,events:[]});
    if(path.endsWith('/resolve')){
      id=payload.id;
      return Response.json({status:'needs_input',
        reply:{v:1,id,realm:'tw',action:'clarify',args:{text:'250% 以上是指箭袋詞綴效果嗎？'}},
        question:{id:questionId,options:[{key:'explicit.stat_1200678966',label:'箭袋詞綴效果'}]},
        inference:{requests:1,code:'ai_uncertain'}});
    }
    if(path.endsWith('/answer')){
      recorded.push(payload);
      return Response.json({status:'done',reply:{v:1,id,realm:'tw',action:'trade_search',args:{
        item:{type:'粗製弓',name:'鰥寡之托'},stats:[{id:'explicit.stat_1200678966',min:250,max:null}],
        price:{currency:'divine',max:2}}},inference:{requests:1}});
    }
    throw new Error('Unexpected endpoint '+path);
  });
  await studio.ready();
  const phrase='幫我買250%以上的箭袋弓，2D以內';
  const question=await studio.submit(phrase);
  assert.match(question.rendered,/你的回答/);
  await studio.answer('箭袋詞綴效果');
  const {task,link}=studio.inspect();
  assert.equal(task.id,id);
  assert.equal(task.text,phrase);
  assert.deepEqual(recorded,[{id,questionId,answer:'箭袋詞綴效果'}]);
  const {query}=JSON.parse(new URL(link).searchParams.get('q'));
  assert.equal(query.name,'鰥寡之托');
  assert.deepEqual(query.stats[0].filters,[{id:'explicit.stat_1200678966',value:{min:250}}]);
  assert.equal(query.filters.trade_filters.filters.price.max,2);
});

test('The mobile workbench can close or cancel a running task even when the stop request fails',async()=>{
  for(const [button,operation,state] of [['結案','close','done'],['取消任務','cancel','cancelled']]){
    const storage=new Map();
    const hits=[];
    const studio=page(storage,async(path,init)=>{
      if(path.endsWith('/status'))return Response.json({connected:true,claudeConfigured:true});
      if(path.endsWith('/knowledge'))return Response.json({schema:1,stream:'test',cursor:0,reset:true,events:[]});
      if(path.endsWith('/resolve'))return Response.json({status:'running'});
      hits.push([path,JSON.parse(init.body)]);
      throw new Error('temporary offline');
    });
    await studio.ready();
    const before=await studio.submit('一般問答：異界圖怎麼開？');
    assert.match(before.rendered,/等候回覆/);
    await studio.press(button);
    assert.equal(studio.inspect().task.state,state);
    await studio.poll();
    assert.equal(hits.length,1);
    assert.equal(hits[0][0],'/api/studio/'+operation);
  }
});

test('A task whose cloud reply never arrives leaves the waiting state after the deadline',async()=>{
  const storage=new Map();
  const studio=page(storage,async path=>{
    if(path.endsWith('/status'))return Response.json({connected:true,claudeConfigured:true});
    if(path.endsWith('/knowledge'))return Response.json({schema:1,stream:'test',cursor:0,reset:true,events:[]});
    if(path.endsWith('/resolve'))return Response.json({status:'running'});
    throw new Error('lost network');
  });
  await studio.ready();
  await studio.submit('一般問答：異界圖怎麼開？');
  const snapshot=JSON.parse(storage.get('exile-room-v1'));
  snapshot.tasks[0].pollUntil=Date.now()-1;
  storage.set('exile-room-v1',JSON.stringify(snapshot));
  await studio.poll();
  assert.equal(studio.inspect().task.received,true);
  assert.match(studio.inspect().task.relayError,/逾時/);
});
