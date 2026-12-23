import { getOrigin, handleOptions, readJsonBody, sendJson } from "../../lib/http.mjs";
import { createRoom } from "../../lib/store.mjs";

export default async function handler(req, res) {
  if (handleOptions(req, res)) return;
  if (req.method !== "POST") {
    return sendJson(res, 405, { error: "Method not allowed" });
  }

  try {
    const body = await readJsonBody(req);
    const name = String(body?.name || "").trim();
    const hostName = String(body?.hostName || "Host").trim();
    const hostAvatar =
      body && Object.prototype.hasOwnProperty.call(body, "hostAvatar")
        ? body.hostAvatar
        : undefined;

    if (!name) {
      return sendJson(res, 400, { error: "Blend name is required." });
    }

    const room = await createRoom({ name, hostName, hostAvatar });
    const origin = getOrigin(req);
    return sendJson(res, 201, {
      ...room,
      shareUrl: `${origin}/b/${room.code}`,
    });
  } catch (err) {
    console.error("Create room error:", err);
    return sendJson(res, 500, { error: err.message || "Failed to create blend room." });
  }
}
