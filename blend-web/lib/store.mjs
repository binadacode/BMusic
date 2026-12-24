import crypto from "node:crypto";
import fs from "node:fs/promises";
import path from "node:path";

const CODE_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";

function generateCode(length = 8) {
  const bytes = crypto.randomBytes(length);
  let out = "";
  for (let i = 0; i < length; i++) {
    out += CODE_ALPHABET[bytes[i] % CODE_ALPHABET.length];
  }
  return out;
}

function generateSecret() {
  return crypto.randomBytes(24).toString("base64url");
}

function useSupabase() {
  return Boolean(process.env.SUPABASE_URL && process.env.SUPABASE_SERVICE_ROLE_KEY);
}

function assertStorageConfigured() {
  if (!useSupabase() && process.env.VERCEL) {
    throw new Error(
      "Missing SUPABASE_URL or SUPABASE_SERVICE_ROLE_KEY environment variables on Vercel."
    );
  }
}

async function supabaseFetch(endpoint, options = {}) {
  const baseUrl = process.env.SUPABASE_URL.replace(/\/+$/, "");
  const key = process.env.SUPABASE_SERVICE_ROLE_KEY;
  const authHeaders = key.startsWith("sb_secret_")
    ? { apikey: key }
    : { apikey: key, Authorization: `Bearer ${key}` };
  const resp = await fetch(`${baseUrl}/rest/v1/${endpoint}`, {
    ...options,
    headers: {
      ...authHeaders,
      "Content-Type": "application/json",
      ...(options.headers || {}),
    },
  });

  if (!resp.ok) {
    const text = await resp.text().catch(() => "");
    const err = new Error(`Supabase REST error ${resp.status}: ${text}`);
    err.status = resp.status;
    err.body = text;
    throw err;
  }

  if (resp.status === 204) return null;
  const text = await resp.text();
  return text ? JSON.parse(text) : null;
}

// --- Local JSON fallback store for zero-config local development ---
const LOCAL_DB_PATH = path.resolve(process.cwd(), ".data", "blends.json");

async function readLocalDb() {
  try {
    const raw = await fs.readFile(LOCAL_DB_PATH, "utf8");
    const parsed = JSON.parse(raw);
    return {
      rooms: parsed.rooms || {},
      submissions: parsed.submissions || [],
      members: parsed.members || [],
      votes: parsed.votes || [],
    };
  } catch {
    return { rooms: {}, submissions: [], members: [], votes: [] };
  }
}

async function writeLocalDb(db) {
  await fs.mkdir(path.dirname(LOCAL_DB_PATH), { recursive: true });
  await fs.writeFile(LOCAL_DB_PATH, JSON.stringify(db, null, 2), "utf8");
}

export function computePeopleCount({ hostName = "Host", submissions = [], members = [] } = {}) {
  const hostKey = String(hostName || "Host").trim().toLowerCase() || "host";
  const seenClientIds = new Set(["host"]);
  const seenNames = new Set([hostKey]);
  let count = 1; // Host

  for (const sub of submissions || []) {
    const cid = sanitizeClientId(sub.client_id ?? sub.clientId);
    const nameKey = String(sub.contributor_name ?? sub.contributorName ?? "").trim().toLowerCase();
    if (cid) {
      if (seenClientIds.has(cid)) continue;
      seenClientIds.add(cid);
      if (nameKey && nameKey !== "guest") seenNames.add(nameKey);
      count++;
    } else if (nameKey) {
      if (seenNames.has(nameKey)) continue;
      seenNames.add(nameKey);
      count++;
    }
  }

  for (const m of members || []) {
    if (m.isHost || m.is_host) continue;
    const cid = sanitizeClientId(m.clientId ?? m.client_id);
    if (cid && seenClientIds.has(cid)) continue;
    if (!m.isOnline) continue;
    const nameKey = String(m.displayName ?? m.display_name ?? "").trim().toLowerCase();
    if (nameKey && nameKey !== "guest" && seenNames.has(nameKey)) continue;
    if (cid) seenClientIds.add(cid);
    if (nameKey && nameKey !== "guest") seenNames.add(nameKey);
    count++;
  }

  return count;
}

export function computeOnlineCount(hostName = "Host", members = []) {
  const hostKey = String(hostName || "Host").trim().toLowerCase() || "host";
  const onlineMembers = (members || []).filter((m) => m.isOnline);
  let hasHost = false;
  const seenNames = new Set();
  let count = 0;

  for (const m of onlineMembers) {
    if (m.isHost) {
      if (!hasHost) {
        hasHost = true;
        count++;
        seenNames.add(hostKey);
      }
    }
  }

  for (const m of onlineMembers) {
    if (m.isHost) continue;
    const nameKey = String(m.displayName || "").trim().toLowerCase();
    if (hasHost && nameKey && nameKey === hostKey) continue;
    if (nameKey && nameKey !== "guest" && seenNames.has(nameKey)) continue;
    if (nameKey && nameKey !== "guest") seenNames.add(nameKey);
    count++;
  }

  return count;
}

