// Writes ExileCore.appraise() output for fixtures so the JVM check can consume real core JSON.
// Usage: node dump.cjs <exile-appraiser> <bundle.cjs> <outdir> <fixture.txt>...
const fs = require('node:fs'), path = require('node:path')
const [upstream, bundle, outdir, ...files] = process.argv.slice(2)
const core = require(path.resolve(bundle))
const data = path.join(upstream, 'data/poe1')
core.configure({
  text: async r => fs.readFileSync(path.join(data, r), 'utf8'),
  binary: async r => { const b = fs.readFileSync(path.join(data, r)); return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength) },
  module: async r => new Function(fs.readFileSync(path.join(data, r), 'utf8').replace(/^\s*export\s+default\s+/m, 'return '))()
}, async () => { throw new Error('offline') })
;(async () => {
  for (const f of files) {
    const text = fs.readFileSync(f, 'utf8')
    const r = await core.appraise(text, { realm: 'tw', league: 'Standard', clientLanguage: /Rarity:/.test(text) ? 'en' : 'cmn-Hant' })
    fs.writeFileSync(path.join(outdir, path.basename(f, '.txt') + '.json'), JSON.stringify(r))
    fs.copyFileSync(f, path.join(outdir, path.basename(f)))
  }
  // Round trip: apply edits produced by Java (if present) and print the resulting query stats.
  const edits = path.join(outdir, 'edits.json')
  if (fs.existsSync(edits)) {
    const e = JSON.parse(fs.readFileSync(edits, 'utf8'))
    const text = fs.readFileSync(path.join(outdir, e.fixture + '.txt'), 'utf8')
    const a = await core.appraise(text, { realm: 'tw', league: 'Standard', clientLanguage: 'cmn-Hant' })
    const q = await core.search(e.preset, e.stats, e.filters, false)
    console.log(JSON.stringify(q.request.query.stats))
  }
})()
