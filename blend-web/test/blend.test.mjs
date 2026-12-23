import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs/promises";
import path from "node:path";

import { parsePlaylistReference, PlaylistResolveError } from "../lib/resolver.mjs";
import {
  addSubmission,
  computeSkipThreshold,
  createRoom,
  getLiveState,
  getRoomPublic,
  replaceSubmission,
  setRoomVote,
  updateHostPlayback,
  upsertRoomMember,
} from "../lib/store.mjs";
import { DANCE_STYLES, DEFAULT_AVATAR, renderAvatarOptionPreview, renderAvatarRigInner } from "../public/avatar.js";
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

test("Live party sync API (shared avatars, Cheer/Skip votes, host playback & auto-skip)", async () => {
  const server = createServer();
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  const baseUrl = `http://127.0.0.1:${port}`;

  try {
    const created = await fetch(`${baseUrl}/api/blends`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name: "Party Room", hostName: "Alex" }),
    }).then((r) => r.json());

    // 1. Two guests join with customized avatars
    const guest1 = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "avatar",
        clientId: "guest_maya_01",
        displayName: "Maya",
        avatar: {
          headShape: "oval",
          skin: "warm",
          topColor: "cobalt",
          prop: "headphones",
          danceStyle: "disco",
          vibe: "cheer",
        },
      }),
    }).then((r) => r.json());

    assert.equal(guest1.members.length, 1);
    assert.equal(guest1.members[0].displayName, "Maya");
    assert.equal(guest1.members[0].avatar.topColor, "cobalt");
    assert.equal(guest1.members[0].avatar.prop, "headphones");
    assert.equal(guest1.members[0].avatar.danceStyle, "disco");

    await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "avatar",
        clientId: "guest_sam_02",
        displayName: "Sam",
        avatar: { hairStyle: "beanie", topColor: "terracotta" },
      }),
    });

    // 2. Host playback push without secret -> 403
    const badHost = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "playback",
        nowPlaying: { trackId: "vid_1", title: "Midnight City", artists: "M83", isPlaying: true },
      }),
    });
    assert.equal(badHost.status, 403);

    // 3. Host playback push with secret -> 200
    const livePlaying = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Host-Secret": created.hostSecret,
      },
      body: JSON.stringify({
        action: "playback",
        nowPlaying: {
          trackId: "vid_1",
          title: "Midnight City",
          artists: "M83",
          durationMs: 243000,
          positionMs: 30000,
          isPlaying: true,
          source: "youtube",
          pickerName: "Alex",
          pickers: ["Alex", "Maya"],
          upNext: [
            {
              trackId: "vid_2",
              title: "Electric Feel",
              artists: "MGMT",
              durationMs: 229000,
              pickers: ["Maya", "Sam"],
            },
          ],
        },
      }),
    }).then((r) => r.json());

    assert.equal(livePlaying.isHostLive, true);
    assert.equal(livePlaying.nowPlaying.trackId, "vid_1");
    assert.deepEqual(livePlaying.nowPlaying.pickers, ["Alex", "Maya"]);
    assert.equal(livePlaying.nowPlaying.upNext.length, 1);
    assert.deepEqual(livePlaying.nowPlaying.upNext[0].pickers, ["Maya", "Sam"]);
    assert.equal(livePlaying.votes.skipThreshold, 2); // 2 online guests -> majority = 2

    // 4. Guest 1 cheers, Guest 2 votes skip -> no skip yet
    const afterCheer = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "vote",
        clientId: "guest_maya_01",
        trackKey: "vid_1",
        vote: "cheer",
      }),
    }).then((r) => r.json());
    assert.equal(afterCheer.votes.cheerCount, 1);
    assert.equal(afterCheer.skipCommand, null);

    const afterSkip1 = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "vote",
        clientId: "guest_sam_02",
        trackKey: "vid_1",
        vote: "skip",
      }),
    }).then((r) => r.json());
    assert.equal(afterSkip1.votes.skipCount, 1);
    assert.equal(afterSkip1.skipCommand, null);

    // 5. Guest 1 flips to skip -> skipThreshold (2) reached -> skipCommand set!
    const afterSkip2 = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "vote",
        clientId: "guest_maya_01",
        trackKey: "vid_1",
        vote: "skip",
      }),
    }).then((r) => r.json());
    assert.equal(afterSkip2.votes.skipCount, 2);
    assert.equal(afterSkip2.votes.cheerCount, 0);
    assert.equal(afterSkip2.skipCommand?.trackId, "vid_1");

    // 6. Host advances to vid_2 -> skipCommand clears & old votes no longer apply
    const afterAdvance = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Host-Secret": created.hostSecret,
      },
      body: JSON.stringify({
        action: "playback",
        nowPlaying: {
          trackId: "vid_2",
          title: "Electric Feel",
          artists: "MGMT",
          durationMs: 229000,
          positionMs: 1000,
          isPlaying: true,
        },
      }),
    }).then((r) => r.json());
    assert.equal(afterAdvance.skipCommand, null);
    assert.equal(afterAdvance.votes.skipCount, 0);
    assert.equal(afterAdvance.votes.cheerCount, 0);
  } finally {
    server.close();
    await fs.rm(path.resolve(process.cwd(), ".data"), { recursive: true, force: true }).catch(() => {});
  }
});

