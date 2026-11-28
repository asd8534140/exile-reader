// Offline replay of the screenshot price path with the SAME core file the APK ships
// (assets/appraiser/exile-core.js, loaded like the WebView page loads it), no network.
//   node screenshot-replay.cjs <assets/appraiser> <corrected.jsonl> <out.jsonl>
// Input lines {id, text} come from tests/ScreenshotPriceReplay (prepare: the app's AI text corrections).
// For each item and both realms: appraise → the active preset's trade request (search with send=false).
// Output lines {id, realm, language, ok, error, item, request}. Java (check) applies the app's
// request rewrite (交易方式, 穢生) and compares with the expectations.
'use strict'
const fs = require('fs')
const vm = require('vm')
const path = require('path')

const [dir, input, output] = process.argv.slice(2)
const data = path.join(dir, 'data/poe1')
const ctx = { console, setTimeout, clearTimeout, TextDecoder, TextEncoder, URL, URLSearchParams, AbortController, structuredClone }
ctx.window = ctx
ctx.globalThis = ctx
vm.createContext(ctx)
vm.runInContext(fs.readFileSync(path.join(dir, 'exile-core.js'), 'utf8') + '\n;globalThis.ExileCore = ExileCore;', ctx)
const core = ctx.ExileCore
// same as host.js: client_strings.js is `export default {...}`
const evalModule = src => vm.runInContext('(function(){' + src.replace(/^\s*export\s+default\s+/m, 'return ') + '})()', ctx)
const source = {
  text: async rel => fs.readFileSync(path.join(data, rel), 'utf8'),
  binary: async rel => { const b = fs.readFileSync(path.join(data, rel)); return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength) },
  module: async rel => evalModule(fs.readFileSync(path.join(data, rel), 'utf8'))
}
core.configure(source, async () => { throw new Error('offline replay: no network') })

;(async () => {
  const lines = fs.readFileSync(input, 'utf8').split('\n').filter(Boolean).map(l => JSON.parse(l))
  const out = []
  for (const { id, text, language } of lines) {
    for (const realm of ['tw', 'intl']) {
      const clientLanguage = language // AppraiserEngine.clientLanguage (from the Java prepare step)
      const row = { id, realm, language: clientLanguage }
      try {
        const r = await core.appraise(text, { realm, league: 'Standard', clientLanguage, searchStatRange: 10 })
        row.ok = !!r.ok
        if (!r.ok) row.error = r.error
        else {
          row.item = r.item
          const s = await core.search(r.active, [], {}, false)
          if (s.ok && s.request) row.request = s.request
          else row.searchError = s.error || 'no request (' + (s.api || '?') + ')'
        }
      } catch (e) { row.ok = false; row.error = String((e && e.message) || e) }
      out.push(JSON.stringify(row))
    }
  }
  fs.writeFileSync(output, out.join('\n') + '\n')
  console.log('replayed ' + lines.length + ' items × 2 realms → ' + output)
})().catch(e => { console.error(e); process.exit(1) })
