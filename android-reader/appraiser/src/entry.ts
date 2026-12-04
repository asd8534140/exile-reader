/**
 * Android facade over ExileAppraiser v0.3.13 (MIT) PoE1 core.
 *
 * Upstream parser / filter presets / trade query / trade client are bundled unchanged from
 * Hsiung-Shao/exile-appraiser tag v0.3.13 (poe1/src + core/src).  This file only:
 *   1. turns the upstream objects into JSON the Java UI can render, and
 *   2. applies the Java UI's edits (checkbox / min / max) back onto the upstream preset
 *      before calling the upstream trade functions.
 * Data files and HTTP are injected by the host (Android WebView bridge or Node test harness).
 */
import type { DataSource } from '@exile-appraiser/core/games/adapter'
import type { HttpFetch } from '@exile-appraiser/core/http'
import { withRetryAfter } from '@exile-appraiser/core/http'
import { fetchLeagues, pickLeague } from '@exile-appraiser/core/realm/leagues'
import type { Language, Realm } from '@exile-appraiser/core/realm'
import {
  poe1Adapter, createPresets, createTradeRequest, apiToSatisfySearch, webSearchUrl,
  webExchangeUrl, searchPrices, bulkPrices, resetTradeSessions
} from '../poe1/src/index'
import type { ParsedItem, FilterPreset, FilterOrGroup } from '../poe1/src/index'
import {
  parseItemOverview, parseExchangeOverview, ninjaItemOverviewUrl, ninjaExchangeUrl, lookupPrice,
  ninjaDetailsUrl, autoCurrencyPoe1, NINJA_CACHE_TTL_MS
} from '@exile-appraiser/core/ninja'
import type { NinjaSnapshotEntry, NinjaQuery } from '@exile-appraiser/core/ninja'
import { requestTradeResultList, requestResults } from '../poe1/src/web/price-check/trade/pathofexile-trade'

export const UPSTREAM = 'ExileAppraiser v0.3.13 (9c08051922e538780ddc0099a0374ab4808d36d7)'

interface StatSourceJson {
  type?: string
  generation?: string
  name?: string
  tier?: number
  rank?: number
  statCount?: number
  value?: number
  min?: number
  max?: number
}

interface StatJson {
  index: number
  group?: string
  text: string
  tradeId: string[]
  statRef: string
  tag: string
  disabled: boolean
  hidden?: string
  roll?: { value: number, min: number | '' | undefined, max: number | '' | undefined, defaultMin: number, defaultMax: number, boundsMin?: number, boundsMax?: number, dp: boolean, negated: boolean }
  option?: number
  sources: StatSourceJson[]
  children?: StatJson[]
}

interface Session {
  item: ParsedItem
  realm: Realm
  league: string
  lang: Language
  presets: FilterPreset[]
  active: string
}

let session: Session | undefined
let http: HttpFetch | undefined
let rawHttp: HttpFetch | undefined
let loadedLang: Language | undefined
let dataSource: DataSource | undefined

export function configure (source: DataSource, fetcher: HttpFetch): void {
  dataSource = source
  rawHttp = fetcher
  http = withRetryAfter(fetcher, {})
}

async function ensureData (lang: Language): Promise<void> {
  if (!dataSource) throw new Error('資料來源尚未設定')
  if (loadedLang !== lang) {
    await poe1Adapter.loadData(dataSource, lang)
    loadedLang = lang
  }
}

function statJson (filter: FilterOrGroup, index: number): StatJson {
  if (filter.group) {
    return {
      index,
      group: filter.group,
      text: filter.meta.text,
      tradeId: filter.meta.tradeId,
      statRef: filter.meta.statRef,
      tag: filter.meta.tag,
      disabled: filter.meta.disabled,
      sources: [],
      children: filter.stats.map((s, i) => statJson(s, i))
    }
  }
  return {
    index,
    text: filter.text,
    tradeId: filter.tradeId,
    statRef: filter.statRef,
    tag: filter.tag,
    disabled: filter.disabled,
    hidden: filter.hidden,
    roll: filter.roll && {
      value: filter.roll.value,
      min: filter.roll.min,
      max: filter.roll.max,
      defaultMin: filter.roll.default.min,
      defaultMax: filter.roll.default.max,
      boundsMin: filter.roll.bounds?.min,
      boundsMax: filter.roll.bounds?.max,
      dp: filter.roll.dp,
      negated: filter.roll.isNegated
    },
    option: filter.option?.value,
    sources: (filter.sources ?? []).map(source => ({
      type: source.modifier?.info?.type,
      generation: source.modifier?.info?.generation,
      name: source.modifier?.info?.name,
      tier: source.modifier?.info?.tier,
      rank: source.modifier?.info?.rank,
      statCount: source.modifier?.stats?.length ?? 0,
      value: source.contributes?.value,
      min: source.contributes?.min,
      max: source.contributes?.max
    }))
  }
}

