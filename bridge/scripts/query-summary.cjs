const { DatabaseSync } = require("node:sqlite");
const db = new DatabaseSync(process.argv[2], { readOnly: true });
if (process.argv[3]) {
  const r = db
    .prepare(
      "SELECT conversation_id,title,preview,step_count,status,not_fully_idle,killed,last_modified_time FROM conversation_summaries WHERE conversation_id=?"
    )
    .get(process.argv[3]);
  console.log(r ? JSON.stringify(r, null, 2) : "NO ROW");
} else {
  const rows = db
    .prepare(
      "SELECT conversation_id,title,preview,step_count,status,last_modified_time FROM conversation_summaries ORDER BY last_modified_time DESC LIMIT 10"
    )
    .all();
  for (const r of rows) console.log(JSON.stringify(r));
}
