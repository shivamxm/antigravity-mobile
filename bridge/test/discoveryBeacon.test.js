import test from "node:test";
import assert from "node:assert/strict";
import dgram from "node:dgram";
import { DISCOVERY_REQUEST, startDiscoveryResponder, tokenHintFor } from "../src/discoveryBeacon.js";

test("discoveryBeacon replies to AGY_DISCOVER with LAN urls and non-secret tokenHint", async () => {
  const secretToken = "super-secret-bearer-token-value";
  const responder = await startDiscoveryResponder({
    port: 8787,
    discoveryPort: 0,
    getUrls: () => ["http://192.168.1.50:8787"],
    token: secretToken,
  });

  try {
    const reply = await new Promise((resolve, reject) => {
      const client = dgram.createSocket("udp4");
      const timer = setTimeout(() => {
        client.close();
        reject(new Error("timed out waiting for UDP discovery reply"));
      }, 2000);
      client.on("message", (msg) => {
        clearTimeout(timer);
        client.close();
        resolve(JSON.parse(msg.toString("utf8")));
      });
      client.send(Buffer.from(DISCOVERY_REQUEST), responder.port, "127.0.0.1");
    });

    assert.equal(reply.service, "antigravity-remote");
    assert.equal(reply.port, 8787);
    assert.deepEqual(reply.urls, ["http://192.168.1.50:8787"]);
    assert.equal(reply.primaryUrl, "http://192.168.1.50:8787");
    assert.equal(reply.tokenHint, tokenHintFor(secretToken));
    assert.ok(!JSON.stringify(reply).includes(secretToken));
  } finally {
    await responder.close();
  }
});
