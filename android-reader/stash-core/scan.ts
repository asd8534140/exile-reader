import { activeSubtab, buttonRects, findSubtabButtons, percentile, type TextLine } from './detect'
import { cellRects, parseStashLayouts, stashLeft, type CellRect } from './layout'
import { parseDigitTemplates, readCellQuantity, type QtyImage, type QtyRect } from './quantity'
import layoutFile from './layouts.json'
import digitFile from './digit-templates.json'

const layouts = parseStashLayouts(layoutFile)
const digits = parseDigitTemplates(digitFile)
const ZONES = 8
const MAX_SLOTS = 128
const MAX_PIXELS = 8_500_000

export interface Client {
  width: number
  height: number
  cropX: number
  cropY: number
}

interface IconTemplate {
  refName: string
  fingerprint: readonly number[]
}

export interface CurrencySlot extends QtyRect {
  id: string
  /** Set only after visually confirming the slot in this saved currency layout. */
  pinned?: string
  fingerprint?: readonly number[]
}

interface ScanCell {
  id: string
  rect: QtyRect
  refName: string | null
  qty: number | null
  status: string
}

export interface Scan {
  status: 'ok' | 'not-fragments' | 'unknown-subtab'
  cells: ScanCell[]
}

function validImage (image: QtyImage): void {
  const { width, height, channels, data } = image
  if (![width, height, channels].every(Number.isSafeInteger) ||
      width < 1 || height < 1 || width * height > MAX_PIXELS ||
      ![3, 4].includes(channels) || data.length !== width * height * channels) {
    throw new RangeError('Invalid capture dimensions')
  }
}

function validClient (img: QtyImage, client: Client): void {
  const { width, height, cropX, cropY } = client
  if (![width, height, cropX, cropY].every(Number.isSafeInteger) ||
    width < 1 || height < 300 || width > 5000 || height > 4000 ||
    cropX < 0 || cropY < 0 || cropX + img.width > width || cropY + img.height > height) {
    throw new RangeError('Capture is not a crop of the game client')
  }
}

function inside (img: QtyImage, rect: QtyRect): boolean {
  return [rect.x, rect.y, rect.w, rect.h].every(Number.isSafeInteger) &&
    rect.x >= 0 && rect.y >= 0 && rect.w >= 12 && rect.h >= 12 &&
    rect.x + rect.w <= img.width && rect.y + rect.h <= img.height
}

function greyAt (img: QtyImage, x: number, y: number): number {
  const p = (y * img.width + x) * img.channels
  return Math.round((img.data[p] + img.data[p + 1] + img.data[p + 2]) / 3)
}

function brightness (img: QtyImage, rect: QtyRect, client: Client): number | null {
  const r = { ...rect, x: rect.x - client.cropX, y: rect.y - client.cropY }
  if (!inside(img, r)) return null
  const samples: number[] = []
  for (let y = r.y + 4; y < r.y + r.h - 4; y++) {
    for (let x = r.x + 6; x < r.x + r.w - 6; x++) samples.push(greyAt(img, x, y))
  }
  return samples.length ? percentile(Uint8Array.from(samples), 0.99) : null
}

function scanKnown (
  img: QtyImage, cell: CellRect | QtyRect, id: string, refName: string | null, clientH: number, maxDigits: 3 | 5
): ScanCell {
  const rect = { x: cell.x, y: cell.y, w: cell.w, h: cell.h }
  if (!inside(img, rect)) return { id, rect, refName, qty: null, status: 'outside' }
  const result = readCellQuantity(img, rect, digits, { clientH, maxDigits })
  // A known slot can still be empty. A missing glyph is never turned into quantity 1.
  return { id, rect, refName, qty: result.qty, status: refName == null ? 'unknown-item' : result.reason }
}