function itemJson (item: ParsedItem) {
  return {
    name: item.info.name,
    refName: item.info.refName,
    namespace: item.info.namespace,
    baseName: item.uniqueBase?.name ?? (item.info.namespace === 'ITEM' ? item.info.name : undefined),
    baseRef: item.uniqueBase?.refName ?? (item.info.namespace === 'ITEM' ? item.info.refName : undefined),
    rarity: item.rarity,
    category: item.category,
    itemLevel: item.itemLevel,
    quality: item.quality,
    gemLevel: item.gemLevel,
    mapTier: item.mapTier,
    linked: item.sockets?.linked,
    corrupted: item.isCorrupted,
    unidentified: item.isUnidentified,
    mirrored: item.isMirrored ?? false,
    fractured: item.isFractured ?? false,
    synthesised: item.isSynthesised ?? false,
    foulborn: item.isFoulborn ?? false,
    influences: item.influences,
    unknown: item.unknownModifiers.map(m => m.text),
    stackSize: item.stackSize?.value
  }
}

function presetJson (preset: FilterPreset) {
  const f = preset.filters
  return {
    id: preset.id,
    stats: preset.stats.map((s, i) => statJson(s, i)),
    filters: {
      itemLevel: f.itemLevel && { value: f.itemLevel.value, max: f.itemLevel.max, disabled: f.itemLevel.disabled },
      gemLevel: f.gemLevel && { value: f.gemLevel.value, max: f.gemLevel.max, disabled: f.gemLevel.disabled },
      quality: f.quality && { value: f.quality.value, max: f.quality.max, disabled: f.quality.disabled },
      linkedSockets: f.linkedSockets && { value: f.linkedSockets.value, disabled: f.linkedSockets.disabled },
      corrupted: f.corrupted && { value: f.corrupted.value, exact: f.corrupted.exact ?? false },
      rarity: f.rarity && { value: f.rarity.value, disabled: f.rarity.disabled },
      searchName: f.searchExact.name ?? f.searchExact.baseType ?? ''
    }
  }
}

export interface AppraiseOptions {
  realm: Realm
  league?: string
  clientLanguage?: Language
  searchStatRange?: number
}

/** Parse raw Ctrl+C / Ctrl+Alt+C item text with the upstream parser and build upstream presets. */
export async function appraise (text: string, opts: AppraiseOptions) {
  const clientLanguage: Language = opts.clientLanguage ?? (opts.realm === 'tw' ? 'cmn-Hant' : 'cmn-Hant')
  await ensureData(clientLanguage)
  const langInfo = await poe1Adapter.prepareItemText(text, opts.realm)
  const parsed = poe1Adapter.parseClipboard(text)
  if (!parsed.ok) return { ok: false, error: parsed.error, language: langInfo.lang }
  const league = opts.league || 'Standard'
  const { presets, active } = createPresets(parsed.item, {
    league,
    realm: opts.realm,
    clientLanguage: langInfo.lang,
    searchStatRange: opts.searchStatRange ?? 10,
    currency: null,
    collapseListings: 'api',
    activateStockFilter: false,
    merchantOnly: false
  })
  session = { item: parsed.item, realm: opts.realm, league, lang: langInfo.lang, presets, active }
  return {
    ok: true,
    language: langInfo.lang,
    upstream: UPSTREAM,
    item: itemJson(parsed.item),
    active,
    presets: presets.map(presetJson)
  }
}

export interface StatEdit {
  index: number
  child?: number
  disabled?: boolean
  min?: number | null
  max?: number | null
}

export interface FilterEdit {
  itemLevel?: { disabled?: boolean, value?: number }
  gemLevel?: { disabled?: boolean, value?: number }
  quality?: { disabled?: boolean, value?: number }
  linkedSockets?: { disabled?: boolean }
  online?: boolean
}

