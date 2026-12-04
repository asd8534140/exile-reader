// Glue between the Android bridge (AppraiserEngine.java) and the bundled ExileAppraiser core.
(function () {
  'use strict'
  const base = location.origin + '/data/poe1/'
  async function get (rel) {
    const response = await fetch(base + rel)
    if (!response.ok) throw new Error('資料檔載入失敗:' + rel + ' (HTTP ' + response.status + ')')
    return response
  }
  // client_strings.js is an ES module whose only statement is `export default {...}`.
  const evalModule = src => new Function(src.replace(/^\s*export\s+default\s+/m, 'return '))()
  const source = {
    text: async rel => (await get(rel)).text(),
    binary: async rel => (await get(rel)).arrayBuffer(),
    module: async rel => evalModule(await (await get(rel)).text())
  }
  const pending = new Map()
  let seq = 0
  function http (url, init) {
    init = init || {}
    return new Promise((resolve, reject) => {
      const id = ++seq
      pending.set(id, { resolve, reject })
      AndroidAppraiser.request(id, url, init.method || 'GET', JSON.stringify(init.headers || {}),
        init.body == null ? null : String(init.body), init.timeoutMs || 30000)
    })
  }
  window.__httpDone = function (id, status, headersJson, body) {
    const p = pending.get(id)
    if (!p) return
    pending.delete(id)
    const h = JSON.parse(headersJson)
    const headers = {
      get: n => (String(n).toLowerCase() in h ? h[String(n).toLowerCase()] : null),
      has: n => String(n).toLowerCase() in h,
      forEach: f => Object.keys(h).forEach(k => f(h[k], k))
    }
    p.resolve({ ok: status >= 200 && status < 300, status, headers, json: async () => JSON.parse(body), text: async () => body })
  }
  window.__httpFail = function (id, message) {
    const p = pending.get(id)
    if (!p) return
    pending.delete(id)
    p.reject(new Error(message))
  }
  ExileCore.configure(source, http)
  window.__call = async function (callId, fn, argsJson) {
    try {
      if (!['appraise', 'search', 'leagues', 'warm', 'ninja', 'tradeSearch', 'ninjaMany', 'tradeListings'].includes(fn)) throw new Error('unknown call ' + fn)
      const out = await ExileCore[fn].apply(null, JSON.parse(argsJson))
      AndroidAppraiser.deliver(callId, JSON.stringify(out === undefined ? null : out), '')
    } catch (e) {
      AndroidAppraiser.deliver(callId, '', String((e && e.message) || e))
    }
  }
  AndroidAppraiser.ready()
})()