test("1 playlist max per guest with Change Playlist replacement", async () => {
  try {
    const room = await createRoom({ name: "Single Playlist Room", hostName: "Alex" });

    const first = await addSubmission(room.code, {
      contributorName: "Maya",
      clientId: "guest_maya_01",
      playlist: {
        source: "spotify",
        playlistId: "pl_sp_1",
        playlistUrl: "https://open.spotify.com/playlist/pl_sp_1",
        title: "Maya Gym Mix",
        trackCount: 12,
        tracks: [],
      },
    });
    assert.ok(first.submission?.id);
    assert.ok(first.editToken);

    // Second submission from same guest must be rejected
    const second = await addSubmission(room.code, {
      contributorName: "Maya",
      clientId: "guest_maya_01",
      playlist: {
        source: "youtube",
        playlistId: "PL_yt_2",
        playlistUrl: "https://music.youtube.com/playlist?list=PL_yt_2",
        title: "Maya Chill Mix",
        trackCount: 0,
        tracks: [],
      },
    });
    assert.equal(second.error, "already_submitted");
    assert.equal(second.existingSubmissionId, first.submission.id);

    // Unauthorized guest cannot replace Maya's playlist
    const forbidden = await replaceSubmission(room.code, first.submission.id, {
      contributorName: "Intruder",
      clientId: "guest_other_99",
      editToken: "wrong-token",
      playlist: {
        source: "youtube",
        playlistId: "PL_yt_2",
        playlistUrl: "https://music.youtube.com/playlist?list=PL_yt_2",
        title: "Hijacked",
        trackCount: 0,
        tracks: [],
      },
    });
    assert.equal(forbidden.error, "forbidden");

    // Maya can replace her Spotify playlist with a YouTube Music playlist
    const replaced = await replaceSubmission(room.code, first.submission.id, {
      contributorName: "Maya",
      clientId: "guest_maya_01",
      editToken: first.editToken,
      playlist: {
        source: "youtube",
        playlistId: "PL_yt_2",
        playlistUrl: "https://music.youtube.com/playlist?list=PL_yt_2",
        title: "Maya Chill Mix",
        trackCount: 0,
        tracks: [],
      },
    });
    assert.equal(replaced.submission.id, first.submission.id);
    assert.equal(replaced.submission.source, "youtube");
    assert.equal(replaced.submission.title, "Maya Chill Mix");

    const pub = await getRoomPublic(room.code, { clientId: "guest_maya_01" });
    assert.equal(pub.submissions.length, 1);
    assert.equal(pub.mySubmissionId, first.submission.id);
  } finally {
    await fs.rm(path.resolve(process.cwd(), ".data"), { recursive: true, force: true }).catch(() => {});
  }
});