function toPublicRoom(room, submissions = []) {
  const hostName = room.host_name ?? room.hostName ?? "Host";
  const rawSyncedPeople = room.synced_people_count ?? room.syncedPeopleCount ?? null;
  const syncedPeopleCount =
    rawSyncedPeople !== null && Number.isFinite(Number(rawSyncedPeople))
      ? Math.max(0, Math.round(Number(rawSyncedPeople)))
      : null;
  return {
    code: room.code,
    name: room.name,
    hostName,
    locked: Boolean(room.locked),
    createdAt: room.created_at ?? room.createdAt,
    lastSyncedAt: room.last_synced_at ?? room.lastSyncedAt ?? null,
    syncedPeopleCount,
    peopleCount: computePeopleCount({ hostName, submissions }),
    submissions: submissions.map(toPublicSubmission),
  };
}

function toPublicSubmission(sub) {
  return {
    id: sub.id,
    roomCode: sub.room_code ?? sub.roomCode,
    contributorName: sub.contributor_name ?? sub.contributorName,
    source: sub.source,
    playlistId: sub.playlist_id ?? sub.playlistId,
    playlistUrl: sub.playlist_url ?? sub.playlistUrl,
    title: sub.title,
    thumbnailUrl: sub.thumbnail_url ?? sub.thumbnailUrl ?? null,
    trackCount: Number(sub.track_count ?? sub.trackCount ?? 0),
    truncated: Boolean(sub.truncated),
    tracks: Array.isArray(sub.tracks) ? sub.tracks : [],
    createdAt: sub.created_at ?? sub.createdAt,
    updatedAt: sub.updated_at ?? sub.updatedAt,
  };
}

export async function createRoom({ name, hostName = "Host" }) {
  assertStorageConfigured();
  const code = generateCode(8);
  const hostSecret = generateSecret();
  const cleanName = String(name || "Blend").trim().slice(0, 80) || "Blend";
  const cleanHost = String(hostName || "Host").trim().slice(0, 40) || "Host";

  let publicRoom;
  if (useSupabase()) {
    const rows = await supabaseFetch("blend_rooms", {
      method: "POST",
      headers: { Prefer: "return=representation" },
      body: JSON.stringify({
        code,
        name: cleanName,
        host_name: cleanHost,
        host_secret: hostSecret,
        locked: false,
      }),
    });
    publicRoom = toPublicRoom(rows[0], []);
  } else {
    const db = await readLocalDb();
    const room = {
      code,
      name: cleanName,
      host_name: cleanHost,
      host_secret: hostSecret,
      locked: false,
      created_at: new Date().toISOString(),
    };
    db.rooms[code] = room;
    await writeLocalDb(db);
    publicRoom = toPublicRoom(room, []);
  }

  return { ...publicRoom, hostSecret };
}

export async function getRoomRaw(code) {
  assertStorageConfigured();
  const cleanCode = String(code || "").trim().toLowerCase();
  if (!/^[a-z0-9]{4,32}$/.test(cleanCode)) return null;

  if (useSupabase()) {
    const rooms = await supabaseFetch(
      `blend_rooms?code=eq.${encodeURIComponent(cleanCode)}&select=*&limit=1`
    );
    if (!rooms || rooms.length === 0) return null;
    const submissions = await supabaseFetch(
      `blend_submissions?room_code=eq.${encodeURIComponent(cleanCode)}&select=*&order=created_at.asc`
    );
    return { room: rooms[0], submissions: submissions || [] };
  }

  const db = await readLocalDb();
  const room = db.rooms[cleanCode];
  if (!room) return null;
  const submissions = db.submissions
    .filter((s) => s.room_code === cleanCode)
    .sort((a, b) => String(a.created_at).localeCompare(String(b.created_at)));
  return { room, submissions };
}

export async function getRoomPublic(code, { clientId = null } = {}) {
  const result = await getRoomRaw(code);
  if (!result) return null;
  const cleanClient = sanitizeClientId(clientId);
  const pub = toPublicRoom(result.room, result.submissions);
  if (cleanClient) {
    const own = result.submissions.find((s) => (s.client_id ?? s.clientId) === cleanClient);
    pub.mySubmissionId = own ? own.id : null;
  }
  return pub;
}

