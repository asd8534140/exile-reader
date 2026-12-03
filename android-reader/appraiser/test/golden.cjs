// Offline harness: the bundled Android core must reproduce ExileAppraiser's committed golden queries.
// Usage: node golden.cjs <exile-appraiser checkout> <bundle.cjs>
const fs = require('node:fs')
const path = require('node:path')
const [upstream, bundle] = process.argv.slice(2)
const core = require(path.resolve(bundle))
const data = path.join(upstream, 'data/poe1')
// Same transform as assets/appraiser/host.js uses inside the WebView.
const evalModule = src => new Function(src.replace(/^\s*export\s+default\s+/m, 'return '))()
core.configure({
  text: async rel => fs.readFileSync(path.join(data, rel), 'utf8'),
  binary: async rel => { const b = fs.readFileSync(path.join(data, rel)); return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength) },
  module: async rel => evalModule(fs.readFileSync(path.join(data, rel), 'utf8'))
}, async () => { throw new Error('offline harness: network disabled') })
;(async () => {
  const dir = path.join(upstream, 'poe1/test/fixtures/cmn-Hant')
  let same = 0, diff = 0, failed = 0, skipped = 0
  for (const file of fs.readdirSync(dir).filter(f => f.endsWith('.txt')).sort()) {
    const name = file.replace(/\.txt$/, '')
    const text = fs.readFileSync(path.join(dir, file), 'utf8')
    for (const realm of ['intl', 'tw']) {
      const snap = path.join(dir, `${name}.query.${realm}.json`)
      if (!fs.existsSync(snap)) { skipped++; continue }
      const parsed = await core.appraise(text, { realm, league: 'Standard', clientLanguage: 'cmn-Hant', searchStatRange: 10 })
      if (!parsed.ok) { failed++; console.log('PARSE FAIL', name, realm, parsed.error); continue }
      const built = await core.search(parsed.active, [], {}, false)
      const out = JSON.stringify({ api: built.api, request: built.request ?? null }, null, 2) + '\n'
      if (built.api === 'bulk') { skipped++; continue }
      if (out === fs.readFileSync(snap, 'utf8')) same++
      else { diff++; console.log('DIFF', name, realm) }
    }
  }
  console.log(JSON.stringify({ identical: same, different: diff, parseFailures: failed, skipped }))
  process.exit(diff || failed ? 1 : 0)
})().catch(e => { console.error(e); process.exit(2) })
