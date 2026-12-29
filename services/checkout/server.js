"use strict";
/**
 * Checkout service (Node.js, zero dependencies — plain http module).
 *
 * Reads Redis connection settings from env vars:
 *   REDIS_HOST (default: redis), REDIS_PORT (default: 6379),
 *   REDIS_PASSWORD (optional, from Kubernetes Secret)
 *
 * It speaks just enough of the Redis RESP protocol over a raw TCP
 * socket to PING the server, so no npm install is needed. If Redis
 * is unreachable the service still starts and reports
 * "redis: disconnected" on /health instead of crashing — the same
 * graceful-degradation pattern you want in production.
 */
const http = require("http");
const net = require("net");

const PORT = parseInt(process.env.PORT || "8080", 10);
const REDIS_HOST = process.env.REDIS_HOST || "redis";
const REDIS_PORT = parseInt(process.env.REDIS_PORT || "6379", 10);
const REDIS_PASSWORD = process.env.REDIS_PASSWORD || "";

let redisStatus = "unknown";

/** Send AUTH (if password set) + PING to Redis, update redisStatus. */
function checkRedis() {
  const socket = net.createConnection({ host: REDIS_HOST, port: REDIS_PORT });
  socket.setTimeout(2000);
  let buffer = "";
  socket.on("connect", () => {
    if (REDIS_PASSWORD) {
      socket.write(`*2\r\n$4\r\nAUTH\r\n$${REDIS_PASSWORD.length}\r\n${REDIS_PASSWORD}\r\n`);
    }
    socket.write("*1\r\n$4\r\nPING\r\n");
  });
  socket.on("data", (chunk) => {
    buffer += chunk.toString();
    if (buffer.includes("+PONG")) {
      redisStatus = "connected";
      socket.end();
    } else if (buffer.includes("-ERR") || buffer.includes("-NOAUTH")) {
      redisStatus = "auth-error";
      socket.end();
    }
  });
  socket.on("timeout", () => { redisStatus = "timeout"; socket.destroy(); });
  socket.on("error", () => { redisStatus = "disconnected"; });
}
checkRedis();
setInterval(checkRedis, 15000).unref();

function sendJson(res, status, body) {
  const payload = JSON.stringify(body);
  res.writeHead(status, {
    "Content-Type": "application/json",
    "Content-Length": Buffer.byteLength(payload),
  });
  res.end(payload);
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url, `http://${req.headers.host || "localhost"}`);

  if (req.method === "GET" && (url.pathname === "/health" || url.pathname === "/api/checkout/health")) {
    return sendJson(res, 200, {
      status: "UP",
      service: "checkout",
      redis: redisStatus,
      redisHost: REDIS_HOST,
    });
  }

  if (req.method === "POST" &&
      (url.pathname === "/checkout" || url.pathname === "/api/checkout")) {
    let body = "";
    req.on("data", (c) => { body += c; });
    req.on("end", () => {
      let parsed = {};
      try { parsed = body ? JSON.parse(body) : {}; } catch (e) { /* ignore */ }
      // In a real system: reserve stock in Redis, create payment intent,
      // then call the orders service. Here we acknowledge the checkout.
      sendJson(res, 201, {
        checkoutId: "chk-" + Date.now(),
        status: "CONFIRMED",
        items: parsed.items || [],
        redis: redisStatus,
      });
    });
    return;
  }

  sendJson(res, 404, { error: "not found", path: url.pathname });
});

server.listen(PORT, () => {
  console.log(`checkout service listening on :${PORT} (redis=${REDIS_HOST}:${REDIS_PORT})`);
});

// Graceful shutdown so Kubernetes rolling updates don't drop requests.
process.on("SIGTERM", () => server.close(() => process.exit(0)));
process.on("SIGINT", () => server.close(() => process.exit(0)));
