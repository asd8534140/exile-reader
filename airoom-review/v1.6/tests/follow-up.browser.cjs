const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {join} = require('node:path');
const {chromium} = require('playwright-core');

const build = process.env.AIROOM_BUILD;
const origin = process.env.AIROOM_TEST_ORIGIN || 'https://airoom.test';
const code = build ? 'offline-fixture' : process.env.AIROOM_TEST_CODE;
const version = '1.7.1';
const mockGemini = !!build && process.env.AIROOM_MOCK_GEMINI === '1';
const workerKey = 'worker-offline-gemini-key';
const browserKey = 'browser-offline-gemini-key';
assert.ok(code, 'The isolated browser test requires its own room code');

async function localWorker() {
  if (!build) return null;
  const {Miniflare} = require('miniflare');
  let modelCalls=0;
  const worker = new Miniflare({
    modules: true, scriptPath: join(build, 'worker-v1.5.mjs'), compatibilityDate: '2026-08-06',
    bindings: {ROOM_TOKEN: code,...(mockGemini?{
      GEMINI_API_KEY:workerKey,
    }:{})}, d1Databases: ['DB'],
    async outboundService(request) {
      const url=new URL(request.url);
      if(mockGemini&&url.host==='generativelanguage.googleapis.com'){
        assert.equal(url.pathname,'/v1beta/models/gemini-3.5-flash-lite:generateContent');
        assert.equal(request.headers.get('x-goog-api-key'),modelCalls===0?browserKey:workerKey);
        const body=await request.json();
        const {dictionary}=JSON.parse(body.contents[0].parts[0].text);
        const life=dictionary.find(row=>row.id==='pseudo.pseudo_total_life');
        assert.ok(life,'Gemini prompt should include official life ID');
        const answer=++modelCalls===1?null:{pick:[['元氣額度',life.key]]};
        return Response.json({candidates:[{content:{parts:[{text:JSON.stringify(answer)}]},finishReason:'STOP'}],
          usageMetadata:{promptTokenCount:120,candidatesTokenCount:60}});
      }
      assert.ok(['pathofexile.tw','www.pathofexile.com'].includes(url.host));
      if(url.pathname.includes('/search/')) {
        const {query}=await request.json();
        assert.equal(query.status.option,'securable');
        return Response.json({id:'fixture-query',result:['fixture-listing'],total:1});
      }
      return Response.json({result:[{listing:{price:{type:'~b/o',amount:9,currency:'divine'}}}]});
    },
  });
  const db = await worker.getD1Database('DB');
  const schema = `CREATE TABLE rate(bucket TEXT PRIMARY KEY,n INTEGER);
    CREATE TABLE rules(id INTEGER PRIMARY KEY,term TEXT,kind TEXT,value TEXT,status TEXT);
    CREATE TABLE prices(key TEXT PRIMARY KEY,verified_on TEXT,source TEXT,in_per_mtok REAL,out_per_mtok REAL);
    CREATE TABLE ledger(id INTEGER PRIMARY KEY,ts REAL,provider TEXT,model TEXT,amount REAL,state TEXT,note TEXT);\n` +
    readFileSync(join(build, 'd1-v1.5.sql'), 'utf8');
  await db.batch(schema.split(';').filter(s => s.trim()).map(s => db.prepare(s)));
  return worker;
}

