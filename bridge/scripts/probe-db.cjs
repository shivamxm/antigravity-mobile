const { DatabaseSync } = require("node:sqlite");

const file = process.argv[2];
const db = new DatabaseSync(file, { readOnly: true });
const q = (s, ...a) => db.prepare(s).all(...a);

const tables = q("SELECT name, type FROM sqlite_master WHERE type IN ('table','view') ORDER BY name");
for (const { name, type } of tables) {
  const safe = '"' + name.replace(/"/g, '""') + '"';
  let rows = -1;
  try { rows = q(`SELECT COUNT(*) c FROM ${safe}`)[0].c; } catch {}
  let cols = [];
  try { cols = q(`PRAGMA table_info(${safe})`); } catch {}
  console.log(`\n${type.toUpperCase()} ${name} rows=${rows}`);
  console.log("  cols: " + cols.map((c) => `${c.name}:${c.type}`).join(", "));
  const texts = cols.filter((c) => /CHAR|CLOB|TEXT|JSON/i.test(c.type || "") || /text|content|prompt|response|message|title|status|state/i.test(c.name));
  for (const c of texts.slice(0, 4)) {
    const cq = '"' + c.name.replace(/"/g, '""') + '"';
    try {
      const hits = q(`SELECT ${cq} v FROM ${safe} WHERE ${cq} LIKE '%pong%' OR ${cq} LIKE '%two%' LIMIT 2`);
      for (const h of hits) console.log(`  MATCH ${c.name}: ${String(h.v).slice(0, 200).replace(/\n/g, " ")}`);
    } catch {}
  }
}

for (const { name } of tables) {
  const safe = '"' + name.replace(/"/g, '""') + '"';
  let sample;
  try { sample = q(`SELECT * FROM ${safe} LIMIT 1`)[0]; } catch { continue; }
  if (!sample) continue;
  const out = {};
  for (const [k, v] of Object.entries(sample)) {
    out[k] = v instanceof Uint8Array ? `<blob ${v.length}b>` : typeof v === "string" ? v.slice(0, 120) : v;
  }
  console.log(`\nSAMPLE ${name}: ${JSON.stringify(out)}`);
}
