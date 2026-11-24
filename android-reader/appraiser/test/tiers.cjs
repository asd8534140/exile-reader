// Compare tier-ladders.tsv.gz against "(Tier: N)" + roll ranges in upstream advanced-copy fixtures.
// Usage: node tiers.cjs <exile-appraiser> <bundle.cjs> <tier-ladders.tsv.gz>
const fs = require('node:fs'), path = require('node:path'), zlib = require('node:zlib')
const [upstream, bundle, ladderFile] = process.argv.slice(2)
const core = require(path.resolve(bundle))
const data = path.join(upstream, 'data/poe1')
core.configure({
  text: async r => fs.readFileSync(path.join(data, r), 'utf8'),
  binary: async r => { const b = fs.readFileSync(path.join(data, r)); return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength) },
  module: async r => new Function(fs.readFileSync(path.join(data, r), 'utf8').replace(/^\s*export\s+default\s+/m, 'return '))()
}, async () => { throw new Error('offline') })
const baseTag = new Map(), ladders = new Map()
for (const line of zlib.gunzipSync(fs.readFileSync(ladderFile)).toString('utf8').split('\n')) {
  const f = line.split('\t')
  if (f[0] === 'B') baseTag.set(f[1], f[2])
  if (f[0] === 'T') { const k = f[1] + '|' + f[2]; if (!ladders.has(k)) ladders.set(k, []); ladders.get(k).push({ tier: +f[3], min: +f[5], max: +f[6] }) }
}
;(async () => {
  const files = []
  for (const d of ['cmn-Hant', 'en', 'quality', 'filter-visibility']) {
    const dir = path.join(upstream, 'poe1/test/fixtures', d)
    for (const f of fs.readdirSync(dir)) if (f.endsWith('.txt')) files.push(path.join(dir, f))
  }
  const tally = { checked: 0, tierAndRange: 0, tierOnly: 0, rangeOnly: 0, mismatch: 0, noLadder: 0 }
  for (const file of files) {
    const text = fs.readFileSync(file, 'utf8')
    if (!/(Tier: \d|階層：\d|階級：\d)/.test(text)) continue
    const lang = /Item Class:|Rarity:/.test(text) ? 'en' : 'cmn-Hant'
    const r = await core.appraise(text, { realm: 'intl', clientLanguage: lang })
    if (!r.ok || !r.item.baseRef || !['Rare', 'Magic'].includes(r.item.rarity)) continue
    const tag = baseTag.get(r.item.baseRef)
    for (const p of r.presets) for (const s of p.stats) for (const src of s.sources) {
      if (src.statCount > 1 || !src.tier || !['explicit'].includes(src.type) || !s.tradeId.length || src.min === undefined) continue
      if (!['prefix', 'suffix'].includes(src.generation)) continue
      tally.checked++
      const ladder = tag && s.tradeId.map(id => ladders.get(tag + '|' + id.replace(/^[a-z]+\./, 'explicit.'))).find(Boolean)
      if (!ladder) { tally.noLadder++; if (process.env.V) console.log('noladder', path.basename(file), r.item.baseRef, tag, s.text, s.tradeId.join(','), src.generation, 'T'+src.tier); continue }
      const row = ladder.find(x => x.tier === src.tier)
      const range = ladder.find(x => x.min === Math.min(src.min, src.max) && x.max === Math.max(src.min, src.max))
      if (row && range && row === range) tally.tierAndRange++
      else if (row && !range) { tally.tierOnly++; console.log('range differs', path.basename(file), r.item.baseRef, s.text, 'T' + src.tier, src.min, src.max, '| ladder', row.min, row.max) }
      else if (range) { tally.rangeOnly++; console.log('tier differs', path.basename(file), r.item.baseRef, s.text, 'T' + src.tier, '| ladder T' + range.tier) }
      else { tally.mismatch++; console.log('mismatch', path.basename(file), r.item.baseRef, s.text, 'T' + src.tier, src.min, src.max) }
    }

  }
  console.log(JSON.stringify(tally))
})()
