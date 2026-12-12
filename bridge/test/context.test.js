import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, mkdir, writeFile, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { listContextItems } from "../src/context.js";

test("listContextItems lists folders, files, and built-in actions while skipping node_modules and dotdirs", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-ctx-"));
  try {
    await mkdir(join(dir, "app", "src"), { recursive: true });
    await mkdir(join(dir, "app", "node_modules", "pkg"), { recursive: true });
    await mkdir(join(dir, ".git"), { recursive: true });
    await writeFile(join(dir, "app", "src", "main.js"), "console.log(1);");
    await writeFile(join(dir, "app", "node_modules", "pkg", "index.js"), "");
    await writeFile(join(dir, ".git", "HEAD"), "");

    const res = await listContextItems({ projectsDir: dir });
    assert.ok(res.folders.some((f) => f.path === "app"));
    assert.ok(res.folders.some((f) => f.path === "app/src"));
    assert.ok(!res.folders.some((f) => f.path.includes("node_modules")));
    assert.ok(!res.folders.some((f) => f.path.includes(".git")));
    assert.ok(res.files.some((f) => f.path === "app/src/main.js"));
    assert.ok(!res.files.some((f) => f.path.includes("node_modules")));
    assert.ok(res.actions.some((a) => a.name === "plan"));
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});
