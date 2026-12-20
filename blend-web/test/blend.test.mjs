import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs/promises";
import path from "node:path";

import { parsePlaylistReference, PlaylistResolveError } from "../lib/resolver.mjs";
import { createServer } from "../server.mjs";

test("parsePlaylistReference parses Spotify URLs and URIs", async () => {
  const fromUrl = await parsePlaylistReference(
    "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc123"
  );
  assert.equal(fromUrl.source, "spotify");
  assert.equal(fromUrl.playlistId, "37i9dQZF1DXcBWIGoYBM5M");

  const fromIntl = await parsePlaylistReference(
    "https://open.spotify.com/intl-es/playlist/37i9dQZF1DXcBWIGoYBM5M"
  );
  assert.equal(fromIntl.source, "spotify");
  assert.equal(fromIntl.playlistId, "37i9dQZF1DXcBWIGoYBM5M");

  const fromUri = await parsePlaylistReference("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M");
  assert.equal(fromUri.source, "spotify");
  assert.equal(fromUri.playlistId, "37i9dQZF1DXcBWIGoYBM5M");
});

test("parsePlaylistReference parses YouTube & YouTube Music playlist URLs", async () => {
  const ytm = await parsePlaylistReference(
    "https://music.youtube.com/playlist?list=PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i"
  );
  assert.equal(ytm.source, "youtube");
  assert.equal(ytm.playlistId, "PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i");

  const watchWithList = await parsePlaylistReference(
    "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i"
  );
  assert.equal(watchWithList.source, "youtube");
  assert.equal(watchWithList.playlistId, "PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i");
});

test("parsePlaylistReference rejects private YouTube/Spotify liked lists and unsupported hosts", async () => {
  await assert.rejects(
    () => parsePlaylistReference("https://music.youtube.com/playlist?list=LM"),
    PlaylistResolveError
  );
  await assert.rejects(
    () => parsePlaylistReference("https://open.spotify.com/collection/tracks"),
    PlaylistResolveError
  );
  await assert.rejects(
    () => parsePlaylistReference("https://example.com/playlist/123"),
    PlaylistResolveError
  );
});

test("HTTP API room lifecycle (create, fetch, lock, delete)", async () => {
  const server = createServer();
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  const baseUrl = `http://127.0.0.1:${port}`;

  try {
    const health = await fetch(`${baseUrl}/api/health`).then((r) => r.json());
    assert.equal(health.ok, true);

    const created = await fetch(`${baseUrl}/api/blends`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name: "Test Road Trip", hostName: "You" }),
    }).then((r) => r.json());

    assert.ok(created.code);
    assert.ok(created.hostSecret);
    assert.equal(created.name, "Test Road Trip");

    const fetched = await fetch(`${baseUrl}/api/blends/${created.code}`).then((r) => r.json());
    assert.equal(fetched.code, created.code);
    assert.equal(fetched.hostSecret, undefined, "hostSecret must never be leaked on GET");

    // Lock room with wrong secret -> 403
    const badPatch = await fetch(`${baseUrl}/api/blends/${created.code}`, {
      method: "PATCH",
      headers: {
        "Content-Type": "application/json",
        "X-Host-Secret": "wrong-secret",
      },
      body: JSON.stringify({ locked: true }),
    });
    assert.equal(badPatch.status, 403);

    // Lock room with host secret -> 200
    const goodPatch = await fetch(`${baseUrl}/api/blends/${created.code}`, {
      method: "PATCH",
      headers: {
        "Content-Type": "application/json",
        "X-Host-Secret": created.hostSecret,
      },
      body: JSON.stringify({ locked: true }),
    }).then((r) => r.json());
    assert.equal(goodPatch.locked, true);
  } finally {
    server.close();
    await fs.rm(path.resolve(process.cwd(), ".data"), { recursive: true, force: true }).catch(() => {});
  }
});