export async function updateRoom(code, hostSecret, patch) {
  assertStorageConfigured();
  const existing = await getRoomRaw(code);
  if (!existing) return { error: "not_found" };
  if (!hostSecret || existing.room.host_secret !== hostSecret) {
    return { error: "forbidden" };
  }

  const updates = {};
  if (typeof patch.name === "string" && patch.name.trim()) {
    updates.name = patch.name.trim().slice(0, 80);
  }
  if (typeof patch.locked === "boolean") {
    updates.locked = patch.locked;
  }
  if (patch.lastSyncedAt === true) {
    updates.last_synced_at = new Date().toISOString();
  } else if (typeof patch.lastSyncedAt === "string" && patch.lastSyncedAt.trim()) {
    const parsedMs = Date.parse(patch.lastSyncedAt);
    if (Number.isFinite(parsedMs)) {
      updates.last_synced_at = new Date(parsedMs).toISOString();
    }
  } else if (typeof patch.lastSyncedAt === "number" && Number.isFinite(patch.lastSyncedAt) && patch.lastSyncedAt > 0) {
    updates.last_synced_at = new Date(patch.lastSyncedAt).toISOString();
  }
  if (patch.syncedPeopleCount !== undefined && patch.syncedPeopleCount !== null) {
    const parsedCount = Number(patch.syncedPeopleCount);
    if (Number.isFinite(parsedCount) && parsedCount >= 0) {
      updates.synced_people_count = Math.min(500, Math.round(parsedCount));
    }
  }

  if (Object.keys(updates).length === 0) {
    return { room: toPublicRoom(existing.room, existing.submissions) };
  }

  if (useSupabase()) {
    try {
      const rows = await supabaseFetch(
        `blend_rooms?code=eq.${encodeURIComponent(existing.room.code)}`,
        {
          method: "PATCH",
          headers: { Prefer: "return=representation" },
          body: JSON.stringify(updates),
        }
      );
      return { room: toPublicRoom(rows[0], existing.submissions) };
    } catch (err) {
      const bodyStr = String(err.body || "");
      const hasSyncCols = "last_synced_at" in updates || "synced_people_count" in updates;
      if (hasSyncCols && (bodyStr.includes("PGRST204") || bodyStr.includes("last_synced_at") || bodyStr.includes("synced_people_count"))) {
        const fallbackUpdates = { ...updates };
        delete fallbackUpdates.last_synced_at;
        delete fallbackUpdates.synced_people_count;
        if (Object.keys(fallbackUpdates).length === 0) {
          return { room: toPublicRoom(existing.room, existing.submissions) };
        }
        const rows = await supabaseFetch(
          `blend_rooms?code=eq.${encodeURIComponent(existing.room.code)}`,
          {
            method: "PATCH",
            headers: { Prefer: "return=representation" },
            body: JSON.stringify(fallbackUpdates),
          }
        );
        return { room: toPublicRoom(rows[0], existing.submissions) };
      }
      throw err;
    }
  }

  const db = await readLocalDb();
  Object.assign(db.rooms[existing.room.code], updates);
  await writeLocalDb(db);
  return { room: toPublicRoom(db.rooms[existing.room.code], existing.submissions) };
}

export async function addSubmission(code, { contributorName, playlist, clientId = null }) {
  assertStorageConfigured();
  const existing = await getRoomRaw(code);
  if (!existing) return { error: "not_found" };
  if (existing.room.locked) return { error: "locked" };

  const cleanContributor = String(contributorName || "").trim().slice(0, 40);
  if (!cleanContributor) return { error: "invalid_contributor" };

  const cleanClient = sanitizeClientId(clientId);
  if (cleanClient) {
    const existingOwn = existing.submissions.find(
      (s) => (s.client_id ?? s.clientId) === cleanClient
    );
    if (existingOwn) {
      return { error: "already_submitted", existingSubmissionId: existingOwn.id };
    }
  }

  const editToken = generateSecret();
  const row = {
    room_code: existing.room.code,
    contributor_name: cleanContributor,
    source: playlist.source,
    playlist_id: playlist.playlistId,
    playlist_url: playlist.playlistUrl,
    title: playlist.title,
    thumbnail_url: playlist.thumbnailUrl || null,
    track_count: playlist.trackCount || 0,
    truncated: Boolean(playlist.truncated),
    tracks: playlist.tracks || [],
    client_id: cleanClient,
    edit_token: editToken,
  };

  if (useSupabase()) {
    try {
      const inserted = await supabaseFetch("blend_submissions", {
        method: "POST",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify(row),
      });
      if (cleanClient) {
        await upsertRoomMember(existing.room.code, {
          clientId: cleanClient,
          displayName: cleanContributor,
        }).catch(() => {});
      }
      return { submission: toPublicSubmission(inserted[0]), editToken };
    } catch (err) {
      const bodyStr = String(err.body || "");
      if (err.status === 409 || bodyStr.includes("23505")) {
        if (bodyStr.includes("idx_blend_submissions_room_client")) {
          const fresh = await getRoomRaw(code);
          const own = fresh?.submissions.find((s) => (s.client_id ?? s.clientId) === cleanClient);
          return { error: "already_submitted", existingSubmissionId: own?.id || null };
        }
        return { error: "duplicate" };
      }
      throw err;
    }
  }

  const db = await readLocalDb();
  const duplicate = db.submissions.find(
    (s) =>
      s.room_code === row.room_code &&
      s.source === row.source &&
      s.playlist_id === row.playlist_id
  );
  if (duplicate) return { error: "duplicate" };

  const now = new Date().toISOString();
  const created = {
    id: crypto.randomUUID(),
    ...row,
    created_at: now,
    updated_at: now,
  };
  db.submissions.push(created);
  await writeLocalDb(db);
  if (cleanClient) {
    await upsertRoomMember(existing.room.code, {
      clientId: cleanClient,
      displayName: cleanContributor,
    }).catch(() => {});
  }
  return { submission: toPublicSubmission(created), editToken };
}