function applyEdits (preset: FilterPreset, stats: StatEdit[], filters: FilterEdit): void {
  for (const edit of stats) {
    const target = preset.stats[edit.index]
    if (!target) continue
    const stat = target.group ? (edit.child === undefined ? target.meta : target.stats[edit.child]) : target
    if (!stat) continue
    if (edit.disabled !== undefined) stat.disabled = edit.disabled
    if (stat.roll) {
      if (edit.min !== undefined) stat.roll.min = edit.min === null ? '' : edit.min
      if (edit.max !== undefined) stat.roll.max = edit.max === null ? '' : edit.max
    }
  }
  const f = preset.filters
  for (const key of ['itemLevel', 'gemLevel', 'quality'] as const) {
    const edit = filters[key]
    const current = f[key]
    if (edit && current) {
      if (edit.disabled !== undefined) current.disabled = edit.disabled
      if (edit.value !== undefined) current.value = edit.value
    }
  }
  if (filters.linkedSockets && f.linkedSockets && filters.linkedSockets.disabled !== undefined) {
    f.linkedSockets.disabled = filters.linkedSockets.disabled
  }
  if (filters.online !== undefined) f.trade.offline = !filters.online
}

/** Build (and optionally send) the upstream trade request for the edited preset. */
export async function search (presetId: string, stats: StatEdit[], filters: FilterEdit, send: boolean) {
  if (!session) return { ok: false, error: '尚未解析物品' }
  if (!http) return { ok: false, error: '網路尚未設定' }
  await ensureData(session.lang)
  const preset = session.presets.find(p => p.id === presetId) ?? session.presets[0]
  applyEdits(preset, stats, filters)
  const api = apiToSatisfySearch(session.item, preset)
  const ctx = { http, realm: session.realm, latencySeconds: 0, accountName: '' }
  if (api === 'bulk') {
    const webUrl = webExchangeUrl(session.realm, session.league)
    if (!send) return { ok: true, api, webUrl }
    const { have, results } = await bulkPrices(ctx, session.item, preset.filters)
    return { ok: true, api, webUrl, have, bulk: results }
  }
  const request = createTradeRequest(preset)
  if (!send) return { ok: true, api, request, webUrl: webSearchUrl(session.realm, session.league, request) }
  const { search: found, results } = await searchPrices(ctx, preset)
  return {
    ok: true,
    api,
    request,
    total: found.total,
    inexact: found.inexact ?? false,
    searchId: found.id,
    webUrl: webSearchUrl(session.realm, session.league, request, found.id),
    results: results.map(r => ({
      amount: r.priceAmount,
      currency: r.priceCurrency,
      ign: r.ign,
      account: r.accountName,
      status: r.accountStatus,
      relative: r.relativeDate,
      itemLevel: r.itemLevel,
      quality: r.quality,
      level: r.level,
      corrupted: r.corrupted ?? false,
      hasNote: r.hasNote
    }))
  }
}

/** Load the item/stat data in the background without touching the current item session. */
export async function warm (lang: Language = 'cmn-Hant') {
  await ensureData(lang)
  return { ok: true }
}

/**
 * 「幫我找」: send a trade search built by the Java side (pseudo stats, category, name/type) through
 * the upstream trade client (rate limits, 台服 unknown-id filtering, cache) and return the search id,
 * so the floating trade page can open /trade/search/{league}/{id}.
 */
export async function tradeSearch (realm: Realm, league: string, body: unknown) {
  if (!http) return { ok: false, error: '網路尚未設定' }
  const ctx = { http, realm, latencySeconds: 0, accountName: '' }
  const found = await requestTradeResultList(ctx as Parameters<typeof requestTradeResultList>[0],
    body as Parameters<typeof requestTradeResultList>[1], league)
  return { ok: true, id: found.id, total: found.total, inexact: found.inexact ?? false }
}

/**
 * 截圖查價：送出 Java 組好的查詢（同 tradeSearch），再用上游 requestResults 抓最便宜的前 max 筆掛單
 * （上游的限速與快取照用）。每筆回傳價格、通貨、上架時間、賣家狀態，以及和查詢詞綴同代碼的那幾行（關鍵數值）。
 */
/** explicit.stat_1|2 → stat_1（前綴類別與選項不管，同一個屬性就算） */
const statKey = (id: string) => id.replace(/\|.*$/, '').replace(/^[^.]*\./, '')

