const ALLOWED_HOSTS = new Set([
  "open.spotify.com",
  "play.spotify.com",
  "spotify.link",
  "spoti.fi",
  "music.youtube.com",
  "www.youtube.com",
  "youtube.com",
  "m.youtube.com",
  "youtu.be",
]);

const PRIVATE_YOUTUBE_LISTS = new Set(["LM", "WL", "LL"]);

const BROWSER_UA =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

export class PlaylistResolveError extends Error {
  constructor(message, status = 400) {
    super(message);
    this.name = "PlaylistResolveError";
    this.status = status;
  }
}

function normalizeWhitespace(value) {
  return String(value ?? "")
    .replace(/\u00A0/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function parseSpotifyPlaylistId(input) {
  const trimmed = input.trim();
  const uriMatch = trimmed.match(/^spotify:playlist:([A-Za-z0-9]{10,40})$/i);
  if (uriMatch) return uriMatch[1];

  let url;
  try {
    url = new URL(trimmed);
  } catch {
    return null;
  }

  if (url.hostname === "open.spotify.com" || url.hostname === "play.spotify.com") {
    const match = url.pathname.match(/\/(?:embed\/|intl-[a-z-]+\/)?playlist\/([A-Za-z0-9]{10,40})/i);
    if (match) return match[1];
  }
  return null;
}

function parseYouTubePlaylistId(input) {
  const trimmed = input.trim();
  let url;
  try {
    url = new URL(trimmed);
  } catch {
    return null;
  }

  const host = url.hostname.toLowerCase();
  if (
    host === "music.youtube.com" ||
    host === "www.youtube.com" ||
    host === "youtube.com" ||
    host === "m.youtube.com" ||
    host === "youtu.be"
  ) {
    const list = url.searchParams.get("list");
    if (list && /^[A-Za-z0-9_-]{2,128}$/.test(list)) {
      return list;
    }
  }
  return null;
}

async function resolveShortLink(rawUrl) {
  let url;
  try {
    url = new URL(rawUrl.trim());
  } catch {
    return rawUrl.trim();
  }

  if (!ALLOWED_HOSTS.has(url.hostname.toLowerCase())) {
    throw new PlaylistResolveError(
      "Unsupported link. Paste a Spotify or YouTube Music playlist URL."
    );
  }

  if (url.hostname === "spotify.link" || url.hostname === "spoti.fi") {
    let current = url.toString();
    for (let i = 0; i < 5; i++) {
      const resp = await fetch(current, {
        method: "GET",
        redirect: "manual",
        headers: { "User-Agent": BROWSER_UA },
      });
      const location = resp.headers.get("location");
      if (resp.status >= 300 && resp.status < 400 && location) {
        const nextUrl = new URL(location, current);
        if (!ALLOWED_HOSTS.has(nextUrl.hostname.toLowerCase())) {
          throw new PlaylistResolveError("Short link did not redirect to Spotify.");
        }
        current = nextUrl.toString();
        continue;
      }
      // Some spotify.link pages return an HTML redirect or canonical link
      const body = await resp.text();
      const canonical = body.match(/https:\/\/open\.spotify\.com\/(?:intl-[a-z-]+\/)?playlist\/[A-Za-z0-9]+/i);
      if (canonical) return canonical[0];
      break;
    }
    return current;
  }

  return url.toString();
}

export async function parsePlaylistReference(rawInput) {
  const input = String(rawInput ?? "").trim();
  if (!input) {
    throw new PlaylistResolveError("Please paste a Spotify or YouTube Music playlist link.");
  }

  const expanded = input.startsWith("spotify:") ? input : await resolveShortLink(input);

  const spotifyId = parseSpotifyPlaylistId(expanded);
  if (spotifyId) {
    return {
      source: "spotify",
      playlistId: spotifyId,
      playlistUrl: `https://open.spotify.com/playlist/${spotifyId}`,
    };
  }

  if (/^https?:\/\/(?:open|play)\.spotify\.com\/(?:intl-[a-z-]+\/)?collection\/tracks/i.test(expanded)) {
    throw new PlaylistResolveError(
      "Spotify Liked Songs is private and can't be shared directly. Copy those tracks into a Public playlist first."
    );
  }

  const youtubeId = parseYouTubePlaylistId(expanded);
  if (youtubeId) {
    if (PRIVATE_YOUTUBE_LISTS.has(youtubeId.toUpperCase())) {
      throw new PlaylistResolveError(
        "Liked Music / Watch Later playlists are private on YouTube. Copy those songs into a Public or Unlisted playlist first."
      );
    }
    return {
      source: "youtube",
      playlistId: youtubeId,
      playlistUrl: `https://music.youtube.com/playlist?list=${youtubeId}`,
    };
  }

  throw new PlaylistResolveError(
    "Couldn't find a playlist ID in that link. Make sure you're sharing a Spotify or YouTube / YouTube Music playlist URL."
  );
}

export async function resolveSpotifyPlaylist(playlistId) {
  const embedUrl = `https://open.spotify.com/embed/playlist/${encodeURIComponent(playlistId)}`;
  const resp = await fetch(embedUrl, {
    headers: {
      "User-Agent": BROWSER_UA,
      Accept: "text/html,application/xhtml+xml",
    },
  });

  if (resp.status === 404) {
    throw new PlaylistResolveError(
      "Spotify playlist not found or private. Make sure the playlist is set to Public.",
      404
    );
  }
  if (!resp.ok) {
    throw new PlaylistResolveError(
      `Spotify returned HTTP ${resp.status}. Please try again.`,
      502
    );
  }

  const html = await resp.text();
  const nextDataMatch = html.match(
    /<script id="__NEXT_DATA__" type="application\/json">([\s\S]*?)<\/script>/
  );
  if (!nextDataMatch) {
    throw new PlaylistResolveError(
      "Could not read Spotify playlist data. Make sure the playlist is Public.",
      502
    );
  }

  let data;
  try {
    data = JSON.parse(nextDataMatch[1]);
  } catch {
    throw new PlaylistResolveError("Malformed Spotify playlist payload.", 502);
  }

  const entity = data?.props?.pageProps?.state?.data?.entity;
  if (!entity || !Array.isArray(entity.trackList)) {
    throw new PlaylistResolveError(
      "This Spotify playlist appears empty or private. Make sure it's Public and has songs.",
      404
    );
  }

  const tracks = entity.trackList
    .filter((item) => item && item.title)
    .map((item) => ({
      uri: item.uri ? String(item.uri) : null,
      title: normalizeWhitespace(item.title),
      artists: normalizeWhitespace(item.subtitle || ""),
      durationMs: typeof item.duration === "number" ? item.duration : null,
    }))
    .filter((t) => t.title.length > 0);

  if (tracks.length === 0) {
    throw new PlaylistResolveError("This Spotify playlist has no playable tracks.", 400);
  }

  const images = entity.visualIdentity?.image;
  const mediumImage = Array.isArray(images)
    ? images.find((img) => img.maxWidth === 300)?.url || images[images.length - 1]?.url
    : null;
  const thumbnailUrl =
    mediumImage || entity.coverArt?.sources?.[0]?.url || null;

  return {
    source: "spotify",
    playlistId,
    playlistUrl: `https://open.spotify.com/playlist/${playlistId}`,
    title: normalizeWhitespace(entity.name || entity.title || "Spotify Playlist"),
    thumbnailUrl,
    trackCount: tracks.length,
    truncated: tracks.length >= 100,
    tracks,
  };
}

function decodeHtmlEntities(str) {
  return str
    .replace(/&amp;/g, "&")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">");
}

export async function resolveYouTubePlaylist(playlistId) {
  const canonicalUrl = `https://www.youtube.com/playlist?list=${encodeURIComponent(playlistId)}`;
  const musicUrl = `https://music.youtube.com/playlist?list=${encodeURIComponent(playlistId)}`;

  // 1. Try YouTube oEmbed first (fast, reliable for public/unlisted playlists)
  let title = null;
  let thumbnailUrl = null;
  let verified = false;

  try {
    const oembedResp = await fetch(
      `https://www.youtube.com/oembed?url=${encodeURIComponent(canonicalUrl)}&format=json`,
      { headers: { "User-Agent": BROWSER_UA } }
    );
    if (oembedResp.ok) {
      const oembed = await oembedResp.json();
      title = normalizeWhitespace(oembed.title || "");
      thumbnailUrl = oembed.thumbnail_url || null;
      verified = true;
    } else if (oembedResp.status === 401 || oembedResp.status === 403) {
      throw new PlaylistResolveError(
        "This YouTube playlist is private. Change its visibility to Unlisted or Public first.",
        400
      );
    }
  } catch (err) {
    if (err instanceof PlaylistResolveError) throw err;
  }

  // 2. Fallback to HTML OpenGraph tags (also helps detect track count or unlisted playlists)
  let trackCount = 0;
  try {
    const htmlResp = await fetch(canonicalUrl, {
      headers: {
        "User-Agent": BROWSER_UA,
        "Accept-Language": "en-US,en;q=0.9",
      },
    });
    if (htmlResp.ok) {
      const html = await htmlResp.text();
      if (
        html.includes('"alertRenderer"') &&
        (html.includes("This playlist does not exist") ||
          html.includes("This playlist is private"))
      ) {
        throw new PlaylistResolveError(
          "This YouTube playlist doesn't exist or is Private. Set it to Unlisted or Public.",
          404
        );
      }

      if (!title) {
        const ogTitle = html.match(/<meta property="og:title" content="([^"]+)"/i);
        if (ogTitle) title = normalizeWhitespace(decodeHtmlEntities(ogTitle[1]));
      }
      if (!thumbnailUrl) {
        const ogImage = html.match(/<meta property="og:image" content="([^"]+)"/i);
        if (ogImage) thumbnailUrl = decodeHtmlEntities(ogImage[1]);
      }

      // Best-effort video count hint for the web UI; ViMusic loads the full list via InnerTube
      const countMatch = html.match(/"numVideosText":\{"runs":\[\{"text":"([\d,]+)"/);
      if (countMatch) {
        trackCount = parseInt(countMatch[1].replace(/,/g, ""), 10) || 0;
      }

      verified = true;
    }
  } catch (err) {
    if (err instanceof PlaylistResolveError) throw err;
  }

  if (!verified && !title) {
    throw new PlaylistResolveError(
      "Could not verify that YouTube playlist. Make sure the link is valid and set to Public or Unlisted.",
      404
    );
  }

  return {
    source: "youtube",
    playlistId,
    playlistUrl: musicUrl,
    title: title || "YouTube Music Playlist",
    thumbnailUrl,
    trackCount,
    truncated: false,
    // ViMusic fetches full playable YouTube Music tracks directly via InnerTube using playlistId
    tracks: [],
  };
}

export async function resolvePlaylistUrl(rawUrl) {
  const ref = await parsePlaylistReference(rawUrl);
  if (ref.source === "spotify") {
    return resolveSpotifyPlaylist(ref.playlistId);
  }
  return resolveYouTubePlaylist(ref.playlistId);
}