export async function replaceSubmission(
  code,
  submissionId,
  { contributorName, playlist, hostSecret = null, editToken = null, clientId = null }
) {
  assertStorageConfigured();
  const existing = await getRoomRaw(code);
  if (!existing) return { error: "not_found" };

  const target = existing.submissions.find((s) => s.id === submissionId);
  if (!target) return { error: "submission_not_found" };

  const cleanClient = sanitizeClientId(clientId);
  const isHost = Boolean(hostSecret && existing.room.host_secret === hostSecret);
  const isOwnerByToken = Boolean(editToken && target.edit_token === editToken);
  const isOwnerByClient = Boolean(
    cleanClient && (target.client_id ?? target.clientId) === cleanClient
  );
  if (!isHost && !isOwnerByToken && !isOwnerByClient) {
    return { error: "forbidden" };
  }
  if (existing.room.locked && !isHost) {
    return { error: "locked" };
  }

  const cleanContributor = String(contributorName || target.contributor_name || "").trim().slice(0, 40);
  if (!cleanContributor) return { error: "invalid_contributor" };

  const duplicate = existing.submissions.find(
    (s) =>
      s.id !== submissionId &&
      s.source === playlist.source &&
      (s.playlist_id ?? s.playlistId) === playlist.playlistId
  );
  if (duplicate) return { error: "duplicate" };

  const otherOwnsClient =
    cleanClient &&
    existing.submissions.some(
      (s) => s.id !== submissionId && (s.client_id ?? s.clientId) === cleanClient
    );

  const patch = {
    contributor_name: cleanContributor,
    source: playlist.source,
    playlist_id: playlist.playlistId,
    playlist_url: playlist.playlistUrl,
    title: playlist.title,
    thumbnail_url: playlist.thumbnailUrl || null,
    track_count: playlist.trackCount || 0,
    truncated: Boolean(playlist.truncated),
    tracks: playlist.tracks || [],
  };
  if (cleanClient && !target.client_id && !otherOwnsClient) {
    patch.client_id = cleanClient;
  }

  if (useSupabase()) {
    try {
      const rows = await supabaseFetch(
        `blend_submissions?id=eq.${encodeURIComponent(submissionId)}&room_code=eq.${encodeURIComponent(existing.room.code)}`,
        {
          method: "PATCH",
          headers: { Prefer: "return=representation" },
          body: JSON.stringify(patch),
        }
      );
      if (!rows?.[0]) return { error: "submission_not_found" };
      if (cleanClient) {
        await upsertRoomMember(existing.room.code, {
          clientId: cleanClient,
          displayName: cleanContributor,
        }).catch(() => {});
      }
      return { submission: toPublicSubmission(rows[0]), editToken: target.edit_token };
    } catch (err) {
      if (err.status === 409 || String(err.body || "").includes("23505")) {
        return { error: "duplicate" };
      }
      throw err;
    }
  }

  const db = await readLocalDb();
  const localTarget = db.submissions.find(
    (s) => s.id === submissionId && s.room_code === existing.room.code
  );
  if (!localTarget) return { error: "submission_not_found" };
  Object.assign(localTarget, patch, { updated_at: new Date().toISOString() });
  await writeLocalDb(db);
  if (cleanClient) {
    await upsertRoomMember(existing.room.code, {
      clientId: cleanClient,
      displayName: cleanContributor,
    }).catch(() => {});
  }
  return { submission: toPublicSubmission(localTarget), editToken: localTarget.edit_token };
}

export async function updateSubmissionTracks(submissionId, playlist) {
  assertStorageConfigured();
  const patch = {
    title: playlist.title,
    thumbnail_url: playlist.thumbnailUrl || null,
    track_count: playlist.trackCount || 0,
    truncated: Boolean(playlist.truncated),
    tracks: playlist.tracks || [],
  };

  if (useSupabase()) {
    const rows = await supabaseFetch(
      `blend_submissions?id=eq.${encodeURIComponent(submissionId)}`,
      {
        method: "PATCH",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify(patch),
      }
    );
    return rows?.[0] ? toPublicSubmission(rows[0]) : null;
  }

  const db = await readLocalDb();
  const target = db.submissions.find((s) => s.id === submissionId);
  if (!target) return null;
  Object.assign(target, patch, { updated_at: new Date().toISOString() });
  await writeLocalDb(db);
  return toPublicSubmission(target);
}

