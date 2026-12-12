import { readdir, readFile, realpath, stat } from "node:fs/promises";
import { extname, join, relative, resolve, sep } from "node:path";

const MIME_BY_EXT = {
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".webp": "image/webp",
  ".gif": "image/gif",
  ".svg": "image/svg+xml",
  ".md": "text/markdown; charset=utf-8",
  ".txt": "text/plain; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".html": "text/html; charset=utf-8",
};

export function inferMimeType(name) {
  return MIME_BY_EXT[extname(String(name || "")).toLowerCase()] || "application/octet-stream";
}

async function resolveSafeArtifactFile(brainDir, conversationId, name) {
  const base = resolve(brainDir, conversationId);
  const target = resolve(base, name);
  if (target !== base && !target.startsWith(base + sep)) {
    throw Object.assign(new Error("artifact path escapes conversation directory"), {
      statusCode: 403,
    });
  }
  const info = await stat(target);
  if (!info.isFile()) {
    throw Object.assign(new Error("not a file"), { statusCode: 400 });
  }
  const [realBase, realTarget] = await Promise.all([realpath(base), realpath(target)]);
  if (realTarget !== realBase && !realTarget.startsWith(realBase + sep)) {
    throw Object.assign(new Error("artifact path escapes conversation directory"), {
      statusCode: 403,
    });
  }
  return { info, realTarget };
}

export async function listArtifacts(brainDir, conversationId, { maxFiles = 500 } = {}) {
  const base = join(brainDir, conversationId);
  const files = [];

  async function walk(dir, depth) {
    if (depth > 4 || files.length >= maxFiles) return;
    let entries;
    try {
      entries = await readdir(dir, { withFileTypes: true });
    } catch {
      return;
    }
    for (const entry of entries) {
      if (entry.name.startsWith(".")) continue;
      const path = join(dir, entry.name);
      if (entry.isDirectory()) {
        await walk(path, depth + 1);
      } else if (entry.isFile()) {
        try {
          const info = await stat(path);
          files.push({
            name: relative(base, path).split(sep).join("/"),
            size: info.size,
            modifiedAt: info.mtime.toISOString(),
          });
        } catch {}
      }
    }
  }

  await walk(base, 0);
  return files.sort((a, b) => a.name.localeCompare(b.name));
}

export async function readArtifact(
  brainDir,
  conversationId,
  name,
  { maxBytes = 1024 * 1024 } = {}
) {
  const { info, realTarget } = await resolveSafeArtifactFile(brainDir, conversationId, name);
  if (info.size > maxBytes) {
    return { name, size: info.size, tooLarge: true };
  }
  return { name, size: info.size, text: await readFile(realTarget, "utf8") };
}

export async function readArtifactBytes(
  brainDir,
  conversationId,
  name,
  { maxBytes = 10 * 1024 * 1024 } = {}
) {
  const { info, realTarget } = await resolveSafeArtifactFile(brainDir, conversationId, name);
  if (info.size > maxBytes) {
    throw Object.assign(new Error("media file too large"), { statusCode: 413 });
  }
  return {
    name,
    size: info.size,
    mimeType: inferMimeType(name),
    bytes: await readFile(realTarget),
  };
}
