// Loads assets/appraiser/index.html in Chromium exactly as AppraiserEngine serves it, with a fake
// AndroidAppraiser bridge, then runs appraise + search(send=false) on upstream fixtures.
// Usage: node webview-page.cjs <assets/appraiser> <fixture.txt>...
const { chromium } = require('playwright')
const fs = require('node:fs'), path = require('node:path')
const [assets, ...fixtures] = process.argv.slice(2)
;(async () => {
  const browser = await chromium.launch()
  const page = await browser.newPage()
  const errors = []
  page.on('pageerror', e => errors.push(e.message))
  page.on('console', m => { if (m.type() === 'error') errors.push(m.text()) })
  await page.route('https://appraiser.poelocal.invalid/**', route => {
    const rel = new URL(route.request().url()).pathname
    const file = path.join(assets, rel)
    if (!fs.existsSync(file)) return route.fulfill({ status: 403, body: '' })
    const type = rel.endsWith('.html') ? 'text/html' : rel.endsWith('.js') ? 'text/javascript' : 'application/octet-stream'
    route.fulfill({ status: 200, contentType: type, body: fs.readFileSync(file) })
  })
  await page.addInitScript(() => {
    window.__results = {}
    window.AndroidAppraiser = {
      ready: () => { window.__ready = true },
      deliver: (id, json, error) => { window.__results[id] = { json, error } },
      request: (id, url) => setTimeout(() => window.__httpFail(id, 'offline test: ' + url), 0)
    }
  })
  const t0 = Date.now()
  await page.goto('https://appraiser.poelocal.invalid/index.html')
  await page.waitForFunction(() => window.__ready === true, null, { timeout: 20000 })
  let id = 0
  const call = async (fn, args) => {
    const n = ++id
    await page.evaluate(([n, fn, a]) => window.__call(n, fn, a), [n, fn, JSON.stringify(args)])
    await page.waitForFunction(n => window.__results[n], n, { timeout: 60000 })
    const r = await page.evaluate(n => window.__results[n], n)
    if (r.error) throw new Error(r.error)
    return JSON.parse(r.json)
  }
  // warm must only load data and never replace the item session.
  {
    const first = fs.readFileSync(fixtures[0], 'utf8')
    const a = await call('appraise', [first, { realm: 'tw', league: 'Standard', clientLanguage: 'cmn-Hant' }])
    const w = await call('warm', ['cmn-Hant'])
    const q = await call('search', [a.active, [], {}, false])
    const same = JSON.stringify(q.request).includes(encodeURIComponent('x').slice(0, 0)) && q.api === 'trade'
    console.log('warm keeps session:', JSON.stringify({ warmOk: w.ok, api: q.api, type: q.request && q.request.query && q.request.query.type }))
  }
  for (const f of fixtures) {
    const text = fs.readFileSync(f, 'utf8')
    const s = Date.now()
    const a = await call('appraise', [text, { realm: 'tw', league: 'Standard', clientLanguage: /Rarity:/.test(text) ? 'en' : 'cmn-Hant' }])
    const parseMs = Date.now() - s
    const q = await call('search', [a.active, [], {}, false])
    let online
    try { await call('search', [a.active, [], {}, true]) } catch (e) { online = e.message }
    console.log(path.basename(f), JSON.stringify({ ok: a.ok, rarity: a.item?.rarity, base: a.item?.baseRef, ilvl: a.item?.itemLevel,
      stats: a.presets?.[0]?.stats.length, api: q.api, webUrl: (q.webUrl || '').slice(0, 60), parseMs, onlineError: online }))
  }
  console.log('total', Date.now() - t0, 'ms; page errors:', errors.length ? errors : 'none')
  await browser.close()
})().catch(e => { console.error('FAIL', e); process.exit(1) })
