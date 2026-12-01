const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {join} = require('node:path');
const {chromium} = require('playwright-core');

const build = process.env.AIROOM_BUILD;
const origin = process.env.AIROOM_TEST_ORIGIN || 'https://airoom.test';
const code = build ? 'offline-fixture' : process.env.AIROOM_TEST_CODE;
const version = '1.6.4';
assert.ok(code, 'The isolated browser test requires its own room code');

async function localWorker() {
  if (!build) return null;
  const {Miniflare} = require('miniflare');
  const worker = new Miniflare({
    modules: true, scriptPath: join(build, 'worker-v1.5.mjs'), compatibilityDate: '2026-08-06',
    bindings: {ROOM_TOKEN: code}, d1Databases: ['DB'],
    outboundService() { throw Error('Unexpected outgoing call'); },
  });
  const db = await worker.getD1Database('DB');
  const schema = `CREATE TABLE rate(bucket TEXT PRIMARY KEY,n INTEGER);
    CREATE TABLE rules(id INTEGER PRIMARY KEY,term TEXT,kind TEXT,value TEXT,status TEXT);\n` +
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
    await page.getByText(version + ' · 本機解析').waitFor();
    await page.getByText('雲端工作室', {exact: true}).click();
    await page.locator('#cloudCode').fill(code);
    await page.getByRole('button', {name: '連線', exact: true}).click();
    await page.getByText(version + ' · 雲端已連線').waitFor();

    await page.locator('#sentence').fill('245、箭袋弓');
    const pendingResponse = response('resolve');
    await page.getByRole('button', {name: '解析需求'}).click();
    const pending = await (await pendingResponse).json();
    assert.equal(pending.status, 'needs_input');
    assert.equal(pending.inference.requests, 0);
    const result = page.locator('#result');
    await result.getByText('等候回覆', {exact: true}).waitFor();
    const prompt = result.getByText(pending.reply.args.text, {exact: true});
    const field = result.getByRole('textbox', {name: '補充回答'});
    const send = result.getByRole('button', {name: '送出補答'});
    await field.waitFor();
    await send.waitFor();
    assert.ok((await prompt.boundingBox()).y < (await field.boundingBox()).y);
    await field.fill('我是指剛好245%的意思');

    // Submitting the same original text refocuses the pending form and preserves its draft.
    await page.getByRole('button', {name: '解析需求'}).click();
    await page.waitForFunction(() => document.activeElement?.id === 'followUpAnswer');
    assert.equal(await field.inputValue(), '我是指剛好245%的意思');
    assert.equal(resolve.length, 1);

    const completedResponse = response('answer');
    await send.click();
    const completed = await (await completedResponse).json();
    assert.equal(completed.status, 'done');
    assert.equal(completed.inference.requests, 0);
    assert.equal(completed.reply.id, resolve[0].id);
    assert.deepEqual(answers, [{id: resolve[0].id, questionId: pending.question.id, answer: '我是指剛好245%的意思'}]);
    assert.equal(resolve.length, 1);
    await result.getByText('有找到', {exact: true}).waitFor();
    assert.equal(await field.count(), 0);
    const link = await result.getByRole('link', {name: '在官方交易站搜尋'}).getAttribute('href');
    const {query} = JSON.parse(new URL(link).searchParams.get('q'));
    assert.equal(query.name, '鰥寡之托');
    assert.deepEqual(query.stats[0].filters, [{id: 'explicit.stat_1200678966', value: {min: 245, max: 245}}]);
    console.log('Mobile browser acceptance: one resolve, same task/question answer, rendered exact 245% trade, zero model calls.');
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
