export function setCorsHeaders(res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET,POST,PUT,PATCH,DELETE,OPTIONS");
  res.setHeader(
    "Access-Control-Allow-Headers",
    "Content-Type, X-Host-Secret, X-Edit-Token, X-Client-Id"
  );
}

export function sendJson(res, status, data) {
  setCorsHeaders(res);
  res.statusCode = status;
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.end(JSON.stringify(data));
}

export function handleOptions(req, res) {
  if (req.method === "OPTIONS") {
    setCorsHeaders(res);
    res.statusCode = 204;
    res.end();
    return true;
  }
  return false;
}

export async function readJsonBody(req) {
  if (req.body !== undefined && req.body !== null) {
    if (typeof req.body === "string") {
      return req.body.trim() ? JSON.parse(req.body) : {};
    }
    return req.body;
  }

  const chunks = [];
  let total = 0;
  for await (const chunk of req) {
    total += chunk.length;
    if (total > 256 * 1024) {
      throw new Error("Request body too large");
    }
    chunks.push(chunk);
  }
  const raw = Buffer.concat(chunks).toString("utf8").trim();
  if (!raw) return {};
  return JSON.parse(raw);
}

export function getHeader(req, name) {
  const lower = name.toLowerCase();
  const value = req.headers?.[lower];
  return Array.isArray(value) ? value[0] : value;
}

export function getOrigin(req) {
  const proto = getHeader(req, "x-forwarded-proto") || "http";
  const host = getHeader(req, "x-forwarded-host") || getHeader(req, "host") || "localhost:3000";
  return `${proto}://${host}`;
}

export function getQueryParam(req, name) {
  if (req.query && req.query[name] !== undefined) {
    return Array.isArray(req.query[name]) ? req.query[name][0] : req.query[name];
  }
  try {
    const url = new URL(req.url || "/", "http://localhost");
    return url.searchParams.get(name);
  } catch {
    return null;
  }
}