async function test() {
  const browser = await chromium.launch({executablePath: process.env.AIROOM_CHROME, args: ['--no-sandbox']});
  let worker;
  try {
    worker = await localWorker();
    const page = await browser.newPage({viewport: {width: 390, height: 844}, isMobile: true, hasTouch: true});
    page.setDefaultTimeout(12000);
    if (worker) {
      await page.route(origin + '/**', async route => {
        const req = route.request();
        const result = await worker.dispatchFetch(req.url(), {
          method: req.method(), headers: await req.allHeaders(), body: req.postDataBuffer(),
        });
        await route.fulfill({status: result.status, headers: Object.fromEntries(result.headers), body: Buffer.from(await result.arrayBuffer())});
      });
    }
    const resolve = [];
    const answers = [];
    page.on('request', req => {
      if (req.url() === origin + '/api/studio/resolve') resolve.push(req.postDataJSON());
      if (req.url() === origin + '/api/studio/answer') answers.push(req.postDataJSON());
    });
    const response = op => page.waitForResponse(r => r.url() === origin + '/api/studio/' + op && r.request().method() === 'POST');
    await page.goto(origin + '/studio/');
    const developer = page.locator('#developerPanel');
    const settings = page.locator('#searchSettings');
    const result = page.locator('#result');
    if(mockGemini){
      await developer.locator(':scope > summary').click();
      await page.getByText('雲端工作室',{exact:true}).click();
      await page.locator('#cloudCode').fill(code);
      await page.getByRole('button',{name:'連線',exact:true}).click();
      await page.getByText(version+' · 雲端已連線').waitFor();
      await page.getByLabel('自訂 Gemini API Key').fill(browserKey);
      await page.getByRole('button',{name:'儲存在此瀏覽器'}).click();
      await page.getByText('已儲存自訂金鑰。',{exact:true}).waitFor();
      assert.equal(await page.locator('#geminiKey').inputValue(),'');
      await page.reload();
      await developer.locator(':scope > summary').click();
      await page.getByText('雲端工作室',{exact:true}).click();
      await page.getByText(version+' · 雲端已連線').waitFor();
      await page.getByText('已儲存自訂金鑰。',{exact:true}).waitFor();
      await page.locator('#sentence').fill('戒指 元氣額度80');
      await page.getByRole('button',{name:'解析需求'}).click();
      await result.getByRole('textbox',{name:'補充回答'}).waitFor();
      const diagnostic = (key,value)=>developer.getByText(key,{exact:true}).locator('..').getByText(value,{exact:true});
      await diagnostic('AI API 次數','1 次').waitFor();
      await diagnostic('D1 帳本','US$0.000000').waitFor();
      await page.getByRole('button',{name:'移除自訂金鑰'}).click();
      await page.getByText('使用 Worker 環境金鑰。',{exact:true}).waitFor();
      await result.getByRole('button',{name:'交給 AI 解析'}).click();
      await result.getByRole('link',{name:'前往官方市集'}).waitFor();
      await diagnostic('AI API 次數','2 次').waitFor();
      await diagnostic('D1 帳本','US$0.000000').waitFor();
      const {query}=JSON.parse(await page.locator('#buyoutQuery').textContent());
      assert.deepEqual(query.stats[0].filters,[{id:'pseudo.pseudo_total_life',value:{min:80}}]);
      assert.equal(resolve.length,1);
      assert.equal(answers.length,0);
      console.log('Mobile simulated Gemini: local key precedence, removal fallback, automatic call, manual retry, JSON and usage passed.');
      return;
    }
    assert.equal(await developer.evaluate(node => node.open), false);
    const tw=settings.getByRole('button',{name:'台服',exact:true});
    const international=settings.getByRole('button',{name:'國際服',exact:true});
    assert.equal(await tw.getAttribute('aria-pressed'),'true');
    async function trade(name, stat, value) {
      await result.getByRole('link',{name:'前往官方市集'}).waitFor();
      const {query}=JSON.parse(await page.locator('#buyoutQuery').textContent());
      assert.equal(query.status.option,'securable');
      assert.equal(query.name,name);
      assert.deepEqual(query.stats[0].filters,[{id:stat,value}]);
      await page.getByRole('button',{name:'重新查詢'}).waitFor();
    }
    async function quote(selection) {
      const responsePromise=response('buyout');
      await selection();
      const http=await responsePromise;
      const outcome=await http.json();
      assert.equal(http.status(),200);
      assert.ok((build?['ok']:['ok','empty','unavailable']).includes(outcome.status), JSON.stringify(outcome));
      if(outcome.status==='ok')await result.getByText(/^直購價/).waitFor();
      else if(outcome.status==='empty')await result.getByText('目前沒有符合條件的直購掛單',{exact:true}).waitFor();
      else await result.getByText('暫時無法取得直購價',{exact:true}).waitFor();
      assert.equal(await result.locator('pre').count(),0);
      return {status:outcome.status,reason:outcome.reason,upstreamStatus:outcome.upstreamStatus};
    }
    await page.locator('#sentence').fill('失落同心 最大爆球');
    const twQuote=await quote(()=>page.getByRole('button',{name:'解析需求'}).click());
    await trade('失落同心','implicit.stat_227523295',{min:1});
    assert.match(await result.getByRole('link',{name:'前往官方市集'}).getAttribute('href'),/^https:\/\/pathofexile\.tw\/trade\/search\//);
    const intQuote=await quote(()=>international.click());
    await trade('Lost Unity','implicit.stat_227523295',{min:1});
    assert.equal(await international.getAttribute('aria-pressed'),'true');
    assert.match(await result.getByRole('link',{name:'前往官方市集'}).getAttribute('href'),/^https:\/\/www\.pathofexile\.com\/trade\/search\/Covens(?:\/|\?)/);
    assert.equal(resolve.length,0);
    await page.getByRole('button',{name:'重新查詢'}).click();
    await tw.click();
    const reference=await quote(async()=>{
      await page.locator('#sentence').fill('失落同心');
      await page.getByRole('button',{name:'解析需求'}).click();
    });
    await page.getByRole('button',{name:'重新查詢'}).click();
    assert.equal(await page.locator('#sentence').inputValue(),'');
    console.log(JSON.stringify({twQuote,intQuote,reference}));

    for(const [text,type,filters,stats] of [
      ['血90 全抗80 混抗25 跑速30 異色鞋','異色鞋',undefined,[
        {id:'pseudo.pseudo_total_life',value:{min:90}},{id:'pseudo.pseudo_total_elemental_resistance',value:{min:80}},
        {id:'pseudo.pseudo_total_chaos_resistance',value:{min:25}},{id:'pseudo.pseudo_increased_movement_speed',value:{min:30}}]],
      ['中型星團 召喚物生命','中型星團珠寶',undefined,[{id:'enchant.stat_3948993189',value:{option:30}}]],
      ['小型星團 火焰抗性','小型星團珠寶',undefined,[{id:'enchant.stat_3948993189',value:{option:46}}]],
      ['護甲鞋 30跑',undefined,undefined,[{id:'pseudo.pseudo_increased_movement_speed',value:{min:30}}]],
      ['血100全抗90混沌抗25紫晶戒指','紫晶戒指',undefined,[
        {id:'pseudo.pseudo_total_life',value:{min:100}},{id:'pseudo.pseudo_total_elemental_resistance',value:{min:90}},
        {id:'pseudo.pseudo_total_chaos_resistance',value:{min:25}}]],
      ['三項 憎恨基礎暴率 紀律擊回','三相珠寶',undefined,[{id:'explicit.stat_2753985507'},{id:'explicit.stat_3765507527'}]],
      ['藍王對碰 屍骨盟約','鈷藍珠寶',undefined,[{id:'explicit.stat_2460506030',value:{option:23572}}]],
      ['紅王對碰 屍骨盟約','赤紅珠寶',undefined,[{id:'explicit.stat_1190333629',value:{option:23572}}]],
      ['對碰 屍骨盟約',undefined,undefined,[{id:'explicit.stat_2460506030',value:{option:23572}},
        {id:'explicit.stat_1190333629',value:{option:23572}}]],
      ['法血 4水',undefined,{mutated:{option:'false'}},[{id:'explicit.stat_2651470813',value:{min:4,max:4}}]],
      ['21等 20品 啟蒙','啟蒙輔助',{gem_level:{min:21,max:21},quality:{min:20,max:20}},[]],
      ['8天賦 大型星團珠寶 弓類傷害','巨型星團珠寶',undefined,[
        {id:'enchant.stat_3086156145',value:{min:8,max:8}},{id:'enchant.stat_3948993189',value:{option:4}}]],
      ['獵首 瓦出力量','皮革腰帶',{corrupted:{option:'true'}},[{id:'implicit.stat_734614379',value:{min:1}}]],
      ['插槽內+1火袍','學者之袍',{corrupted:{option:'true'}},[{id:'implicit.stat_2843100721',value:{min:1}}]],
      ['達拉的罪惡 未汙染 未複製','賢者之袍',{corrupted:{option:'false'},mirrored:{option:'false'}},[]],
      ['三球鞋','儀式短靴',undefined,[]],
      ['大CI','秘術長衣',undefined,[]],
    ]){
      await page.locator('#sentence').fill(text);
      const summary=await quote(()=>page.getByRole('button',{name:'解析需求'}).click());
      const {query}=JSON.parse(await page.locator('#buyoutQuery').textContent());
      assert.equal(query.type,type);
      if(text==='法血 4水')assert.equal(query.name,'魔血');
      if(text==='護甲鞋 30跑'){
        assert.deepEqual(query.filters.armour_filters.filters,{ar:{min:1}});
        assert.equal(query.filters.type_filters.filters.category.option,'armour.boots');
      }
      if(text==='三項 憎恨基礎暴率 紀律擊回')assert.equal(query.name,'看守之眼');
      if(text==='三球鞋')assert.equal(query.name,'芮勒蓋許的急躁');
      if(text==='大CI')assert.equal(query.name,'薛朗的護身長袍');
      if(text==='插槽內+1火袍')assert.equal(query.name,'烈炎之袍');
      if(text==='達拉的罪惡 未汙染 未複製')assert.equal(query.name,'達拉的罪刑');
      if(text==='對碰 屍骨盟約')assert.equal(query.stats[0].type,'count');
      assert.deepEqual(query.filters.misc_filters?.filters,filters);
      assert.deepEqual(query.stats[0].filters,stats);
      assert.equal(await result.getByRole('textbox',{name:'補充回答'}).count(),0);
      await page.getByRole('button',{name:'重新查詢'}).click();
      console.log(JSON.stringify({text,...summary}));
    }
    assert.equal(resolve.length,0);

    await developer.locator(':scope > summary').click();
    await page.getByText('雲端工作室', {exact: true}).click();
    await page.locator('#cloudCode').fill(code);
    await page.getByRole('button', {name: '連線', exact: true}).click();
    await page.getByText(version + ' · 雲端已連線').waitFor();
    await developer.locator(':scope > summary').click();

    const form=page.locator('#classified');
    await form.getByLabel('裝備 / 基底').fill('火袍');
    await form.getByLabel('瓦詞 / 隱性').fill('召喚物+1');
    await form.getByLabel('一般詞綴').fill('火炕40、最小紅球');
    await form.getByLabel('其他 / 狀態').fill('6L 未複製');
    const startTeaching=response('classify');
    await form.getByRole('button',{name:'分類查詢並記住'}).click();
    const learned=await (await startTeaching).json();
    assert.equal(learned.reply.args.item.name,'烈炎之袍');
    if(learned.pending.implicit){
      assert.equal(learned.pending.implicit.length,2);
      const confirm=response('classify');
      await form.getByRole('button',{name:/插槽.*召喚物/}).click();
      const applied=await (await confirm).json();
      assert.deepEqual(applied.pending,{});
      assert.equal(applied.inference.requests,0);
    }
    await page.getByRole('button',{name:'重新查詢'}).click();
    await page.locator('#sentence').fill('火袍 召喚物+2 火炕45 最小紅球 6L 未複製');
    const replay=response('memory');
    await page.getByRole('button',{name:'解析需求'}).click();
    const replayed=await (await replay).json();
    assert.equal(replayed.trace.memory,true);
    assert.equal(replayed.reply.args.stats.find(row=>row.id==='implicit.stat_3604946673').min,2);
    assert.equal(replayed.inference.requests,0);
    await result.getByRole('link',{name:'前往官方市集'}).waitFor();
    await page.getByRole('button',{name:'重新查詢'}).click();
    await page.locator('#sentence').fill('火袍');
    const knownReplay=response('memory');
    await page.getByRole('button',{name:'解析需求'}).click();
    assert.equal((await (await knownReplay).json()).trace.memory,true);
    await page.getByRole('button',{name:'重新查詢'}).click();
    console.log('Classification acceptance: scoped options, official trade result and D1 quick search at new amounts, zero model calls.');
    resolve.length=0;

    await page.locator('#sentence').fill('戒指 元氣額度80');
    const unavailableResponse=response('resolve');
    await page.getByRole('button',{name:'解析需求'}).click();
    const unavailable=await (await unavailableResponse).json();
    assert.equal(unavailable.status,'failed');
    assert.equal(unavailable.inference.code,'api_config');
    assert.equal(await result.getByRole('textbox',{name:'補充回答'}).count(),0);
    await page.getByRole('button',{name:'重新查詢'}).click();

    // Verify the older opt-out/supplement flow on the same isolated Worker.
    await page.route(origin+'/api/studio/resolve',route=>route.fallback({
      postData:JSON.stringify({...route.request().postDataJSON(),noAI:true,autoResearch:false}),
    }));
    await page.locator('#sentence').fill('獵首 瓦出撲殺');
    const rejectedResponse=response('resolve');
    await page.getByRole('button',{name:'解析需求'}).click();
    const rejected=await (await rejectedResponse).json();
    assert.equal(rejected.status,'needs_input');
    assert.equal(rejected.inference.requests,0);
    assert.equal(rejected.trace.trade.item.name,'獵首');
    await result.getByText(/腰帶的瓦爾隱性詞綴池沒有撲殺/).waitFor();
    await result.getByRole('button',{name:'取消',exact:true}).click();
    await page.getByRole('button',{name:'重新查詢'}).click();
    resolve.length=0;

    await page.locator('#sentence').fill('245、箭袋弓');
    const pendingResponse = response('resolve');
    await page.getByRole('button', {name: '解析需求'}).click();
    const pending = await (await pendingResponse).json();
    assert.equal(pending.status, 'needs_input');
    assert.equal(pending.inference.requests, 0);
    await result.getByText('等候回覆', {exact: true}).waitFor();
    const prompt = result.getByText(pending.reply.args.text, {exact: true});
    const field = result.getByRole('textbox', {name: '補充回答'});
    const send = result.getByRole('button', {name: '送出補答'});
    await field.waitFor();
    await send.waitFor();
    assert.ok((await prompt.boundingBox()).y < (await field.boundingBox()).y);
    await field.fill('我是指剛好245%的意思');

    assert.equal(await page.locator('#submit').isVisible(), false);
    assert.deepEqual(await result.getByRole('button').allTextContents(), ['送出補答','交給 AI 解析','取消']);
    assert.equal(await field.inputValue(), '我是指剛好245%的意思');
    assert.equal(resolve.length, 1);
    const studyResponse=response('research');
    await result.getByRole('button',{name:'交給 AI 解析'}).click();
    const study=await studyResponse;
    assert.deepEqual(study.request().postDataJSON(),{id:pending.reply.id,questionId:pending.question.id});
    assert.equal((await study.json()).inference.requests,0);
    await send.waitFor();
    await field.fill('我是指剛好245%的意思');

    const draft='草稿：下一筆裝備需求';
    await page.locator('#sentence').fill(draft);
    const completedResponse = response('answer');
    await send.click();
    const completed = await (await completedResponse).json();
    assert.equal(completed.status, 'done');
    assert.equal(completed.inference.requests, 0);
    assert.equal(completed.reply.id, resolve[0].id);
    assert.equal(completed.trace.unknown, undefined);
    assert.deepEqual(answers, [{id: resolve[0].id, questionId: pending.question.id, answer: '我是指剛好245%的意思'}]);
    assert.equal(resolve.length, 1);
    await result.getByRole('link',{name:'前往官方市集'}).waitFor();
    assert.equal(await page.locator('#sentence').inputValue(),draft);
    assert.equal(await page.getByRole('button',{name:'解析需求'}).isVisible(),true);
    await page.getByRole('button',{name:'任務紀錄',exact:true}).click();
    await page.locator('#tasks').getByRole('button',{name:/21等 20品 啟蒙/}).click();
    assert.equal(await page.locator('#sentence').inputValue(),draft);
    assert.equal(await field.count(), 0);
    assert.equal(await developer.evaluate(node => node.open), false);
    console.log('Mobile browser acceptance: gems, cluster jewels, Vaal implicits and drafts preserved during task updates, zero model calls.');
  } finally {
    await browser.close();
    await worker?.dispose();
  }
}

test().catch(error => {
  // Playwright action diagnostics can include values entered into inputs.
  console.error(String(error).split(code).join('[redacted]'));
  process.exitCode = 1;
});
