// Offline: poe.ninja reference price from upstream recordings (core/test/recordings/ninja).
// Usage: node ninja.cjs <exile-appraiser checkout> <bundle.cjs>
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
const fx = path.join(upstream, 'poe1/test/fixtures/cmn-Hant')
;(async () => {
  let fail = 0
  const check = (label, ok, detail) => { console.log((ok ? 'ok   ' : 'FAIL ') + label + ' ' + JSON.stringify(detail)); if (!ok) fail++ }
  for (const [file, realm] of [['boots-unique-vestigial-01.txt', 'intl'], ['jewel-unique-adorned-01.txt', 'tw'], ['gem-support-01.txt', 'intl']]) {
    const parsed = await core.appraise(fs.readFileSync(path.join(fx, file), 'utf8'), { realm, league: realm === 'tw' ? '標準模式' : 'Standard', clientLanguage: 'cmn-Hant' })
    urls.length = 0
    const out = await core.ninja()
    check(file + ' ' + parsed.item.namespace + ' ' + parsed.item.refName, out.ok || out.notFound, { out, requests: urls.length })
    if (realm === 'tw') check('tw uses intl league', !out.league || !/[^\x00-\x7f]/.test(out.league), out.league)
  }
  const plain = fs.readFileSync(path.join(__dirname, '../../tests/fixtures/body-armour-plain.txt'), 'utf8')
  await core.appraise(plain, { realm: 'intl', league: 'Standard', clientLanguage: 'cmn-Hant' })
  urls.length = 0
  const rare = await core.ninja()
  check('rare is skipped without requests', rare.skip === true && urls.length === 0, rare)
  process.exit(fail ? 1 : 0)
})().catch(e => { console.error(e); process.exit(2) })
