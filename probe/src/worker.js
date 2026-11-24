// Exile Reader — 第 0 階段：Steam Overlay 環境驗證頁
// Cloudflare Worker + Durable Object（每個配對碼一個 Room）。
// 不儲存任何帳號資料；貼上的文字只暫存在該配對碼的 Room 裡，配對碼到期即整個刪除。

import probeHtml from "./probe.html";
import viewerHtml from "./viewer.html";

const CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"; // 去掉 0 O 1 I L 這類易混淆字元
const CODE_LEN = 4;
const CODE_TTL_MS = 30 * 60 * 1000; // 配對碼 30 分鐘有效
const MAX_MSG_BYTES = 32 * 1024;

const html = (body) =>
  new Response(body, {
    headers: {
      "content-type": "text/html; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
      "referrer-policy": "no-referrer",
    },
  });

const json = (obj, status = 200) =>
  new Response(JSON.stringify(obj), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });

function normCode(s) {
  if (!s) return null;
  const c = String(s).toUpperCase().replace(/[^0-9A-Z]/g, "");
  if (c.length !== CODE_LEN) return null;
  for (const ch of c) if (!CODE_ALPHABET.includes(ch)) return null;
  return c;
}

function randomCode() {
  const buf = new Uint8Array(CODE_LEN);
  crypto.getRandomValues(buf);
  let s = "";
  for (const b of buf) s += CODE_ALPHABET[b % CODE_ALPHABET.length];
  return s;
}

function roomStub(env, code) {
  return env.ROOM.get(env.ROOM.idFromName(code));
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const p = url.pathname.replace(/\/+$/, "") || "/";

    // 頁面
    if (p === "/" || p === "/o" || p.startsWith("/o/")) return html(probeHtml);
    if (p === "/m" || p.startsWith("/m/")) return html(viewerHtml);

    // 單純的 HTTP 往返測試
    if (p === "/api/ping") {
      return json({
        ok: true,
        t: Date.now(),
        colo: request.cf && request.cf.colo,
        country: request.cf && request.cf.country,
        serverSawUA: request.headers.get("user-agent"),
      });
    }

    // SSE 測試：每 500ms 送一筆，共 3 筆
    if (p === "/api/sse") {
      const { readable, writable } = new TransformStream();
      const w = writable.getWriter();
      const enc = new TextEncoder();
      (async () => {
        for (let i = 1; i <= 3; i++) {
          await w.write(enc.encode(`event: tick\ndata: ${JSON.stringify({ i, t: Date.now() })}\n\n`));
          await new Promise((r) => setTimeout(r, 500));
        }
        await w.close();
      })();
      return new Response(readable, {
        headers: { "content-type": "text/event-stream", "cache-control": "no-store" },
      });
    }

    // 產生新的配對碼
    if (p === "/api/code" && request.method === "POST") {
      for (let attempt = 0; attempt < 5; attempt++) {
        const code = randomCode();
        const r = await roomStub(env, code).fetch("https://room/init", { method: "POST", headers: { "x-code": code } });
        if (r.status === 200) return json(await r.json());
      }
      return json({ error: "code_exhausted" }, 503);
    }

    // WebSocket：/ws/ABCD?role=overlay|phone
    const wsMatch = p.match(/^\/ws\/([^/]+)$/);
    if (wsMatch) {
      const code = normCode(wsMatch[1]);
      if (!code) return json({ error: "bad_code" }, 400);
      if (request.headers.get("upgrade") !== "websocket") return json({ error: "expected_websocket" }, 426);
      return roomStub(env, code).fetch(request);
    }

    // 輪詢備援：WebSocket 不通時手機頁可以改用這個
    const roomMatch = p.match(/^\/api\/room\/([^/]+)$/);
    if (roomMatch) {
      const code = normCode(roomMatch[1]);
      if (!code) return json({ error: "bad_code" }, 400);
      return roomStub(env, code).fetch("https://room/state");
    }

    return new Response("Not found", { status: 404 });
  },
};

export class Room {
  constructor(state) {
    this.state = state;
    this.storage = state.storage;
  }

  async meta() {
    const created = await this.storage.get("created");
    if (!created) return null;
    if (Date.now() - created > CODE_TTL_MS) return null;
    return { created, expiresAt: created + CODE_TTL_MS };
  }

  peers() {
    const count = { overlay: 0, phone: 0 };
    for (const ws of this.state.getWebSockets()) {
      const tags = this.state.getTags(ws);
      if (tags.includes("overlay")) count.overlay++;
      if (tags.includes("phone")) count.phone++;
    }
    return count;
  }

  broadcast(obj, exceptWs) {
    const s = JSON.stringify(obj);
    for (const ws of this.state.getWebSockets()) {
      if (ws === exceptWs) continue;
      try { ws.send(s); } catch (_) {}
    }
  }

  async fetch(request) {
    const url = new URL(request.url);

    if (url.pathname === "/init") {
      if (await this.storage.get("created")) return json({ error: "taken" }, 409);
      const created = Date.now();
      await this.storage.put("created", created);
      await this.storage.setAlarm(created + CODE_TTL_MS);
      return json({ code: request.headers.get("x-code"), created, expiresAt: created + CODE_TTL_MS, ttlMs: CODE_TTL_MS }, 200);
    }

    const meta = await this.meta();

    if (url.pathname === "/state") {
      if (!meta) return json({ error: "expired_or_unknown" }, 404);
      return json({
        ...meta,
        peers: this.peers(),
        report: (await this.storage.get("report")) || null,
        paste: (await this.storage.get("paste")) || null,
      });
    }

    // WebSocket 升級
    if (!meta) return json({ error: "expired_or_unknown" }, 404);
    const role = url.searchParams.get("role") === "phone" ? "phone" : "overlay";
    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.state.acceptWebSocket(server, [role]);
    server.send(
      JSON.stringify({
        type: "hello",
        role,
        ...meta,
        now: Date.now(),
        peers: this.peers(),
        report: (await this.storage.get("report")) || null,
        paste: (await this.storage.get("paste")) || null,
      })
    );
    this.broadcast({ type: "peers", peers: this.peers() }, server);
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(ws, raw) {
    if (typeof raw !== "string" || raw.length > MAX_MSG_BYTES) {
      ws.send(JSON.stringify({ type: "error", error: "message_too_large" }));
      return;
    }
    let msg;
    try { msg = JSON.parse(raw); } catch (_) { return; }
    if (!msg || typeof msg !== "object") return;

    if (msg.type === "ping") {
      ws.send(JSON.stringify({ type: "pong", t: msg.t, serverT: Date.now() }));
      return;
    }
    if (!(await this.meta())) {
      ws.close(4000, "expired");
      return;
    }
    if (msg.type === "report" || msg.type === "paste") {
      const payload = { ...msg.data, receivedAt: Date.now() };
      await this.storage.put(msg.type, payload);
      this.broadcast({ type: msg.type, data: payload }, ws);
      ws.send(JSON.stringify({ type: "ack", of: msg.type, peers: this.peers() }));
    }
  }

  async webSocketClose(ws) {
    try { ws.close(); } catch (_) {}
    this.broadcast({ type: "peers", peers: this.peers() }, ws);
  }

  async webSocketError(ws) {
    this.broadcast({ type: "peers", peers: this.peers() }, ws);
  }

  // 配對碼到期：關閉所有連線並清空資料
  async alarm() {
    for (const ws of this.state.getWebSockets()) {
      try { ws.close(4000, "expired"); } catch (_) {}
    }
    await this.storage.deleteAll();
  }
}