/** OCR lines are in client coordinates. Receives RGB/RGBA pixels of the actual, unscaled client crop. */
export function scanFragments (image: QtyImage, client: Client, lines: readonly TextLine[], lang: 'zh' | 'en'): Scan {
  validImage(image)
  validClient(image, client)
  const left = stashLeft(client.width, client.height)
  const detected = findSubtabButtons(lines, client.height, lang, left)
  if (!detected.found) return { status: 'not-fragments', cells: [] }
  const values = buttonRects(client.height, detected.yOffset, left).map(r => brightness(image, r, client))
  const subtab = values.every(v => v != null) ? activeSubtab(values as number[]) : null
  if (!subtab) return { status: 'unknown-subtab', cells: [] }
  const cells = cellRects(layouts, subtab, client.height, detected.yOffset, left).map((slot, index) => {
    const rect = { ...slot, x: slot.x - client.cropX, y: slot.y - client.cropY }
    return scanKnown(image, rect, subtab + '-' + index, slot.refName, client.height, 3)
  })
  return { status: 'ok', cells }
}

/** Summarize colors in the center/lower icon, away from the quantity in the top-left. */
export function iconFingerprint (img: QtyImage, rect: QtyRect): number[] {
  validImage(img)
  if (!inside(img, rect)) throw new RangeError('Icon is outside the crop')
  const normal: number[] = []
  for (let sy = 0; sy < ZONES; sy++) for (let sx = 0; sx < ZONES; sx++) {
    const x = rect.x + Math.floor(rect.w * (0.15 + (sx + 0.5) * 0.70 / ZONES))
    const y = rect.y + Math.floor(rect.h * (0.40 + (sy + 0.5) * 0.48 / ZONES))
    const p = (y * img.width + x) * img.channels
    normal.push(img.data[p], img.data[p + 1], img.data[p + 2])
  }
  return normal
}

function distance (a: readonly number[], b: readonly number[]): number {
  if (a.length !== b.length || b.some(v => !Number.isInteger(v) || v < 0 || v > 255)) return Infinity
  return a.reduce((sum, v, i) => sum + Math.abs(v - b[i]), 0) / a.length
}

function match (img: QtyImage, rect: QtyRect, templates: readonly IconTemplate[]): string | null {
  const seen = iconFingerprint(img, rect)
  if (Math.max(...seen) - Math.min(...seen) < 16) return null
  const bestByName = new Map<string, number>()
  for (const t of templates) {
    const error = distance(seen, t.fingerprint)
    bestByName.set(t.refName, Math.min(error, bestByName.get(t.refName) ?? Infinity))
  }
  const sorted = [...bestByName].sort((a, b) => a[1] - b[1])
  const best = sorted[0]
  return best && best[1] <= 18 && (sorted[1]?.[1] ?? Infinity) - best[1] >= 8 ? best[0] : null
}

/** Currency slots and optional examples come from a locally confirmed, versioned calibration. */
export function scanCurrency (
  image: QtyImage, client: Client, slots: readonly CurrencySlot[], templates: readonly IconTemplate[] = []
): Scan {
  validImage(image)
  validClient(image, client)
  if (slots.length > MAX_SLOTS || templates.length > 256 ||
     new Set(slots.map(s => s.id)).size !== slots.length) throw new RangeError('Invalid slot catalog')
  return {
    status: 'ok',
    cells: slots.map(s => {
      const rect = { x: s.x - client.cropX, y: s.y - client.cropY, w: s.w, h: s.h }
      if (s.pinned && s.fingerprint && inside(image, rect)) {
        const seen = iconFingerprint(image, rect)
        const spread = Math.max(...seen) - Math.min(...seen)
        const agrees = spread >= 16 && distance(seen, s.fingerprint) <= 18
        const cell = scanKnown(image, rect, s.id, s.pinned, client.height, 5)
        if (agrees) return cell.status === 'empty' ? { ...cell, status: 'quantity-unknown' } : cell
        if (spread < 16 && cell.status === 'empty') return { ...cell, refName: null }
        return { ...cell, refName: null, status: 'unknown-item' }
      }
      const recognized = inside(image, rect) ? match(image, rect, templates) : null
      const refName = s.pinned || recognized
      const cell = scanKnown(image, rect, s.id, refName, client.height, 5)
      if (recognized && refName !== recognized) return { ...cell, refName: null, status: 'unknown-item' }
      if (recognized && cell.status === 'empty') return { ...cell, status: 'quantity-unknown' }
      return cell
    })
  }
}
