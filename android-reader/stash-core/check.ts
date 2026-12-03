import assert from 'node:assert/strict'
import { activeSubtab, buttonRects } from './detect'
import { cellRects, parseStashLayouts } from './layout'
import { decodeQtyCrop, parseDigitTemplates, readCellQuantity, type QtyCrop } from './quantity'
import { iconFingerprint, scanCurrency, scanFragments } from './scan'
import df from './digit-templates.json'
import lf from './layouts.json'

const templates = parseDigitTemplates(df)
const letters = '13715'
const w = 84, h = 35
const ink = new Float32Array(w * h)
for (let n = 0; n < letters.length; n++) {
  const digit = templates.digits[Number(letters[n])]!
  const start = 8 + n * 11
  for (let y = 0; y < 15; y++) for (let x = 0; x < 11; x++) {
    ink[(5 + y) * w + start + x] = Math.max(0, Math.min(155, digit[y * 11 + x] * 650 + 15))
  }
}
const crop: QtyCrop = { w, h, white: ink, ink, rgb: new Float32Array(w*h*3), masked: null, x0: 0, y0: 0, k: 1 }
assert.equal(decodeQtyCrop(crop, templates, undefined, false, 5).qty, 13715)
const fourInk=Float32Array.from(ink,(v,i)=>i%w<52?v:0)
assert.equal(decodeQtyCrop({ ...crop, ink:fourInk, white:fourInk },templates,undefined,false,5).qty,1371)
assert.equal(decodeQtyCrop(crop, templates).reason, 'too-many')
assert.equal(decodeQtyCrop(crop, templates, undefined, false, 4).reason, 'too-many')
assert.equal(
  decodeQtyCrop({ ...crop, masked: Uint8Array.from(ink, (_, i) => i === 5*w+8 ? 1 : 0) },
    templates, undefined, false, 5).reason, 'masked')

const layout = parseStashLayouts(lf)
assert.equal(cellRects(layout, 'general', 1440).length, 52)
assert.equal(cellRects(layout, 'threads', 1440).length, 10)
assert.equal(activeSubtab([141, 162, 142]), 'threads')
assert.equal(activeSubtab([160, 162, 141]), null)
assert.equal(activeSubtab([142, 141, 167]), null)

const image = { width: 950, height: 900, channels: 3, data: new Uint8Array(950*900*3) }
const client = { width: 2560, height: 1440, cropX: 0, cropY: 0 }
const buttons = buttonRects(1440)
const lines = buttons.map((b, i) => ({ ...b, y: 194, h: 14, text: ['一般','綢帶','異能'][i] }))
for (let y = buttons[0].y; y < buttons[0].y + buttons[0].h; y++) {
  image.data.fill(170, (y * image.width + buttons[0].x) * 3, (y * image.width + buttons[0].x + buttons[0].w) * 3)
}
assert.equal(scanFragments(image, client, lines, 'zh').cells.length, 52)
assert.equal(scanFragments(image, client, [], 'zh').status, 'not-fragments')
const slot = { id: 'x', x: 120, y: 140, w: 72, h: 32 }
image.data.fill(0)
for (let y = slot.y+13; y < slot.y+slot.h; y++) for (let x = slot.x; x < slot.x+slot.w; x++) {
  const offset = (y*image.width+x)*3
  image.data.set([50, (x+y)%3*50, 20],offset)
}
const fp = iconFingerprint(image, slot)
const learned = [{ refName: 'Chaos Orb', fingerprint: fp }]
const observed = scanCurrency(image, client, [slot], learned).cells[0]
assert.equal(observed.refName, 'Chaos Orb')
assert.equal(observed.qty, null)
assert.equal(observed.status, 'quantity-unknown')
assert.equal(scanCurrency(image, client, [{ ...slot, pinned: 'Divine Orb' }], learned).cells[0].status, 'unknown-item')
assert.equal(scanCurrency(image, client, [slot], [{ refName: 'Chaos Orb', fingerprint: fp },
  { refName: 'Divine Orb', fingerprint: fp }]).cells[0].refName, null)
assert.equal(scanCurrency(image, client, [slot]).cells[0].qty, null)
assert.equal(readCellQuantity(image, { ...slot,x: 0 },templates,{clientH: 1440,maxDigits: 5}).reason,'outside')
console.log('PASS: stash alignment, ambiguous icons, 5-digit OCR, digit masking and uncertain quantities')
const calibrated = { ...slot, pinned: 'Chaos Orb', fingerprint: fp }
assert.equal(scanCurrency(image, client, [calibrated]).cells[0].status, 'quantity-unknown')
for (let y = slot.y + 13; y < slot.y + slot.h; y++) for (let x = slot.x; x < slot.x + slot.w; x++) {
  image.data.set([3, 5, x % 2 ? 10 : 130], (y * image.width + x) * 3)
}
assert.equal(scanCurrency(image, client, [calibrated]).cells[0].refName, null)
assert.equal(scanCurrency(image, client, [calibrated]).cells[0].status, 'unknown-item')
image.data.fill(0)
assert.equal(scanCurrency(image, client, [calibrated]).cells[0].status, 'empty')
console.log('PASS: saved currency slot keeps uncertain quantities and refuses an altered icon')
