import { handleOptions, sendJson } from "../lib/http.mjs";

export default function handler(req, res) {
  if (handleOptions(req, res)) return;
  if (req.method !== "GET") {
    return sendJson(res, 405, { error: "Method not allowed" });
  }
  return sendJson(res, 200, {
    ok: true,
    storage: process.env.SUPABASE_URL ? "supabase" : "local-json",
  });
}
