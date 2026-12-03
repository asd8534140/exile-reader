// Headless Chromium: ReaderView.ZH_SCRIPT translates the international trade page (exact texts, '#' stat
// templates with real numbers, placeholders, content added later) and ReaderView.FOCUS_HOOK fill-in.
// Usage: node tests/trade-zh.cjs (from android-reader)
const { chromium } = require('playwright')
const fs = require('fs')
const src = fs.readFileSync('src/tw/poepocket/reader/ReaderView.java', 'utf8')
const grab = name => [...new RegExp(name + '="[\\s\\S]*?";\\n').exec(src)[0].split('=').slice(1).join('=').matchAll(/"((?:[^"\\]|\\.)*)"/g)]
  .map(m => m[1]).join('').replace(/\\"/g, '"').replace(/\\\\/g, '\\')
const dict = { t: { 'Svalinn': '史瓦林', 'Search': '搜尋', 'Show Filters': '顯示篩選', 'Headhunter': '獵首', 'Leather Belt': '皮革腰帶', 'Explicit': '詞綴', 'Search Items...': '搜尋物品…' },
  p: { '+# to maximum Life': '+# 最大生命', '#% increased Damage with Hits against Rare monsters': '擊中稀有怪物增加 #% 傷害', 'Adds # to # Fire Damage': '附加 # 至 # 火焰傷害' } }
;(async () => {
  const browser = await chromium.launch()
  const page = await browser.newPage()
  await page.route('https://www.pathofexile.com/**', r => r.fulfill({ contentType: 'text/html; charset=utf-8', body:
    `<input id=q placeholder="Search Items..."><button>Search</button><span>Show Filters</span>
     <ul><li><span>Explicit</span> <span>+# to maximum Life</span></li></ul>
     <div id=res></div>` }))
  await page.goto('https://www.pathofexile.com/trade/search/Standard')
  await page.evaluate(d => { window.PoeReader = { zhDict: () => JSON.stringify(d) } }, dict)
  await page.evaluate(grab('ZH_SCRIPT')); await page.evaluate(grab('FOCUS_HOOK'))
  await page.evaluate(() => { document.getElementById('res').innerHTML = '<div>Headhunter</div><div>Leather Belt</div><div>+55 to maximum Life</div><div>28% increased Damage with Hits against Rare monsters</div><div>Adds 12 to 24 Fire Damage</div><div>Unknown English line 5</div>' })
  await page.waitForTimeout(150)
  const body = await page.evaluate(() => document.body.innerText)
  const placeholder = await page.evaluate(() => document.getElementById('q').placeholder)
  await page.click('#q')
  await page.evaluate(v => { const a = window.__poeLastInput; a.value = v; a.dispatchEvent(new Event('input', { bubbles: true })) }, 'to maximum Life')
  const filled = await page.evaluate(() => document.getElementById('q').value)
  const want = ['搜尋', '顯示篩選', '+# 最大生命', '獵首', '皮革腰帶', '+55 最大生命', '擊中稀有怪物增加 28% 傷害', '附加 12 至 24 火焰傷害', 'Unknown English line 5']
  const missing = want.filter(w => !body.includes(w))
  // Chinese typed straight into the site's search box → pick from the list → English in the box.
  await page.evaluate(grab('ZH_INPUT'))
  await page.fill('#q', '史瓦')
  const listed = await page.evaluate(() => { const b = document.querySelector('[data-poe-reader]'); return b && b.style.display !== 'none' ? b.innerText : '' })
  await page.evaluate(() => { const row = document.querySelector('[data-poe-reader] div'); row.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true })) })
  const picked = await page.evaluate(() => document.getElementById('q').value)
  const statPick = await page.evaluate(() => { const q = document.getElementById('q'); q.value = '最大生命'; q.dispatchEvent(new Event('input', { bubbles: true }));
    const b = document.querySelector('[data-poe-reader]'); return b.innerText })
  console.log('list: ' + JSON.stringify(listed) + ' → ' + picked + ' | stat list: ' + JSON.stringify(statPick.split('\n')[0]))
  const ok = !missing.length && placeholder === '搜尋物品…' && filled === 'to maximum Life' && listed.includes('史瓦林') && listed.includes('Svalinn') && picked === 'Svalinn' && statPick.includes('to maximum Life')
  console.log(ok ? 'PASS: trade page 中文化 (exact, # templates with numbers, later content, placeholder) + fill-in' : 'FAIL missing ' + JSON.stringify(missing) + ' placeholder=' + placeholder + ' filled=' + filled + '\n' + body)
  await browser.close(); process.exit(ok ? 0 : 1)
})()
