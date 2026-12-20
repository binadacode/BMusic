import fs from "node:fs/promises";
import http from "node:http";
import path from "node:path";
import { fileURLToPath } from "node:url";

import healthHandler from "./api/health.mjs";
import previewHandler from "./api/preview.mjs";
import blendsIndexHandler from "./api/blends/index.mjs";
import blendCodeHandler from "./api/blends/[code]/index.mjs";
import liveHandler from "./api/blends/[code]/live.mjs";
import submissionsIndexHandler from "./api/blends/[code]/submissions/index.mjs";
import submissionIdHandler from "./api/blends/[code]/submissions/[id].mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PUBLIC_DIR = path.join(__dirname, "public");

const MIME_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".ico": "image/x-icon",
};

async function serveStatic(res, filePath) {
  try {
    const content = await fs.readFile(filePath);
    const ext = path.extname(filePath).toLowerCase();
    res.statusCode = 200;
    res.setHeader("Content-Type", MIME_TYPES[ext] || "application/octet-stream");
    res.end(content);
    return true;
  } catch {
    return false;
  }
}

export function createServer() {
  return http.createServer(async (req, res) => {
    const parsedUrl = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
    const pathname = parsedUrl.pathname.replace(/\/+$/, "") || "/";

    // Attach parsed query params like Vercel runtime does
    req.query = Object.fromEntries(parsedUrl.searchParams.entries());

    if (pathname === "/api/health") {
      return healthHandler(req, res);
    }
    if (pathname === "/api/preview") {
      return previewHandler(req, res);
    }
    if (pathname === "/api/blends") {
      return blendsIndexHandler(req, res);
    }

    const blendMatch = pathname.match(/^\/api\/blends\/([^/]+)$/);
    if (blendMatch) {
      req.query.code = decodeURIComponent(blendMatch[1]);
      return blendCodeHandler(req, res);
    }

    const liveMatch = pathname.match(/^\/api\/blends\/([^/]+)\/live$/);
    if (liveMatch) {
      req.query.code = decodeURIComponent(liveMatch[1]);
      return liveHandler(req, res);
    }

    const subsMatch = pathname.match(/^\/api\/blends\/([^/]+)\/submissions$/);
    if (subsMatch) {
      req.query.code = decodeURIComponent(subsMatch[1]);
      return submissionsIndexHandler(req, res);
    }

    const subIdMatch = pathname.match(/^\/api\/blends\/([^/]+)\/submissions\/([^/]+)$/);
    if (subIdMatch) {
      req.query.code = decodeURIComponent(subIdMatch[1]);
      req.query.id = decodeURIComponent(subIdMatch[2]);
      return submissionIdHandler(req, res);
    }

    // SPA rewrite for /b/<code>
    if (pathname === "/" || /^\/b\/[^/]+$/.test(pathname)) {
      const ok = await serveStatic(res, path.join(PUBLIC_DIR, "index.html"));
      if (ok) return;
    }

    // Static assets under public/
    const safePath = path.normalize(pathname).replace(/^(\.\.[/\\])+/, "");
    const assetPath = path.join(PUBLIC_DIR, safePath);
    if (assetPath.startsWith(PUBLIC_DIR)) {
      const ok = await serveStatic(res, assetPath);
      if (ok) return;
    }

    res.statusCode = 404;
    res.setHeader("Content-Type", "text/plain; charset=utf-8");
    res.end("Not Found");
  });
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const port = Number(process.env.PORT || 3000);
  const server = createServer();
  server.listen(port, "0.0.0.0", () => {
    console.log(
      `ViMusic Blend server listening on http://localhost:${port} (storage: ${
        process.env.SUPABASE_URL ? "supabase" : "local-json"
      })`
    );
  });
}
