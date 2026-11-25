// Headless Chromium: the trade-page copy hook (ReaderView.COPY_HOOK) forwards whisper text from
// navigator.clipboard.writeText and from execCommand('copy') to the Android bridge, once.
// Usage: node tests/whisper-hook.cjs (from android-reader)
const { chromium } = require('playwright')
const fs = require('fs')
const src = fs.readFileSync('src/tw/poepocket/reader/ReaderView.java', 'utf8')
const block = /COPY_HOOK="[\s\S]*?";\n/.exec(src)[0]
const hook = [...block.split('=').slice(1).join('=').matchAll(/"((?:[^"\\]|\\.)*)"/g)].map(m => m[1]).join('').replace(/\\"/g, '"').replace(/\\\\/g, '\\')
;(async () => {
  const browser = await chromium.launch()
  const page = await browser.newPage()
  await page.route('https://pathofexile.tw/**', r => r.fulfill({ contentType: 'text/html; charset=utf-8', body:
    `<button id=a onclick="navigator.clipboard.writeText('@Seller1 你好，我想購買 獵首')">密語</button>
     <textarea id=t>@Seller2 Hi, I would like to buy your Headhunter</textarea>
     <button id=b onclick="var t=document.getElementById('t');t.focus();t.select();document.execCommand('copy')">Whisper</button>` }))
  await page.goto('https://pathofexile.tw/trade/search/Standard')
  await page.evaluate(() => { window.copied = []; window.PoeReader = { copy: s => window.copied.push(s) } })
  await page.evaluate(hook); await page.evaluate(hook)
  await page.click('#a'); await page.click('#b')
  const copied = await page.evaluate(() => window.copied)
  const ok = copied.length === 2 && copied[0] === '@Seller1 你好，我想購買 獵首' && copied[1].startsWith('@Seller2')
  console.log(ok ? 'PASS: whisper copy hook ' + JSON.stringify(copied) : 'FAIL ' + JSON.stringify(copied))
  await browser.close(); process.exit(ok ? 0 : 1)
})()
