import {
  getHeader,
  getQueryParam,
  handleOptions,
  readJsonBody,
  sendJson,
} from "../../../../lib/http.mjs";
import { PlaylistResolveError, resolvePlaylistUrl } from "../../../../lib/resolver.mjs";
import { deleteSubmission, replaceSubmission } from "../../../../lib/store.mjs";

export default async function handler(req, res) {
  if (handleOptions(req, res)) return;

  const code = getQueryParam(req, "code");
  const id = getQueryParam(req, "id");
  if (!code || !id) {
    return sendJson(res, 400, { error: "Missing blend code or submission id." });
  }

  try {
    if (req.method === "PUT") {
      const body = await readJsonBody(req);
      const contributorName = String(body?.contributorName || "").trim();
      const playlistUrl = String(body?.playlistUrl || "").trim();
      const clientId = body?.clientId || getHeader(req, "x-client-id") || null;

      if (!contributorName) {
        return sendJson(res, 400, { error: "Please enter your name." });
      }

      const playlist = await resolvePlaylistUrl(playlistUrl);
      const result = await replaceSubmission(code, id, {
        contributorName,
        playlist,
        hostSecret: getHeader(req, "x-host-secret"),
        editToken: getHeader(req, "x-edit-token"),
        clientId,
      });

      if (result.error === "not_found") {
        return sendJson(res, 404, { error: "Blend room not found." });
      }
      if (result.error === "submission_not_found") {
        return sendJson(res, 404, { error: "Submission not found." });
      }
      if (result.error === "locked") {
        return sendJson(res, 403, { error: "This blend is locked and playlists cannot be changed." });
      }
      if (result.error === "forbidden") {
        return sendJson(res, 403, { error: "Not authorized to change this playlist." });
      }
      if (result.error === "duplicate") {
        return sendJson(res, 409, { error: "That playlist is already in this blend." });
      }
      if (result.error === "invalid_contributor") {
        return sendJson(res, 400, { error: "Please enter a valid name." });
      }

      return sendJson(res, 200, {
        submission: result.submission,
        editToken: result.editToken,
      });
    }

    if (req.method === "DELETE") {
      const result = await deleteSubmission(code, id, {
        hostSecret: getHeader(req, "x-host-secret"),
        editToken: getHeader(req, "x-edit-token"),
      });

      if (result.error === "not_found") {
        return sendJson(res, 404, { error: "Blend room not found." });
      }
      if (result.error === "submission_not_found") {
        return sendJson(res, 404, { error: "Submission not found." });
      }
      if (result.error === "forbidden") {
        return sendJson(res, 403, { error: "Not authorized to remove this playlist." });
      }

      return sendJson(res, 200, { deleted: true });
    }

    return sendJson(res, 405, { error: "Method not allowed" });
  } catch (err) {
    if (err instanceof PlaylistResolveError) {
      return sendJson(res, err.status, { error: err.message });
    }
    console.error("Submission item error:", err);
    return sendJson(res, 500, { error: err.message || "Failed to update submission." });
  }
}
