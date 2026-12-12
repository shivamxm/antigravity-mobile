import test from "node:test";
import assert from "node:assert/strict";
import { lanUrls } from "../src/config.js";

test("lanUrls prefers Wi-Fi over idle tunnel and virtual adapters", () => {
  const ifaces = {
    utun8: [{ family: "IPv4", internal: false, address: "172.31.197.185" }],
    "vEthernet (WSL)": [{ family: "IPv4", internal: false, address: "172.24.0.1" }],
    "Ethernet 3": [{ family: "IPv4", internal: false, address: "169.254.224.24" }],
    "Wi-Fi": [{ family: "IPv4", internal: false, address: "10.173.212.12" }],
  };

  assert.deepEqual(lanUrls(8787, ifaces), ["http://10.173.212.12:8787"]);
});

test("lanUrls keeps Tailscale after Wi-Fi/Ethernet and falls back if only tunnel exists", () => {
  const withLan = {
    Tailscale: [{ family: "IPv4", internal: false, address: "100.88.1.5" }],
    "Wi-Fi": [{ family: "IPv4", internal: false, address: "192.168.1.44" }],
  };
  assert.deepEqual(lanUrls(8787, withLan), [
    "http://192.168.1.44:8787",
    "http://100.88.1.5:8787",
  ]);

  const tunnelOnly = {
    utun8: [{ family: "IPv4", internal: false, address: "172.31.197.185" }],
  };
  assert.deepEqual(lanUrls(8787, tunnelOnly), ["http://172.31.197.185:8787"]);
});
