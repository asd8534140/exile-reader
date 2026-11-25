// 「幫我找」 facade: tradeSearch posts the Java-built body through the upstream trade client and returns the id.
// usage: node trade-search.cjs <exile-core.cjs>
const core = require(require('path').resolve(process.argv[2]))
const calls = []
const reply = (status, obj) => ({ ok: status === 200, status, headers: { get: () => null, has: () => false, forEach () {} }, json: async () => obj, text: async () => JSON.stringify(obj) })
core.configure({}, async (url, init) => {
  calls.push({ url, method: init && init.method, body: init && init.body })
  if (url.endsWith('/api/trade/data/stats')) return reply(200, { result: [{ entries: [{ id: 'pseudo.pseudo_total_life' }, { id: 'pseudo.pseudo_total_chaos_resistance' }] }] })
  if (url.includes('/api/trade/search/')) return reply(200, { id: 'Ab12Cd', total: 37, result: ['x'] })
  return reply(404, {})
})
const body = { query: { status: { option: 'online' }, stats: [{ type: 'and', filters: [
  { id: 'pseudo.pseudo_total_life', value: { min: 100 } },
  { id: 'pseudo.pseudo_total_chaos_resistance', value: { min: 30 } },
  { id: 'pseudo.not_on_tw_list', value: { min: 1 } }] }],
  filters: { type_filters: { filters: { category: { option: 'accessory.ring' } } } } }, sort: { price: 'asc' } }
;(async () => {
  const tw = await core.tradeSearch('tw', '標準模式', body)
  const post = calls.find(c => c.method === 'POST')
  const sent = JSON.parse(post.body)
  const ok1 = tw.ok && tw.id === 'Ab12Cd' && tw.total === 37 && post.url === 'https://pathofexile.tw/api/trade/search/%E6%A8%99%E6%BA%96%E6%A8%A1%E5%BC%8F'
  const ok2 = sent.query.stats[0].filters.length === 2 // 台服 list does not know the third id → dropped by upstream
  calls.length = 0
  const intl = await core.tradeSearch('intl', 'Keepers', body)
  const post2 = calls.find(c => c.method === 'POST')
  const ok3 = intl.id === 'Ab12Cd' && post2.url === 'https://www.pathofexile.com/api/trade/search/Keepers' && JSON.parse(post2.body).query.stats[0].filters.length === 3
  if (!(ok1 && ok2 && ok3)) { console.log('FAIL', JSON.stringify({ tw, intl, calls }).slice(0, 600)); process.exit(1) }
  console.log('PASS: tradeSearch → upstream requestTradeResultList (tw unknown-id filter, intl host), returns search id + total'); process.exit(0)
})().catch(e => { console.log('FAIL', e); process.exit(1) })