export async function deleteSubmission(code, submissionId, { hostSecret, editToken }) {
  assertStorageConfigured();
  const existing = await getRoomRaw(code);
  if (!existing) return { error: "not_found" };

  const target = existing.submissions.find((s) => s.id === submissionId);
  if (!target) return { error: "submission_not_found" };

  const isHost = Boolean(hostSecret && existing.room.host_secret === hostSecret);
  const isOwner = Boolean(editToken && target.edit_token === editToken);
  if (!isHost && !isOwner) return { error: "forbidden" };

  if (useSupabase()) {
    await supabaseFetch(
      `blend_submissions?id=eq.${encodeURIComponent(submissionId)}&room_code=eq.${encodeURIComponent(existing.room.code)}`,
      { method: "DELETE" }
    );
    return { deleted: true };
  }

  const db = await readLocalDb();
  db.submissions = db.submissions.filter((s) => s.id !== submissionId);
  await writeLocalDb(db);
  return { deleted: true };
}

// =========================================================
// LIVE PARTY SYNC: PRESENCE, SKIP VOTES & HOST PLAYBACK
// =========================================================
const ONLINE_WINDOW_MS = 5 * 60_000;
const HOST_LIVE_WINDOW_MS = 120_000;

export function sanitizeClientId(raw) {
  const clean = String(raw || "").trim().replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 64);
  return clean.length >= 4 ? clean : null;
}

function sanitizeHttpUrl(raw) {
  if (typeof raw !== "string") return null;
  const trimmed = raw.trim().slice(0, 500);
  if (!trimmed) return null;
  try {
    const u = new URL(trimmed);
    if (u.protocol === "http:" || u.protocol === "https:") return u.toString();
  } catch {}
  return null;
}

function sanitizePickers(rawPickers, fallbackSingle = null) {
  const seen = new Set();
  const out = [];
  const push = (val) => {
    if (typeof val !== "string") return;
    const clean = val.trim().slice(0, 40);
    if (!clean) return;
    const key = clean.toLowerCase();
    if (seen.has(key)) return;
    seen.add(key);
    out.push(clean);
  };
  if (Array.isArray(rawPickers)) {
    for (const item of rawPickers) {
      push(item);
      if (out.length >= 8) break;
    }
  }
  if (out.length === 0 && fallbackSingle) {
    push(fallbackSingle);
  }
  return out;
}

export function sanitizeNowPlaying(raw) {
  if (raw === null) return null;
  if (!raw || typeof raw !== "object") return null;
  const trackId = String(raw.trackId || "").trim().slice(0, 120);
  const title = String(raw.title || "").trim().slice(0, 140);
  if (!trackId || !title) return null;

  const artists = String(raw.artists || "").trim().slice(0, 140);
  const durationMs = Number.isFinite(Number(raw.durationMs))
    ? Math.max(0, Math.min(36_000_000, Math.round(Number(raw.durationMs))))
    : 0;
  const positionMs = Number.isFinite(Number(raw.positionMs))
    ? Math.max(0, Math.min(durationMs || 36_000_000, Math.round(Number(raw.positionMs))))
    : 0;
  const source = ["youtube", "spotify", "vimusic"].includes(raw.source) ? raw.source : "youtube";
  const rawPickerName =
    typeof raw.pickerName === "string" && raw.pickerName.trim()
      ? raw.pickerName.trim().slice(0, 40)
      : null;
  const pickers = sanitizePickers(raw.pickers, rawPickerName);
  const pickerName = rawPickerName || pickers[0] || null;

  const upNext = Array.isArray(raw.upNext)
    ? raw.upNext
        .slice(0, 8)
        .map((item) => {
          if (!item || typeof item !== "object") return null;
          const t = String(item.title || "").trim().slice(0, 140);
          if (!t) return null;
          const itemPickerName =
            typeof item.pickerName === "string" && item.pickerName.trim()
              ? item.pickerName.trim().slice(0, 40)
              : null;
          const itemPickers = sanitizePickers(item.pickers, itemPickerName);
          return {
            trackId: String(item.trackId || "").trim().slice(0, 120) || null,
            title: t,
            artists: String(item.artists || "").trim().slice(0, 140),
            thumbnailUrl: sanitizeHttpUrl(item.thumbnailUrl),
            durationMs: Number.isFinite(Number(item.durationMs))
              ? Math.max(0, Math.min(36_000_000, Math.round(Number(item.durationMs))))
              : 0,
            pickers: itemPickers,
          };
        })
        .filter(Boolean)
    : [];

  return {
    trackId,
    title,
    artists,
    thumbnailUrl: sanitizeHttpUrl(raw.thumbnailUrl),
    durationMs,
    positionMs,
    isPlaying: Boolean(raw.isPlaying),
    pickerName,
    pickers,
    source,
    upNext,
    reportedAt: new Date().toISOString(),
  };
}

