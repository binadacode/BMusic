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
  const resp = await fetch(`${baseUrl}/rest/v1/${endpoint}`, {
    ...options,
    headers: {
      apikey: key,
      Authorization: `Bearer ${key}`,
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
    };
  } catch {
    return { rooms: {}, submissions: [] };
  }
}

async function writeLocalDb(db) {
  await fs.mkdir(path.dirname(LOCAL_DB_PATH), { recursive: true });
  await fs.writeFile(LOCAL_DB_PATH, JSON.stringify(db, null, 2), "utf8");
}

function toPublicRoom(room, submissions = []) {
  return {
    code: room.code,
    name: room.name,
    hostName: room.host_name ?? room.hostName ?? "Host",
    locked: Boolean(room.locked),
    createdAt: room.created_at ?? room.createdAt,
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
    const room = rows[0];
    return { ...toPublicRoom(room, []), hostSecret };
  }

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
  return { ...toPublicRoom(room, []), hostSecret };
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

export async function getRoomPublic(code) {
  const result = await getRoomRaw(code);
  if (!result) return null;
  return toPublicRoom(result.room, result.submissions);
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

  if (Object.keys(updates).length === 0) {
    return { room: toPublicRoom(existing.room, existing.submissions) };
  }

  if (useSupabase()) {
    const rows = await supabaseFetch(
      `blend_rooms?code=eq.${encodeURIComponent(existing.room.code)}`,
      {
        method: "PATCH",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify(updates),
      }
    );
    return { room: toPublicRoom(rows[0], existing.submissions) };
  }

  const db = await readLocalDb();
  Object.assign(db.rooms[existing.room.code], updates);
  await writeLocalDb(db);
  return { room: toPublicRoom(db.rooms[existing.room.code], existing.submissions) };
}

export async function addSubmission(code, { contributorName, playlist }) {
  assertStorageConfigured();
  const existing = await getRoomRaw(code);
  if (!existing) return { error: "not_found" };
  if (existing.room.locked) return { error: "locked" };

  const cleanContributor = String(contributorName || "").trim().slice(0, 40);
  if (!cleanContributor) return { error: "invalid_contributor" };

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
    edit_token: editToken,
  };

  if (useSupabase()) {
    try {
      const inserted = await supabaseFetch("blend_submissions", {
        method: "POST",
        headers: { Prefer: "return=representation" },
        body: JSON.stringify(row),
      });
      return { submission: toPublicSubmission(inserted[0]), editToken };
    } catch (err) {
      if (err.status === 409 || String(err.body || "").includes("23505")) {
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
  return { submission: toPublicSubmission(created), editToken };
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