export async function tradeListings (realm: Realm, league: string, body: unknown, max = 10) {
  if (!http) return { ok: false, error: '網路尚未設定' }
  const ctx = { http, realm, latencySeconds: 0, accountName: '' } as Parameters<typeof requestTradeResultList>[0]
  const found = await requestTradeResultList(ctx, body as Parameters<typeof requestTradeResultList>[1], league)
  const wanted = new Set<string>()
  const groups = ((body as { query?: { stats?: Array<{ filters?: Array<{ id?: string }> }> } })?.query?.stats) ?? []
  for (const g of groups) for (const f of g.filters ?? []) if (f.id) wanted.add(statKey(f.id))
  const ids = (found.result ?? []).slice(0, Math.max(1, Math.min(20, max)))
  const results = []
  for (let i = 0; i < ids.length; i += 10) results.push(...await requestResults(ctx, found.id, ids.slice(i, i + 10)))
  return {
    ok: true,
    id: found.id,
    total: found.total,
    inexact: found.inexact ?? false,
    results: results.map(r => {
      const d = r.displayItem
      const lines = [...(d?.enchantMods ?? []), ...(d?.implicitMods ?? []), ...(d?.fracturedMods ?? []),
        ...(d?.explicitMods ?? []), ...(d?.craftedMods ?? [])]
      const keys = lines.filter(l => l.tradeId && wanted.has(statKey(l.tradeId))).map(l => l.text)
      return {
        amount: r.priceAmount,
        currency: r.priceCurrency,
        relative: r.relativeDate,
        status: r.accountStatus,
        ign: r.ign,
        itemLevel: r.itemLevel,
        quality: r.quality,
        level: r.level,
        corrupted: r.corrupted ?? false,
        stack: r.stackSize,
        name: (d?.title ?? []).join(' '),
        keys
      }
    })
  }
}

export async function leagues (realm: Realm, current?: string) {
  if (!http) return { ok: false, error: '網路尚未設定' }
  const list = await fetchLeagues(http, realm)
  return { ok: true, leagues: list.map(l => l.id), picked: pickLeague(list, current) }
}

// ---- poe.ninja reference price (upstream core/src/ninja parsers + lookup; one category per request) ----

interface NinjaTable { at: number, prices: Record<string, NinjaSnapshotEntry>, divineRate?: number }
const ninjaTables = new Map<string, NinjaTable>()
const ninjaPending = new Map<string, Promise<NinjaTable>>()
let intlLeague: { at: number, id: string } | undefined

const EXCHANGE_TYPES = ['Currency', 'Fragment', 'Essence', 'Fossil', 'Oil', 'Resonator', 'DeliriumOrb',
  'Omen', 'Tattoo', 'Runegraft', 'Thread']
const UNIQUE_TYPES = ['UniqueWeapon', 'UniqueArmour', 'UniqueAccessory', 'UniqueJewel', 'UniqueFlask', 'UniqueMap']

function uniqueTypeFor (category: string | undefined): string {
  switch (category) {
    case 'Flask': return 'UniqueFlask'
    case 'Jewel': case 'Abyss Jewel': case 'Cluster Jewel': return 'UniqueJewel'
    case 'Amulet': case 'Ring': case 'Belt': case 'Trinket': return 'UniqueAccessory'
    case 'Map': return 'UniqueMap'
    case 'Helmet': case 'Body Armour': case 'Gloves': case 'Boots': case 'Shield': case 'Quiver': return 'UniqueArmour'
    default: return 'UniqueWeapon'
  }
}

async function ninjaTable (league: string, type: string): Promise<NinjaTable> {
  const key = league + '|' + type
  const cached = ninjaTables.get(key)
  if (cached && Date.now() - cached.at < NINJA_CACHE_TTL_MS) return cached
  const running = ninjaPending.get(key)
  if (running) return await running
  const job = (async () => {
    if (!rawHttp) throw new Error('網路尚未設定')
    const exchange = type === 'DivinationCard' || EXCHANGE_TYPES.includes(type)
    const url = exchange ? ninjaExchangeUrl('poe1', league, type) : ninjaItemOverviewUrl('poe1', league, type)
    const res = await rawHttp(url, { headers: { Accept: 'application/json' }, timeoutMs: 30000 })
    if (!res.ok) throw new Error('poe.ninja HTTP ' + res.status)
    const doc = JSON.parse(await res.text())
    const parsed = exchange ? parseExchangeOverview(doc, type) : parseItemOverview(doc, type)
    const prices: Record<string, NinjaSnapshotEntry> = {}
    for (const l of parsed.lines) {
      const prev = prices[l.key]
      if (!prev || l.count > prev.n) prices[l.key] = { c: l.chaos, n: l.count, lc: l.lowConfidence, id: l.detailsId, t: l.type }
    }
    const table: NinjaTable = { at: Date.now(), prices, divineRate: parsed.chaosPerDivine }
    ninjaTables.set(key, table)
    return table
  })()
  ninjaPending.set(key, job)
  try { return await job } finally { ninjaPending.delete(key) }
}

