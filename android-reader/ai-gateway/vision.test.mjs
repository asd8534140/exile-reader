import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import gateway, { ReaderLedger } from './worker.mjs';

const png = await readFile(process.argv[2]);
const image = png.toString('base64');
const token = 'a'.repeat(32);
let calls = 0;
const values = new Map();
const env = {
  AI_ENABLED: 'true', AI_MONTHLY_BUDGET_USD: '3', OPENAI_API_KEY: 'mock-only',
  READER_TOKEN: token, QUERY_LIMIT: { limit: async () => ({ success: true }) },
};
const ledger = new ReaderLedger({ storage: {
  transactionSync: fn => fn(),
  kv: {
    get: key => structuredClone(values.get(key)),
    put: (key,value) => values.set(key,structuredClone(value)),
    delete: key => values.delete(key)
  }
} }, env);
env.LEDGER = { getByName: () => ({ fetch: req => ledger.fetch(req) }) };
const fixture = { name: 'Fixture only', base: null, rarity: null, affixes: [{ text: 'Unreadable', values: [null] }] };
globalThis.fetch = async (url, options) => {
  calls++;
  const request = JSON.parse(options.body);
  assert.equal(url,'https://api.openai.com/v1/responses');
  assert.equal(request.store,false);
  assert.equal(request.text.format.strict,true);
  assert.match(request.model,/^gpt-4\.1-mini/);
  assert.deepEqual(request.input[0].content[1], {
    type: 'input_image', image_url: 'data:image/png;base64,' + image, detail: 'high'
  });
  return Response.json({ status: 'completed', usage: { input_tokens: 1000, output_tokens: 100 },
    output: [{ type: 'message', role: 'assistant', content: [{ type: 'output_text', text: JSON.stringify(fixture) }] }] });
};
const payload = { image, confirmed: true, monthly_usd: 3, budget_protocol: 1 };
function send(body, auth = token) {
  return gateway.fetch(new Request('https://test.invalid/vision', {
    method: 'POST', headers: { Authorization: 'Bearer ' + auth, 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  }), env);
}
assert.equal((await send(payload,'z'.repeat(32))).status,401);
assert.equal((await send({ ...payload, confirmed: false })).status,400);
assert.equal((await send({ ...payload, monthly_usd: 0 })).status,400);
assert.equal((await send({ ...payload, image: 'A'.repeat(48) })).status,400);
env.AI_ENABLED = 'false';
assert.equal((await send(payload)).status,503);
env.AI_ENABLED = 'true';
assert.equal(calls,0);
const ok = await send(payload);
assert.equal(ok.status,200);
assert.deepEqual((await ok.json()).item,fixture);
assert.equal(calls,1);
const usage = [...values.entries()].find(([key])=>key.startsWith('month:'))[1];
assert.equal(usage,560);
assert.equal([...values.keys()].includes('cache'),false);
assert.equal(JSON.stringify([...values]).includes(image),false);
console.log('PASS: actual crop transport, schema, consent, auth, enabled flag, budget settlement and no image persistence. Model response mocked.');