export function computeSkipThreshold(voterCount) {
  if (voterCount <= 1) return 1;
  return Math.floor(voterCount / 2) + 1;
}

function buildLiveSnapshot(room, submissionMeta, membersRows, voteRows, requestedTrackKey = null) {
  const nowMs = Date.now();
  const serverTime = new Date(nowMs).toISOString();

  const updatedAtRaw = room.now_playing_updated_at ?? room.nowPlayingUpdatedAt ?? null;
  const updatedAtMs = updatedAtRaw ? Date.parse(updatedAtRaw) : 0;
  const rawNowPlaying = room.now_playing ?? room.nowPlaying ?? null;
  const isHostLive = Boolean(
    rawNowPlaying && updatedAtMs && nowMs - updatedAtMs <= HOST_LIVE_WINDOW_MS
  );

  const nowPlaying = isHostLive
    ? {
        ...rawNowPlaying,
        updatedAt: updatedAtRaw,
      }
    : null;

  const activeTrackKey =
    (nowPlaying && nowPlaying.trackId) ||
    (typeof requestedTrackKey === "string" && requestedTrackKey.trim()
      ? requestedTrackKey.trim().slice(0, 160)
      : null);

  const voteByClient = {};
  let skipCount = 0;

  for (const row of voteRows || []) {
    const rowTrack = row.track_key ?? row.trackKey;
    if (!activeTrackKey || rowTrack !== activeTrackKey) continue;
    const cid = row.client_id ?? row.clientId;
    const v = row.vote;
    if (v === "skip") {
      skipCount++;
      voteByClient[cid] = "skip";
    }
  }

  const members = (membersRows || []).map((m) => {
    const lastSeen = m.last_seen_at ?? m.lastSeenAt ?? m.updated_at ?? m.updatedAt;
    const lastSeenMs = lastSeen ? Date.parse(lastSeen) : 0;
    const isOnline = Boolean(lastSeenMs && nowMs - lastSeenMs <= ONLINE_WINDOW_MS);
    const cid = m.client_id ?? m.clientId;
    return {
      clientId: cid,
      displayName: m.display_name ?? m.displayName ?? "Guest",
      isHost: Boolean(m.is_host ?? m.isHost),
      isOnline,
      lastSeenAt: lastSeen || serverTime,
      currentVote: voteByClient[cid] || null,
    };
  });

  const guestCount = members.filter((m) => !m.isHost).length;
  const onlineGuestCount = members.filter((m) => m.isOnline && !m.isHost).length;
  const skipThreshold = computeSkipThreshold(Math.max(guestCount, onlineGuestCount));
  const skipCmdTrackId = room.skip_command_track_id ?? room.skipCommandTrackId ?? null;
  const skipCmdAt = room.skip_command_at ?? room.skipCommandAt ?? null;
  const shouldSkip = Boolean(
    nowPlaying &&
      skipCmdTrackId &&
      skipCmdTrackId === nowPlaying.trackId
  );

  const hostName = room.host_name ?? room.hostName ?? "Host";
  const onlineCount = computeOnlineCount(hostName, members);
  const peopleCount = computePeopleCount({
    hostName,
    submissions: submissionMeta.submissions || [],
    members,
  });
  const rawSyncedPeople = room.synced_people_count ?? room.syncedPeopleCount ?? null;
  const syncedPeopleCount =
    rawSyncedPeople !== null && Number.isFinite(Number(rawSyncedPeople))
      ? Math.max(0, Math.round(Number(rawSyncedPeople)))
      : null;

  return {
    serverTime,
    room: {
      code: room.code,
      name: room.name,
      hostName,
      locked: Boolean(room.locked),
      submissionCount: submissionMeta.count,
      latestSubmissionAt: submissionMeta.latestAt,
      lastSyncedAt: room.last_synced_at ?? room.lastSyncedAt ?? null,
      syncedPeopleCount,
      peopleCount,
    },
    isHostLive,
    nowPlaying,
    skipCommand: shouldSkip
      ? { trackId: skipCmdTrackId, triggeredAt: skipCmdAt }
      : null,
    members,
    onlineCount,
    onlineGuestCount,
    peopleCount,
    votes: {
      trackKey: activeTrackKey,
      skipCount,
      skipThreshold,
      skipTriggered: shouldSkip || (Boolean(activeTrackKey) && skipCount >= skipThreshold),
      byClient: voteByClient,
    },
  };
}

