import {
  getHeader,
  getQueryParam,
  handleOptions,
  readJsonBody,
  sendJson,
} from "../../../../lib/http.mjs";
import { PlaylistResolveError, resolvePlaylistUrl } from "../../../../lib/resolver.mjs";
import { addSubmission } from "../../../../lib/store.mjs";

export default async function handler(req, res) {
  if (handleOptions(req, res)) return;
  if (req.method !== "POST") {
    return sendJson(res, 405, { error: "Method not allowed" });
  }

  const code = getQueryParam(req, "code");
  if (!code) {
    return sendJson(res, 400, { error: "Missing blend code." });
  }

  try {
    const body = await readJsonBody(req);
    const contributorName = String(body?.contributorName || "").trim();
    const playlistUrl = String(body?.playlistUrl || "").trim();
    const clientId = body?.clientId || getHeader(req, "x-client-id") || null;

    if (!contributorName) {
      return sendJson(res, 400, { error: "Please enter your name." });
    }

    const playlist = await resolvePlaylistUrl(playlistUrl);
    const result = await addSubmission(code, { contributorName, playlist, clientId });

    if (result.error === "not_found") {
      return sendJson(res, 404, { error: "Blend room not found." });
    }
    if (result.error === "locked") {
      return sendJson(res, 403, { error: "This blend is locked and not accepting new playlists." });
    }
    if (result.error === "already_submitted") {
      return sendJson(res, 409, {
        error: "You already added a playlist to this blend. Use Change Playlist to swap it.",
        code: "already_submitted",
        existingSubmissionId: result.existingSubmissionId || null,
      });
    }
    if (result.error === "duplicate") {
      return sendJson(res, 409, { error: "That playlist has already been added to this blend." });
    }
    if (result.error === "invalid_contributor") {
      return sendJson(res, 400, { error: "Please enter a valid name." });
    }

    return sendJson(res, 201, {
      submission: result.submission,
      editToken: result.editToken,
    });
  } catch (err) {
    if (err instanceof PlaylistResolveError) {
      return sendJson(res, err.status, { error: err.message });
    }
    console.error("Add submission error:", err);
    return sendJson(res, 500, { error: err.message || "Failed to add playlist." });
  }
}
