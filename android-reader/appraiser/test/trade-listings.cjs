// 截圖查價「價格清單」：tradeListings 送出查詢後抓前幾筆掛單（上游 requestResults），回傳價格、通貨、上架時間與查詢詞綴那幾行。
// usage: node trade-listings.cjs <exile-core.cjs | assets/appraiser/exile-core.js>
const path = require('path')
const fs = require('fs')
function load (file) {
  if (file.endsWith('.cjs')) return require(path.resolve(file))
  const vm = require('vm')
  const ctx = { console, setTimeout, clearTimeout, TextDecoder, TextEncoder, URL, URLSearchParams, AbortController, structuredClone, Intl, Date }
  ctx.window = ctx; ctx.globalThis = ctx
  vm.createContext(ctx)
  vm.runInContext(fs.readFileSync(file, 'utf8') + '\n;globalThis.ExileCore = ExileCore;', ctx)
  return ctx.ExileCore
}
const core = load(process.argv[2])
const calls = []
const reply = (status, obj) => ({ ok: status === 200, status, headers: { get: () => null, has: () => false, forEach () {} }, json: async () => obj, text: async () => JSON.stringify(obj) })
const ids = Array.from({ length: 25 }, (_, i) => 'r' + i)
const listing = id => ({
  id,
  listing: { indexed: new Date(Date.now() - 3600e3).toISOString(), price: { amount: 2 + Number(id.slice(1)), currency: 'chaos' },
    account: { name: 'acc' + id, lastCharacterName: 'Char' + id, online: { league: 'Standard' } } },
  item: { ilvl: 84, name: '', typeLine: 'Spirit Shield', baseType: 'Spirit Shield', frameType: 2, corrupted: false,
    explicitMods: ['+80 to maximum Life', '20% increased Spell Damage'],
    extended: { hashes: { explicit: [['explicit.stat_3299347043', [0]], ['explicit.stat_2974417149', [1]]] } } }
})
core.configure({}, async (url, init) => {
  calls.push({ url, method: init && init.method })
  if (url.endsWith('/api/trade/data/stats')) return reply(200, { result: [{ entries: [{ id: 'explicit.stat_3299347043' }] }] })
  if (url.includes('/api/trade/search/')) return reply(200, { id: 'Q1', total: 25, result: ids })
  if (url.includes('/api/trade/fetch/')) {
    const want = decodeURIComponent(url.split('/api/trade/fetch/')[1].split('?')[0]).split(',')
    return reply(200, { result: want.map(listing) })
  }
  return reply(404, {})
})
const body = { query: { status: { option: 'online' }, stats: [{ type: 'and', filters: [{ id: 'explicit.stat_3299347043', value: { min: 70 } }] }] }, sort: { price: 'asc' } }
;(async () => {
  const r = await core.tradeListings('intl', 'Standard', body, 15)
  const fetches = calls.filter(c => c.url.includes('/api/trade/fetch/'))
  const first = r.results && r.results[0]
  const ok = r.ok && r.id === 'Q1' && r.total === 25 && r.results.length === 15 && fetches.length === 2 &&
    first.amount === 2 && first.currency === 'chaos' && first.ign === 'Charr0' && typeof first.relative === 'string' && first.relative.length > 0 &&
    first.keys.length === 1 && first.keys[0] === '+80 to maximum Life' && String(first.itemLevel) === '84'
  const capped = await core.tradeListings('intl', 'Standard', body, 99)
  if (!(ok && capped.results.length === 20)) { console.log('FAIL', JSON.stringify({ r, n: fetches.length, capped: capped.results && capped.results.length }).slice(0, 900)); process.exit(1) }
  console.log('PASS: tradeListings → 最便宜 15 筆（分 2 次抓）、價格／通貨／上架時間／關鍵詞綴行、最多 20 筆'); process.exit(0)
})().catch(e => { console.log('FAIL', e); process.exit(1) })
