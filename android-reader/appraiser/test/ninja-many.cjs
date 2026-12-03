// Offline: 倉庫估價 bulk poe.ninja prices (ninjaMany) from upstream recordings.
// Usage: node ninja-many.cjs <exile-appraiser checkout> <bundle.cjs>
const fs = require('node:fs')
const path = require('node:path')
const [upstream, bundle] = process.argv.slice(2)
const core = require(path.resolve(bundle))
const data = path.join(upstream, 'data/poe1')
const rec = path.join(upstream, 'core/test/recordings/ninja')
const evalModule = src => new Function(src.replace(/^\s*export\s+default\s+/m, 'return '))()
const urls = []
core.configure({
  text: async rel => fs.readFileSync(path.join(data, rel), 'utf8'),
  binary: async rel => { const b = fs.readFileSync(path.join(data, rel)); return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength) },
  module: async rel => evalModule(fs.readFileSync(path.join(data, rel), 'utf8'))
}, async url => {
  urls.push(url)
  const u = new URL(url)
  if (u.hostname === 'www.pathofexile.com') {
    const body = JSON.stringify([{ id: 'Standard', rules: [] }, { id: 'Hardcore', rules: [{ id: 'Hardcore' }] }, { id: 'Keepers', rules: [] }, { id: 'Hardcore Keepers', rules: [{ id: 'Hardcore' }] }])
    return { ok: true, status: 200, headers: new Map(), text: async () => body, json: async () => JSON.parse(body) }
  }
  const type = u.searchParams.get('type')
  const file = path.join(rec, (u.pathname.includes('/exchange/') ? 'exchange_' : 'item_') + type + '.json')
  if (!fs.existsSync(file)) return { ok: false, status: 404, headers: new Map(), text: async () => '' }
  const body = fs.readFileSync(file, 'utf8')
  return { ok: true, status: 200, headers: new Map(), text: async () => body, json: async () => JSON.parse(body) }
})
;(async () => {
  const out = await core.ninjaMany('tw', '標準模式', [
    { ns: 'ITEM', name: 'Divine Orb' }, { ns: 'UNIQUE', name: 'Mageblood' }, { ns: 'DIVINATION_CARD', name: 'The Doctor' },
    { ns: 'ITEM', name: 'Exalted Orb' }, { ns: 'GEM', name: 'Empower Support' }, { ns: 'ITEM', name: 'No Such Thing' }])
  const p = out.prices
  const ok = out.ok && out.intl && !/[^\x00-\x7f]/.test(out.league) && out.divineRate > 1 &&
    Math.abs(p[0].chaos - out.divineRate) / out.divineRate < 0.05 && p[1].chaos > 0 && p[2].chaos > 0 && p[3].chaos > 0 &&
    p[4].chaos === null && p[5].chaos === null
  console.log((ok ? 'PASS' : 'FAIL') + ': ninjaMany (tw → intl league ' + out.league + ', divine ' + Math.round(out.divineRate) + 'c, Mageblood ' +
    Math.round(p[1].chaos) + 'c, The Doctor ' + Math.round(p[2].chaos) + 'c, Exalted ' + Math.round(p[3].chaos) + 'c, gem/unknown → null)')
  process.exit(ok ? 0 : 1)
})().catch(e => { console.log('FAIL', e); process.exit(1) })
