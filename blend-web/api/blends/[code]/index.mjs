import {
  getHeader,
  getOrigin,
  getQueryParam,
  handleOptions,
  readJsonBody,
  sendJson,
} from "../../../lib/http.mjs";
import { resolveSpotifyPlaylist } from "../../../lib/resolver.mjs";
import {
  getRoomPublic,
  updateRoom,
  updateSubmissionTracks,
} from "../../../lib/store.mjs";

export default async function handler(req, res) {
  if (handleOptions(req, res)) return;

  const code = getQueryParam(req, "code");
  if (!code) {
    return sendJson(res, 400, { error: "Missing blend code." });
  }

  try {
    if (req.method === "GET") {
      const clientId = getHeader(req, "x-client-id");
      const room = await getRoomPublic(code, { clientId });
      if (!room) {
        return sendJson(res, 404, { error: "Blend room not found." });
      }

      const shouldRefresh = getQueryParam(req, "refresh") === "1";
      if (shouldRefresh && room.submissions.length > 0) {
        const refreshed = await Promise.all(
          room.submissions.map(async (sub) => {
            if (sub.source !== "spotify") return sub;
            try {
              const fresh = await resolveSpotifyPlaylist(sub.playlistId);
              const updated = await updateSubmissionTracks(sub.id, fresh);
              return updated || { ...sub, ...fresh };
            } catch {
              // Keep previously stored tracks if Spotify transiently fails
              return sub;
            }
          })
        );
        room.submissions = refreshed;
      }

      return sendJson(res, 200, {
        ...room,
        shareUrl: `${getOrigin(req)}/b/${room.code}`,
      });
    }

    if (req.method === "PATCH") {
      const body = await readJsonBody(req);
      const hostSecret = getHeader(req, "x-host-secret");
      const result = await updateRoom(code, hostSecret, body || {});
      if (result.error === "not_found") {
        return sendJson(res, 404, { error: "Blend room not found." });
      }
      if (result.error === "forbidden") {
        return sendJson(res, 403, { error: "Only the blend host can edit this room." });
      }
      return sendJson(res, 200, {
        ...result.room,
        shareUrl: `${getOrigin(req)}/b/${result.room.code}`,
      });
    }

    return sendJson(res, 405, { error: "Method not allowed" });
  } catch (err) {
    console.error("Blend room error:", err);
    return sendJson(res, 500, { error: err.message || "Internal server error." });
  }
}