/** poe.ninja only covers the international realm: for 台服 use the current international league. */
async function ninjaLeague (realm: Realm, league: string): Promise<string> {
  if (realm !== 'tw') return league
  if (intlLeague && Date.now() - intlLeague.at < 3600_000) return intlLeague.id
  if (!http) throw new Error('網路尚未設定')
  const id = pickLeague(await fetchLeagues(http, 'intl'), undefined) ?? 'Standard'
  intlLeague = { at: Date.now(), id }
  return id
}

/** One-line reference price for the current item (uniques, gems, cards, currency, maps). */
export async function ninja () {
  if (!session) return { ok: false, error: '尚未解析物品' }
  const item = session.item
  const ns = item.info.namespace
  const name = item.info.refName
  let types: string[]
  const query: NinjaQuery = { ns, name }
  if (ns === 'UNIQUE') {
    const first = uniqueTypeFor(item.category)
    types = [first, ...UNIQUE_TYPES.filter(t => t !== first)]
    if (item.uniqueBase?.refName) query.baseType = item.uniqueBase.refName
    if (item.sockets?.linked) query.links = item.sockets.linked
  } else if (ns === 'GEM') {
    types = ['SkillGem']
    query.variant = `${item.gemLevel ?? 1}/${item.quality ?? 0}${item.isCorrupted ? 'c' : ''}`
  } else if (ns === 'DIVINATION_CARD') {
    types = ['DivinationCard']
  } else if (ns === 'ITEM' && item.category === 'Map' && item.mapTier) {
    types = ['Map']
    query.variant = 'T' + item.mapTier
  } else if (ns === 'ITEM' && item.rarity === 'Normal' && (item.stackSize || item.category === 'Currency' || !item.category)) {
    types = EXCHANGE_TYPES
  } else {
    return { ok: false, skip: true }
  }
  const league = await ninjaLeague(session.realm, session.league)
  let divineRate: number | undefined
  for (const type of types) {
    let table: NinjaTable
    try { table = await ninjaTable(league, type) } catch { continue }
    divineRate = divineRate ?? table.divineRate
    const hit = lookupPrice(table, query)
    if (!hit) continue
    if (!divineRate) {
      try { divineRate = (await ninjaTable(league, 'Currency')).divineRate } catch {}
    }
    const shown = autoCurrencyPoe1(hit.entry.c, { divineRate })
    return {
      ok: true,
      league,
      intl: session.realm === 'tw',
      chaos: hit.entry.c,
      amount: shown.min,
      currency: shown.currency,
      count: hit.entry.n,
      lowConfidence: hit.entry.lc,
      url: ninjaDetailsUrl('poe1', league, hit, query)
    }
  }
  return { ok: false, notFound: true, league }
}

/**
 * 倉庫估價: poe.ninja prices for many items at once (the Java side already resolved each name to the
 * core's namespace + English refName). Same tables, cache and league rule as ninja().
 */
export async function ninjaMany (realm: Realm, league: string, list: Array<{ ns: string, name: string }>) {
  const ninjaLg = await ninjaLeague(realm, league)
  let divineRate: number | undefined
  try { divineRate = (await ninjaTable(ninjaLg, 'Currency')).divineRate } catch {}
  const out: Array<{ chaos: number | null, lowConfidence?: boolean }> = []
  for (const item of list) {
    let types: string[]
    if (item.ns === 'UNIQUE') types = UNIQUE_TYPES
    else if (item.ns === 'DIVINATION_CARD') types = ['DivinationCard']
    else if (item.ns === 'ITEM') types = EXCHANGE_TYPES
    else { out.push({ chaos: null }); continue }
    let found: { chaos: number | null, lowConfidence?: boolean } = { chaos: null }
    for (const type of types) {
      let table: NinjaTable
      try { table = await ninjaTable(ninjaLg, type) } catch { continue }
      const hit = lookupPrice(table, { ns: item.ns, name: item.name } as NinjaQuery)
      if (hit) { found = { chaos: hit.entry.c, lowConfidence: hit.entry.lc }; break }
    }
    out.push(found)
  }
  return { ok: true, league: ninjaLg, intl: realm === 'tw', divineRate: divineRate ?? null, prices: out }
}

export function resetSessions (): void {
  resetTradeSessions()
}