async function fetchLiveParts(code) {
  assertStorageConfigured();
  const cleanCode = String(code || "").trim().toLowerCase();
  if (!/^[a-z0-9]{4,32}$/.test(cleanCode)) return null;

  if (useSupabase()) {
    const enc = encodeURIComponent(cleanCode);
    const [rooms, subMetaRows, members, votes] = await Promise.all([
      supabaseFetch(`blend_rooms?code=eq.${enc}&select=*&limit=1`),
      supabaseFetch(`blend_submissions?room_code=eq.${enc}&select=id,updated_at,contributor_name,client_id&order=updated_at.desc`),
      supabaseFetch(`blend_members?room_code=eq.${enc}&select=*&order=last_seen_at.desc&limit=40`),
      supabaseFetch(`blend_votes?room_code=eq.${enc}&select=*`),
    ]);
    if (!rooms || rooms.length === 0) return null;
    const subList = subMetaRows || [];
    return {
      room: rooms[0],
      submissionMeta: {
        count: subList.length,
        latestAt: subList[0]?.updated_at || null,
        submissions: subList,
      },
      members: members || [],
      votes: votes || [],
    };
  }

  const db = await readLocalDb();
  const room = db.rooms[cleanCode];
  if (!room) return null;
  const subs = db.submissions
    .filter((s) => s.room_code === cleanCode)
    .sort((a, b) => String(b.updated_at || "").localeCompare(String(a.updated_at || "")));
  const members = (db.members || [])
    .filter((m) => m.room_code === cleanCode)
    .sort((a, b) => String(b.last_seen_at || "").localeCompare(String(a.last_seen_at || "")));
  const votes = (db.votes || []).filter((v) => v.room_code === cleanCode);
  return {
    room,
    submissionMeta: {
      count: subs.length,
      latestAt: subs[0]?.updated_at || null,
      submissions: subs,
    },
    members,
    votes,
  };
}

export async function getLiveState(code, { trackKey = null } = {}) {
  const parts = await fetchLiveParts(code);
  if (!parts) return null;
  return buildLiveSnapshot(parts.room, parts.submissionMeta, parts.members, parts.votes, trackKey);
}

export async function upsertRoomMember(
  code,
  { clientId, displayName, isHost = false, hostSecret = null }
) {
  assertStorageConfigured();
  const cleanClient = sanitizeClientId(clientId);
  if (!cleanClient) return { error: "invalid_client_id" };

  const parts = await fetchLiveParts(code);
  if (!parts) return { error: "not_found" };

  const isVerifiedHost = Boolean(
    isHost || (hostSecret && parts.room.host_secret === hostSecret)
  );
  if (cleanClient === "host" && !isVerifiedHost) {
    return { error: "forbidden" };
  }

  const cleanName =
    String(displayName || "").trim().slice(0, 24) ||
    (isVerifiedHost ? parts.room.host_name || "Host" : "Guest");
  const nowIso = new Date().toISOString();

  const existingMember = parts.members.find(
    (m) => (m.client_id ?? m.clientId) === cleanClient
  );

  const row = {
    room_code: parts.room.code,
    client_id: cleanClient,
    display_name: cleanName,
    is_host: Boolean(isVerifiedHost || existingMember?.is_host),
    last_seen_at: nowIso,
  };

  if (useSupabase()) {
    await supabaseFetch("blend_members?on_conflict=room_code,client_id", {
      method: "POST",
      headers: { Prefer: "resolution=merge-duplicates,return=minimal" },
      body: JSON.stringify(row),
    });
  } else {
    const db = await readLocalDb();
    const idx = db.members.findIndex(
      (m) => m.room_code === row.room_code && m.client_id === row.client_id
    );
    if (idx >= 0) {
      db.members[idx] = { ...db.members[idx], ...row, updated_at: nowIso };
    } else {
      db.members.push({ ...row, created_at: nowIso, updated_at: nowIso });
    }
    await writeLocalDb(db);
  }

  const live = await getLiveState(parts.room.code);
  return { live };
}

