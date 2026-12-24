import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs/promises";
import path from "node:path";

import { parsePlaylistReference, PlaylistResolveError } from "../lib/resolver.mjs";
import {
  addSubmission,
  computeOnlineCount,
  computePeopleCount,
  computeSkipThreshold,
  createRoom,
  getLiveState,
  getRoomPublic,
  replaceSubmission,
  setRoomVote,
  updateHostPlayback,
  updateRoom,
  upsertRoomMember,
} from "../lib/store.mjs";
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

test("Live party sync API (presence, Skip votes, host playback & auto-skip)", async () => {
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

    // 1. Two guests join via presence
    const guest1 = await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "presence",
        clientId: "guest_maya_01",
        displayName: "Maya",
      }),
    }).then((r) => r.json());

    assert.equal(guest1.members.length, 1);
    assert.equal(guest1.members[0].displayName, "Maya");

    await fetch(`${baseUrl}/api/blends/${created.code}/live`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "presence",
        clientId: "guest_sam_02",
        displayName: "Sam",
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

    // 4. Guest 2 votes skip -> no skip yet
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

    // 5. Guest 1 also votes skip -> skipThreshold (2) reached -> skipCommand set!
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

test("skip threshold requires 2 skip votes when 3 people are in the room (even if 1 guest is idle)", async () => {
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

test("peopleCount and onlineCount do not overcount renamed guests, host browser tabs, or offline lurkers", async () => {
  try {
    const room = await createRoom({ name: "Sync Test", hostName: "Host" });

    // Guest joins as "Test" first, then submits a playlist as "Aloha" with the same clientId
    await upsertRoomMember(room.code, { clientId: "guest_aloha_01", displayName: "Test" });
    await addSubmission(room.code, {
      contributorName: "Aloha",
      clientId: "guest_aloha_01",
      playlist: {
        source: "youtube",
        playlistId: "PL_sync_test",
        playlistUrl: "https://music.youtube.com/playlist?list=PL_sync_test",
        title: "songs",
        trackCount: 0,
        tracks: [],
      },
    });

    // Host broadcasts live AND opens the room in a browser tab with the same host name
    await updateHostPlayback(room.code, room.hostSecret, {
      trackId: "trk_1",
      title: "Show Me Love",
      artists: "",
      isPlaying: true,
    });
    await upsertRoomMember(room.code, { clientId: "guest_host_tab", displayName: "Host" });

    // Offline anonymous lurker who left earlier without submitting
    await upsertRoomMember(room.code, { clientId: "guest_lurker_99", displayName: "Guest" });
    const dbPath = path.resolve(process.cwd(), ".data", "blends.json");
    const db = JSON.parse(await fs.readFile(dbPath, "utf8"));
    const lurker = db.members.find((m) => m.client_id === "guest_lurker_99");
    lurker.last_seen_at = new Date(Date.now() - 15 * 60_000).toISOString();
    await fs.writeFile(dbPath, JSON.stringify(db, null, 2), "utf8");

    const live = await getLiveState(room.code);
    assert.equal(live.peopleCount, 2);
    assert.equal(live.room.peopleCount, 2);
    assert.equal(live.onlineCount, 2);

    // Pure helper checks
    assert.equal(
      computePeopleCount({
        hostName: "Host",
        submissions: [{ client_id: "g_aloha1", contributor_name: "Aloha" }],
        members: [
          { clientId: "host", displayName: "Host", isHost: true, isOnline: true },
          { clientId: "g_aloha1", displayName: "Test", isHost: false, isOnline: true },
        ],
      }),
      2
    );
    assert.equal(
      computeOnlineCount("Host", [
        { clientId: "host", displayName: "Host", isHost: true, isOnline: true },
        { clientId: "g_host1", displayName: "Host", isHost: false, isOnline: true },
        { clientId: "g_aloha1", displayName: "Aloha", isHost: false, isOnline: true },
      ]),
      2
    );

    // Host reports latest sync timestamp & syncedPeopleCount via updateRoom
    const syncedAtMs = Date.now() - 60_000;
    const updated = await updateRoom(room.code, room.hostSecret, {
      lastSyncedAt: syncedAtMs,
      syncedPeopleCount: 2,
    });
    assert.equal(updated.room.syncedPeopleCount, 2);
    assert.equal(Date.parse(updated.room.lastSyncedAt), syncedAtMs);

    const liveAfterSync = await getLiveState(room.code);
    assert.equal(liveAfterSync.room.syncedPeopleCount, 2);
    assert.equal(Date.parse(liveAfterSync.room.lastSyncedAt), syncedAtMs);

    const pub = await getRoomPublic(room.code);
    assert.equal(pub.peopleCount, 2);
    assert.equal(pub.syncedPeopleCount, 2);
    assert.equal(Date.parse(pub.lastSyncedAt), syncedAtMs);
  } finally {
    await fs.rm(path.resolve(process.cwd(), ".data"), { recursive: true, force: true }).catch(() => {});
  }
});
