import {
  getQueryParam,
  handleOptions,
  readJsonBody,
  sendJson,
} from "../lib/http.mjs";
import { PlaylistResolveError, resolvePlaylistUrl } from "../lib/resolver.mjs";

export default async function handler(req, res) {
  if (handleOptions(req, res)) return;

  try {
    let url;
    if (req.method === "GET") {
      url = getQueryParam(req, "url");
    } else if (req.method === "POST") {
      const body = await readJsonBody(req);
      url = body?.url;
    } else {
      return sendJson(res, 405, { error: "Method not allowed" });
    }

    const resolved = await resolvePlaylistUrl(url);
    return sendJson(res, 200, {
      playlist: {
        source: resolved.source,
        playlistId: resolved.playlistId,
        playlistUrl: resolved.playlistUrl,
        title: resolved.title,
        thumbnailUrl: resolved.thumbnailUrl,
        trackCount: resolved.trackCount,
        truncated: resolved.truncated,
        sampleTracks: resolved.tracks.slice(0, 5),
      },
    });
  } catch (err) {
    if (err instanceof PlaylistResolveError) {
      return sendJson(res, err.status, { error: err.message });
    }
    console.error("Preview error:", err);
    return sendJson(res, 500, { error: "Failed to inspect playlist URL." });
  }
}