export async function setRoomVote(
  code,
  { clientId, displayName, trackKey, vote }
) {
  assertStorageConfigured();
  const cleanClient = sanitizeClientId(clientId);
  if (!cleanClient) return { error: "invalid_client_id" };

  const parts = await fetchLiveParts(code);
  if (!parts) return { error: "not_found" };

  // Ensure member presence is up to date
  if (displayName) {
    await upsertRoomMember(parts.room.code, {
      clientId: cleanClient,
      displayName,
    });
  } else {
    const hasMember = parts.members.some((m) => (m.client_id ?? m.clientId) === cleanClient);
    if (hasMember) {
      await upsertRoomMember(parts.room.code, {
        clientId: cleanClient,
        displayName: parts.members.find((m) => (m.client_id ?? m.clientId) === cleanClient)?.display_name || "Guest",
      });
    }
  }

  const nowMs = Date.now();
  const updatedAtRaw = parts.room.now_playing_updated_at ?? null;
  const hostLive = Boolean(
    parts.room.now_playing &&
      updatedAtRaw &&
      nowMs - Date.parse(updatedAtRaw) <= HOST_LIVE_WINDOW_MS
  );
  const resolvedTrackKey =
    (hostLive && parts.room.now_playing?.trackId) ||
    String(trackKey || "").trim().slice(0, 160);

  if (!resolvedTrackKey) return { error: "missing_track_key" };

  const normalizedVote = vote === "skip" ? "skip" : null;
  const nowIso = new Date().toISOString();

  if (useSupabase()) {
    if (!normalizedVote) {
      await supabaseFetch(
        `blend_votes?room_code=eq.${encodeURIComponent(parts.room.code)}&client_id=eq.${encodeURIComponent(cleanClient)}`,
        { method: "DELETE" }
      );
    } else {
      await supabaseFetch("blend_votes?on_conflict=room_code,client_id", {
        method: "POST",
        headers: { Prefer: "resolution=merge-duplicates,return=minimal" },
        body: JSON.stringify({
          room_code: parts.room.code,
          client_id: cleanClient,
          track_key: resolvedTrackKey,
          vote: normalizedVote,
          updated_at: nowIso,
        }),
      });
    }
  } else {
    const db = await readLocalDb();
    db.votes = db.votes.filter(
      (v) => !(v.room_code === parts.room.code && v.client_id === cleanClient)
    );
    if (normalizedVote) {
      db.votes.push({
        room_code: parts.room.code,
        client_id: cleanClient,
        track_key: resolvedTrackKey,
        vote: normalizedVote,
        updated_at: nowIso,
      });
    }
    await writeLocalDb(db);
  }

  // Re-evaluate live state and trigger host skip command if skip threshold is met
  let live = await getLiveState(parts.room.code, { trackKey: resolvedTrackKey });
  if (
    live &&
    live.isHostLive &&
    live.nowPlaying?.trackId === resolvedTrackKey &&
    live.votes.skipCount >= live.votes.skipThreshold &&
    !live.skipCommand
  ) {
    const skipPatch = {
      skip_command_track_id: resolvedTrackKey,
      skip_command_at: new Date().toISOString(),
    };
    if (useSupabase()) {
      await supabaseFetch(
        `blend_rooms?code=eq.${encodeURIComponent(parts.room.code)}`,
        {
          method: "PATCH",
          headers: { Prefer: "return=minimal" },
          body: JSON.stringify(skipPatch),
        }
      );
    } else {
      const db = await readLocalDb();
      Object.assign(db.rooms[parts.room.code], skipPatch);
      await writeLocalDb(db);
    }
    live = await getLiveState(parts.room.code, { trackKey: resolvedTrackKey });
  }

  return { live };
}

export async function updateHostPlayback(
  code,
  hostSecret,
  rawNowPlaying,
  { hostName = undefined } = {}
) {
  assertStorageConfigured();
  const parts = await fetchLiveParts(code);
  if (!parts) return { error: "not_found" };
  if (!hostSecret || parts.room.host_secret !== hostSecret) {
    return { error: "forbidden" };
  }

  const nowIso = new Date().toISOString();
  const sanitized = sanitizeNowPlaying(rawNowPlaying);
  const prevTrackId = parts.room.now_playing?.trackId || null;
  const nextTrackId = sanitized?.trackId || null;
  const cleanHostName =
    typeof hostName === "string" && hostName.trim()
      ? hostName.trim().slice(0, 40)
      : null;

  const patch = {
    now_playing: sanitized,
    now_playing_updated_at: sanitized ? nowIso : null,
  };

  if (cleanHostName && cleanHostName !== (parts.room.host_name || "")) {
    patch.host_name = cleanHostName;
  }

  // Clear skip command once host moves to a different track or stops broadcasting
  if (!sanitized || (nextTrackId && nextTrackId !== prevTrackId)) {
    patch.skip_command_track_id = null;
    patch.skip_command_at = null;
  }

  if (useSupabase()) {
    await supabaseFetch(
      `blend_rooms?code=eq.${encodeURIComponent(parts.room.code)}`,
      {
        method: "PATCH",
        headers: { Prefer: "return=minimal" },
        body: JSON.stringify(patch),
      }
    );
  } else {
    const db = await readLocalDb();
    Object.assign(db.rooms[parts.room.code], patch);
    await writeLocalDb(db);
  }

  // Keep host presence warm while live
  if (sanitized) {
    await upsertRoomMember(parts.room.code, {
      clientId: "host",
      displayName: cleanHostName || parts.room.host_name || "Host",
      isHost: true,
    });
  }

  const live = await getLiveState(parts.room.code);
  return { live };
}
