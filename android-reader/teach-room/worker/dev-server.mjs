// 本機開發／端到端測試：用 node:sqlite 模擬 D1，把 Worker 的 fetch 包成 HTTP 伺服器（不是正式部署）。
import http from "node:http";
import worker from "./worker.js";
import { makeD1 } from "./d1-shim.mjs";
const env = { DB: makeD1(), ROOM_TOKEN: process.env.ROOM_TOKEN, ADMIN_TOKEN: process.env.ADMIN_TOKEN, RATE_PER_MIN: "100000", MOCK_KNOWLEDGE: process.env.MOCK_KNOWLEDGE };
http.createServer(async (req, res) => {
  const chunks = []; for await (const c of req) chunks.push(c);
  const r = await worker.fetch(new Request("http://127.0.0.1" + req.url, { method: req.method, headers: req.headers, body: ["GET", "HEAD"].includes(req.method) ? undefined : Buffer.concat(chunks) }), env);
  res.writeHead(r.status, Object.fromEntries(r.headers)); res.end(Buffer.from(await r.arrayBuffer()));
}).listen(parseInt(process.env.PORT || "8788"), "127.0.0.1", () => console.log("ready"));
