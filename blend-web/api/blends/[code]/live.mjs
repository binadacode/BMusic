import {
  getHeader,
  getQueryParam,
  handleOptions,
  readJsonBody,
  sendJson,
} from "../../../lib/http.mjs";
import {
  getLiveState,
  setRoomVote,
  updateHostPlayback,
  upsertRoomMember,
} from "../../../lib/store.mjs";

export default async function handler(req, res) {
  if (handleOptions(req, res)) return;

  const code = getQueryParam(req, "code");
  if (!code) {
    return sendJson(res, 400, { error: "Missing blend code." });
  }

  try {
    if (req.method === "GET") {
      const trackKey = getQueryParam(req, "trackKey");
      const live = await getLiveState(code, { trackKey });
      if (!live) {
        return sendJson(res, 404, { error: "Blend room not found." });
      }
      res.setHeader("Cache-Control", "no-store");
      return sendJson(res, 200, live);
    }

    if (req.method === "POST") {
      const body = (await readJsonBody(req)) || {};
      const action = String(body.action || "").trim().toLowerCase();

      if (action === "presence" || action === "avatar") {
        const hostSecret = getHeader(req, "x-host-secret");
        const result = await upsertRoomMember(code, {
          clientId: body.clientId,
          displayName: body.displayName,
          avatar: body.avatar,
          hostSecret,
        });
        if (result.error === "not_found") {
          return sendJson(res, 404, { error: "Blend room not found." });
        }
        if (result.error === "invalid_client_id") {
          return sendJson(res, 400, { error: "Valid clientId is required." });
        }
        if (result.error === "forbidden") {
          return sendJson(res, 403, { error: "Only the blend host can update the host avatar." });
        }
        return sendJson(res, 200, result.live);
      }

      if (action === "vote") {
        const result = await setRoomVote(code, {
          clientId: body.clientId,
          displayName: body.displayName,
          avatar: body.avatar,
          trackKey: body.trackKey,
          vote: body.vote,
        });
        if (result.error === "not_found") {
          return sendJson(res, 404, { error: "Blend room not found." });
        }
        if (result.error === "invalid_client_id") {
          return sendJson(res, 400, { error: "Valid clientId is required." });
        }
        if (result.error === "missing_track_key") {
          return sendJson(res, 400, { error: "trackKey is required to vote." });
        }
        return sendJson(res, 200, result.live);
      }

      if (action === "playback") {
        const hostSecret = getHeader(req, "x-host-secret");
        const hasHostAvatar = Object.prototype.hasOwnProperty.call(body, "hostAvatar");
        const result = await updateHostPlayback(
          code,
          hostSecret,
          body.nowPlaying ?? null,
          {
            hostName: body.hostName,
            hostAvatar: hasHostAvatar ? body.hostAvatar : undefined,
          }
        );
        if (result.error === "not_found") {
          return sendJson(res, 404, { error: "Blend room not found." });
        }
        if (result.error === "forbidden") {
          return sendJson(res, 403, { error: "Only the blend host can publish live playback." });
        }
        return sendJson(res, 200, result.live);
      }

      return sendJson(res, 400, {
        error: "Unsupported live action. Use 'presence', 'avatar', 'vote', or 'playback'.",
      });
    }

    return sendJson(res, 405, { error: "Method not allowed" });
  } catch (err) {
    console.error("Live room error:", err);
    return sendJson(res, 500, { error: err.message || "Internal server error." });
  }
}
