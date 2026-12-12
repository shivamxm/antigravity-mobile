import dgram from "node:dgram";
import { createHash } from "node:crypto";

export const DISCOVERY_REQUEST = "AGY_DISCOVER";

export function tokenHintFor(token) {
  if (!token) return "";
  return createHash("sha256").update(String(token)).digest("hex").slice(0, 8);
}

function isDiscoveryPacket(msg) {
  const text = Buffer.from(msg || "").toString("utf8").trim();
  if (!text) return false;
  if (text === DISCOVERY_REQUEST) return true;
  if (text.startsWith("{")) {
    try {
      const parsed = JSON.parse(text);
      return parsed?.type === DISCOVERY_REQUEST || parsed?.service === "antigravity-remote";
    } catch {
      return false;
    }
  }
  return false;
}

export async function startDiscoveryResponder({
  port,
  discoveryPort = port + 1,
  getUrls,
  token = "",
  logger = () => {},
}) {
  const socket = dgram.createSocket({ type: "udp4", reuseAddr: true });
  const tokenHint = tokenHintFor(token);

  socket.on("error", (err) => {
    logger(new Error(`UDP discovery error: ${err.message}`));
  });

  socket.on("message", (msg, rinfo) => {
    if (!isDiscoveryPacket(msg)) return;
    const urls = Array.isArray(getUrls?.()) ? getUrls() : [];
    const payload = Buffer.from(
      JSON.stringify({
        service: "antigravity-remote",
        port,
        urls,
        primaryUrl: urls[0] || `http://127.0.0.1:${port}`,
        tokenHint,
      })
    );
    socket.send(payload, rinfo.port, rinfo.address, () => {});
  });

  await new Promise((resolve, reject) => {
    const onError = (err) => {
      socket.removeListener("listening", onListening);
      reject(err);
    };
    const onListening = () => {
      socket.removeListener("error", onError);
      resolve();
    };
    socket.once("error", onError);
    socket.once("listening", onListening);
    socket.bind(discoveryPort, "0.0.0.0");
  });

  const addr = socket.address();
  return {
    port: addr.port,
    close: () =>
      new Promise((resolve) => {
        try {
          socket.close(() => resolve());
        } catch {
          resolve();
        }
      }),
  };
}
