import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, mkdir, writeFile, symlink, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { listArtifacts, readArtifact, readArtifactBytes } from "../src/artifacts.js";

test("lists artifacts recursively and reads one", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-art-"));
  try {
    await mkdir(join(dir, "c1", "sub"), { recursive: true });
    await writeFile(join(dir, "c1", "plan.md"), "# plan");
    await writeFile(join(dir, "c1", "sub", "walkthrough.md"), "# walk");

    const artifacts = await listArtifacts(dir, "c1");
    assert.deepEqual(
      artifacts.map((artifact) => artifact.name),
      ["plan.md", "sub/walkthrough.md"]
    );

    const file = await readArtifact(dir, "c1", "plan.md");
    assert.equal(file.text, "# plan");
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("rejects traversal outside the conversation directory", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-art-"));
  try {
    await mkdir(join(dir, "c1"), { recursive: true });
    await writeFile(join(dir, "secret.md"), "nope");
    await assert.rejects(
      () => readArtifact(dir, "c1", "../secret.md"),
      /escapes conversation directory/
    );
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("rejects symlink or junction escape outside conversation directory", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-art-"));
  try {
    await mkdir(join(dir, "c1"), { recursive: true });
    await mkdir(join(dir, "outside"), { recursive: true });
    await writeFile(join(dir, "outside", "secret.md"), "nope");
    await symlink(join(dir, "outside"), join(dir, "c1", "link"), "junction");
    await assert.rejects(
      () => readArtifact(dir, "c1", "link/secret.md"),
      /escapes conversation directory/
    );
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("skips internal dot directories like .system_generated and .user_uploaded", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-art-dot-"));
  try {
    await mkdir(join(dir, "c1", ".system_generated", "logs", "chunks"), { recursive: true });
    await mkdir(join(dir, "c1", ".user_uploaded"), { recursive: true });
    await mkdir(join(dir, "c1", "scratch"), { recursive: true });
    await writeFile(join(dir, "c1", ".system_generated", "logs", "chunks", "chunk_1.jsonl"), "{}");
    await writeFile(join(dir, "c1", ".user_uploaded", "photo.jpg"), "x");
    await writeFile(join(dir, "c1", "plan.md"), "# plan");
    await writeFile(join(dir, "c1", "scratch", "notes.txt"), "ok");

    const artifacts = await listArtifacts(dir, "c1");
    assert.deepEqual(
      artifacts.map((a) => a.name),
      ["plan.md", "scratch/notes.txt"]
    );

    const binary = await readArtifactBytes(dir, "c1", ".user_uploaded/photo.jpg");
    assert.equal(binary.mimeType, "image/jpeg");
    assert.equal(binary.bytes.toString("utf8"), "x");
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});
