const { DatabaseSync } = require("node:sqlite");
const db = new DatabaseSync(process.argv[2], { readOnly: true });
const rows = db.prepare("SELECT idx, step_type, status, metadata, step_payload FROM steps ORDER BY idx").all();
const printable = (buf) => {
  const s = Buffer.from(buf).toString("latin1");
  return [...s.matchAll(/[\x20-\x7e]{4,}/g)].map((m) => m[0]);
};
for (const r of rows) {
  console.log(`\n=== step ${r.idx} type=${r.step_type} status=${r.status} ===`);
  if (r.metadata) console.log("metadata:", printable(r.metadata).join(" | ").slice(0, 1200));
  if (r.step_payload) console.log("payload:", printable(r.step_payload).join(" | ").slice(0, 3000));
}
const meta = db.prepare("SELECT id, data FROM trajectory_metadata_blob").all();
for (const m of meta) console.log(`\n=== meta ${m.id} ===\n`, printable(m.data).join(" | ").slice(0, 1500));
