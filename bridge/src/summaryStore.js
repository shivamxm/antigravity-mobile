import { openSummaries, listTasks, getTask, listSummaryWorkspaces } from "./summaries.js";

export function createSummaryStore({ dbPath, open = openSummaries }) {
  let db = null;

  function handle() {
    if (db) return db;
    try {
      db = open(dbPath);
    } catch {
      db = null;
    }
    return db;
  }

  function reset() {
    try {
      if (db) db.close();
    } catch {}
    db = null;
  }

  return {
    listTasks(limit) {
      const current = handle();
      if (!current) return [];
      try {
        return listTasks(current, limit);
      } catch {
        reset();
        return [];
      }
    },
    getTask(id) {
      const current = handle();
      if (!current) return null;
      try {
        return getTask(current, id);
      } catch {
        reset();
        return null;
      }
    },
    listWorkspaces(limit) {
      const current = handle();
      if (!current) return [];
      try {
        return listSummaryWorkspaces(current, limit);
      } catch {
        reset();
        return [];
      }
    },
    close: reset,
  };
}