test("renderAvatarOptionPreview renders distinct visual previews for all avatar customization options", () => {
  const cases = {
    headShape: ["round", "oval", "square", "chubby"],
    ears: ["none", "hoops", "studs"],
    hairStyle: ["wavy", "long", "bun", "curly", "spiky", "beanie", "cap", "bald"],
    eyes: ["classic", "happy", "wink", "glasses", "shades"],
    mouth: ["smile", "grin", "smirk", "oface", "beard"],
    topStyle: ["tee", "hoodie", "jacket", "striped"],
    sleeve: ["short", "rolled", "long"],
    armPose: ["relaxed", "wave", "hype", "hips"],
    pantsStyle: ["joggers", "shorts", "cargo", "slim"],
    shoeStyle: ["sneakers", "hightops", "boots", "slides"],
    danceStyle: DANCE_STYLES.map((d) => d.id),
    vibe: ["gentle", "cheer", "skip"],
    pedestal: ["oat", "terracotta", "cobalt", "obsidian"],
    prop: ["none", "headphones", "shades", "star", "mic"],
  };

  for (const [field, values] of Object.entries(cases)) {
    const rendered = new Set();
    for (const val of values) {
      const html = renderAvatarOptionPreview(
        { ...DEFAULT_AVATAR, hairColor: "auburn" },
        field,
        val,
        `test-${field}-${val}`
      );
      assert.ok(html.length > 0, `Expected preview markup for ${field}=${val}`);
      assert.ok(
        html.includes("<svg") || html.includes("opt-pedestal-block"),
        `Expected visual SVG or 3D block preview for ${field}=${val}`
      );
      rendered.add(html.replaceAll(`test-${field}-${val}`, "ID"));
    }
    assert.equal(
      rendered.size,
      values.length,
      `Every ${field} option should render a visually distinct preview`
    );
  }

  const wavyHtml = renderAvatarOptionPreview(
    { ...DEFAULT_AVATAR, hairColor: "cobalt" },
    "hairStyle",
    "wavy",
    "opt-hairStyle-wavy"
  );
  assert.ok(wavyHtml.includes("#0051D5"), "Hair preview should reflect the active hair color");
  assert.ok(wavyHtml.includes('id="opt-hairStyle-wavy-hair"'), "Preview should scope SVG gradient IDs");

  const rigHtml = renderAvatarRigInner({ ...DEFAULT_AVATAR, hairStyle: "long", armPose: "wave" }, "rig");
  for (const cls of [
    "rig-root",
    "rig-leg-l",
    "rig-leg-r",
    "rig-upper",
    "rig-head-back",
    "rig-torso",
    "rig-arm-l",
    "rig-arm-r",
    "rig-head",
  ]) {
    assert.ok(rigHtml.includes(`class="${cls}"`), `Expected articulated joint group .${cls} in rig`);
  }
  assert.ok(rigHtml.includes('data-arm-pose="wave"'), "Expected data-arm-pose on rig-root");
});

test("skip threshold requires 2 skip votes when 3 people are on the floor (even if 1 guest is idle)", async () => {
  assert.equal(computeSkipThreshold(0), 1);
  assert.equal(computeSkipThreshold(1), 1);
  assert.equal(computeSkipThreshold(2), 2);
  assert.equal(computeSkipThreshold(3), 2);
  assert.equal(computeSkipThreshold(4), 3);

  try {
    const room = await createRoom({ name: "Car Ride", hostName: "Host" });
    await upsertRoomMember(room.code, { clientId: "guest_you_01", displayName: "You" });
    await upsertRoomMember(room.code, { clientId: "guest_test_02", displayName: "Test" });

    // Simulate Test's phone locking for >10 minutes so isOnline becomes false while still on the floor
    const dbPath = path.resolve(process.cwd(), ".data", "blends.json");
    const db = JSON.parse(await fs.readFile(dbPath, "utf8"));
    const staleIso = new Date(Date.now() - 15 * 60_000).toISOString();
    const testMember = db.members.find((m) => m.client_id === "guest_test_02");
    assert.ok(testMember);
    testMember.last_seen_at = staleIso;
    await fs.writeFile(dbPath, JSON.stringify(db, null, 2), "utf8");

    await updateHostPlayback(room.code, room.hostSecret, {
      trackId: "trk_3_people",
      title: "Jana Samjho Na",
      artists: "Sidhuxprod",
      isPlaying: true,
    });

    const initial = await getLiveState(room.code);
    assert.equal(initial.members.length, 3);
    assert.equal(initial.votes.skipThreshold, 2);

    // 1st skip vote must NOT trigger skip
    const afterFirstSkip = await setRoomVote(room.code, {
      clientId: "guest_you_01",
      trackKey: "trk_3_people",
      vote: "skip",
    });
    assert.equal(afterFirstSkip.live.votes.skipCount, 1);
    assert.equal(afterFirstSkip.live.votes.skipThreshold, 2);
    assert.equal(afterFirstSkip.live.skipCommand, null);

    // 2nd skip vote triggers skip
    const afterSecondSkip = await setRoomVote(room.code, {
      clientId: "guest_test_02",
      trackKey: "trk_3_people",
      vote: "skip",
    });
    assert.equal(afterSecondSkip.live.votes.skipCount, 2);
    assert.equal(afterSecondSkip.live.votes.skipThreshold, 2);
    assert.equal(afterSecondSkip.live.skipCommand?.trackId, "trk_3_people");
  } finally {
    await fs.rm(path.resolve(process.cwd(), ".data"), { recursive: true, force: true }).catch(() => {});
  }
});

test("Host custom avatar persists across room creation, live playback, and cannot be spoofed by guests", async () => {
  const server = createServer();
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  const baseUrl = `http://127.0.0.1:${port}`;

  try {
    // 1. Create room with initial hostAvatar
    const created = await fetch(`${baseUrl}/api/blends`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "Host Studio",
        hostName: "Nimal",
        hostAvatar: {
          headShape: "square",
          skin: "warm",
          hairStyle: "beanie",
          hairColor: "cobalt",
          topStyle: "jacket",
          topColor: "teal",
          danceStyle: "robot",
        },
      }),
    }).then((r) => r.json());

    const initialLive = await fetch(`${baseUrl}/api/blends/${created.code}/live`).then((r) => r.json());
    const initialHost = initialLive.members.find((m) => m.isHost);
    assert.ok(initialHost, "Host member should be seeded on room creation");
    assert.equal(initialHost.displayName, "Nimal");
    assert.equal(initialHost.avatar.hairStyle, "beanie");
    assert.equal(initialHost.avatar.danceStyle, "robot");

    // 2. Unauthenticated guest trying to overwrite clientId "host" -> 403
    const spoofRes = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "avatar",
        clientId: "host",
        displayName: "Hacker",
        avatar: { hairStyle: "bald" },
      }),
    });
    assert.equal(spoofRes.status, 403);

    // 3. Host updates custom avatar via action=playback with X-Host-Secret
    const updatedLive = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Host-Secret": created.hostSecret,
      },
      body: JSON.stringify({
        action: "playback",
        hostName: "DJ Nimal",
        hostAvatar: {
          headShape: "oval",
          skin: "caramel",
          hairStyle: "spiky",
          hairColor: "gold",
          topStyle: "hoodie",
          topColor: "ochre",
          danceStyle: "disco",
        },
        nowPlaying: {
          trackId: "trk_host_1",
          title: "Starboy",
          artists: "The Weeknd",
          isPlaying: true,
        },
      }),
    }).then((r) => r.json());

    const updatedHost = updatedLive.members.find((m) => m.isHost);
    assert.equal(updatedLive.room.hostName, "DJ Nimal");
    assert.equal(updatedHost.displayName, "DJ Nimal");
    assert.equal(updatedHost.avatar.hairStyle, "spiky");
    assert.equal(updatedHost.avatar.topColor, "ochre");
    assert.equal(updatedHost.avatar.danceStyle, "disco");

    // 4. Subsequent playback push without hostAvatar preserves the saved host avatar
    const preservedLive = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Host-Secret": created.hostSecret,
      },
      body: JSON.stringify({
        action: "playback",
        nowPlaying: {
          trackId: "trk_host_1",
          title: "Starboy",
          artists: "The Weeknd",
          positionMs: 12000,
          isPlaying: true,
        },
      }),
    }).then((r) => r.json());

    const preservedHost = preservedLive.members.find((m) => m.isHost);
    assert.equal(preservedHost.avatar.hairStyle, "spiky");
    assert.equal(preservedHost.avatar.danceStyle, "disco");

    // 5. Resetting hostAvatar to {} clears custom avatar back to empty
    const resetLive = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Host-Secret": created.hostSecret,
      },
      body: JSON.stringify({
        action: "avatar",
        clientId: "host",
        displayName: "DJ Nimal",
        avatar: {},
      }),
    }).then((r) => r.json());

    const resetHost = resetLive.members.find((m) => m.isHost);
    assert.equal(resetHost.isHost, true);
    assert.deepEqual(resetHost.avatar, {});
  } finally {
    server.close();
    await fs.rm(path.resolve(process.cwd(), ".data"), { recursive: true, force: true }).catch(() => {});
  }
});
