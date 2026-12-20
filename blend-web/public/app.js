import {
  DANCE_STYLES,
  DEFAULT_AVATAR,
  HAIR_COLORS,
  PANTS_COLORS,
  PROPS_MAP,
  SHOE_COLORS,
  SKIN_TONES,
  TOP_COLORS,
  createDeterministicAvatar,
  createRandomAvatar,
  loadSavedAvatar,
  renderAvatarOptionPreview,
  renderAvatarRigInner,
  saveAvatarConfig,
} from "./avatar.js?v=live7";

const STORAGE_THEME = "vimusic_blend_theme_v2";
const STORAGE_NAME = "vimusic_blend_contributor_name";
const STORAGE_TOKENS = "vimusic_blend_edit_tokens";
const STORAGE_CLIENT_ID = "vimusic_blend_client_id";

const homeView = document.getElementById("home-view");
const roomFlow = document.getElementById("room-flow");
const errorView = document.getElementById("error-view");
const themeColorMeta = document.getElementById("theme-color-meta");
const toastEl = document.getElementById("toast");

const ICON_SUN = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41"/></svg>`;
const ICON_MOON = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/></svg>`;
const ICON_RADIO_ON = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="4.5" fill="currentColor" stroke="none"/></svg>`;
const ICON_RADIO_OFF = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="12" cy="12" r="9"/></svg>`;
const ICON_TRASH = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="3 6 5 6 21 6"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/><path d="M10 11v6M14 11v6"/><path d="M9 6V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2"/></svg>`;
const ICON_SWAP = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="17 1 21 5 17 9"/><path d="M3 11V9a4 4 0 0 1 4-4h14"/><polyline points="7 23 3 19 7 15"/><path d="M21 13v2a4 4 0 0 1-4 4H3"/></svg>`;

let toastTimer = null;
function showToast(message) {
  toastEl.textContent = message;
  toastEl.classList.remove("hidden");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => toastEl.classList.add("hidden"), 2800);
}

function escapeHtml(text) {
  return String(text ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function formatDuration(ms) {
  if (!Number.isFinite(ms) || ms <= 0) return "";
  const totalSec = Math.round(ms / 1000);
  const mins = Math.floor(totalSec / 60);
  const secs = totalSec % 60;
  return `${mins}:${String(secs).padStart(2, "0")}`;
}

function getInitial(name) {
  const clean = String(name || "?").trim();
  return clean ? clean.charAt(0).toUpperCase() : "?";
}

function normalizeTrackKey(title, artists) {
  return `${String(title || "").toLowerCase().replace(/[^a-z0-9]+/g, " ").trim()}|${String(artists || "").toLowerCase().split(",")[0].replace(/[^a-z0-9]+/g, " ").trim()}`;
}

function applyTheme(theme) {
  const normalized = theme === "dark" ? "dark" : "light";
  document.documentElement.setAttribute("data-theme", normalized);
  if (themeColorMeta) {
    themeColorMeta.setAttribute("content", normalized === "dark" ? "#131411" : "#FCF9F4");
  }
  document.querySelectorAll(".theme-toggle-btn").forEach((btn) => {
    btn.innerHTML = normalized === "dark" ? ICON_SUN : ICON_MOON;
  });
  try {
    localStorage.setItem(STORAGE_THEME, normalized);
  } catch {}
}

function initTheme() {
  let saved = "light";
  try {
    saved = localStorage.getItem(STORAGE_THEME) || "light";
  } catch {}
  applyTheme(saved);

  document.querySelectorAll(".theme-toggle-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      const current = document.documentElement.getAttribute("data-theme");
      applyTheme(current === "dark" ? "light" : "dark");
    });
  });
}

function getEditTokens() {
  try {
    return JSON.parse(localStorage.getItem(STORAGE_TOKENS) || "{}");
  } catch {
    return {};
  }
}

function saveEditToken(submissionId, token) {
  const tokens = getEditTokens();
  tokens[submissionId] = token;
  localStorage.setItem(STORAGE_TOKENS, JSON.stringify(tokens));
}

function removeEditToken(submissionId) {
  const tokens = getEditTokens();
  if (tokens[submissionId]) {
    delete tokens[submissionId];
    localStorage.setItem(STORAGE_TOKENS, JSON.stringify(tokens));
  }
}

function getSavedName() {
  return localStorage.getItem(STORAGE_NAME) || "";
}

function saveName(name) {
  localStorage.setItem(STORAGE_NAME, name);
}

function getClientId() {
  try {
    let id = localStorage.getItem(STORAGE_CLIENT_ID);
    if (id && /^[a-zA-Z0-9_-]{6,64}$/.test(id)) return id;
    const raw =
      typeof crypto !== "undefined" && crypto.randomUUID
        ? crypto.randomUUID().replace(/-/g, "").slice(0, 16)
        : `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 10)}`;
    id = `g_${raw}`;
    localStorage.setItem(STORAGE_CLIENT_ID, id);
    return id;
  } catch {
    return `g_${Math.random().toString(36).slice(2, 12)}`;
  }
}

async function apiRequest(path, options = {}) {
  const resp = await fetch(path, {
    ...options,
    headers: {
      "Content-Type": "application/json",
      ...(options.headers || {}),
    },
  });
  const data = await resp.json().catch(() => ({}));
  if (!resp.ok) {
    const err = new Error(data.error || `Request failed (${resp.status})`);
    err.status = resp.status;
    err.data = data;
    throw err;
  }
  return data;
}

function extractCodeFromInput(input) {
  const trimmed = input.trim();
  const match = trimmed.match(/\/b\/([a-zA-Z0-9_-]+)/);
  if (match) return match[1].toLowerCase();
  return trimmed.toLowerCase();
}

function detectLinkIntent(rawUrl) {
  const val = String(rawUrl || "").trim();
  if (!val) return { platform: null, likedSongs: false };

  if (/^spotify:playlist:/i.test(val)) {
    return { platform: "spotify", likedSongs: false };
  }

  let parsed;
  try {
    parsed = new URL(val);
  } catch {
    return { platform: null, likedSongs: false };
  }

  const host = parsed.hostname.toLowerCase();
  if (
    host === "open.spotify.com" ||
    host === "play.spotify.com" ||
    host === "spotify.link" ||
    host === "spoti.fi"
  ) {
    const isLiked = /\/collection\/tracks/i.test(parsed.pathname);
    return { platform: "spotify", likedSongs: isLiked };
  }

  if (
    host === "music.youtube.com" ||
    host === "www.youtube.com" ||
    host === "youtube.com" ||
    host === "m.youtube.com" ||
    host === "youtu.be"
  ) {
    const list = (parsed.searchParams.get("list") || "").toUpperCase();
    const isLiked = list === "LM" || list === "LL" || list === "WL";
    return { platform: "youtube", likedSongs: isLiked };
  }

  return { platform: null, likedSongs: false };
}

// =========================================================
// LANDING / HOME VIEW (/)
// =========================================================
function initHome() {
  homeView.classList.remove("hidden");

  const createForm = document.getElementById("create-blend-form");
  const createBtn = document.getElementById("create-submit");
  const createName = document.getElementById("create-name");
  const createHost = document.getElementById("create-host");
  if (getSavedName()) createHost.value = getSavedName();

  createForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const name = createName.value.trim();
    const hostName = createHost.value.trim() || "Host";
    if (!name) return;

    createBtn.disabled = true;
    createBtn.textContent = "Creating...";
    try {
      saveName(hostName);
      const room = await apiRequest("/api/blends", {
        method: "POST",
        body: JSON.stringify({ name, hostName }),
      });
      window.location.href = `/b/${encodeURIComponent(room.code)}`;
    } catch (err) {
      showToast(err.message);
      createBtn.disabled = false;
      createBtn.textContent = "Create Blend Room";
    }
  });

  const joinForm = document.getElementById("join-blend-form");
  const joinInput = document.getElementById("join-code");
  joinForm.addEventListener("submit", (e) => {
    e.preventDefault();
    const code = extractCodeFromInput(joinInput.value);
    if (!code) return;
    window.location.href = `/b/${encodeURIComponent(code)}`;
  });
}

// =========================================================
// ROOM FLOW (/b/<code>) — 5 Stitch Screens
// =========================================================
async function initRoom(code) {
  roomFlow.classList.remove("hidden");

  const screens = {
    connect: document.getElementById("screen-connect"),
    spotify: document.getElementById("screen-add-spotify"),
    youtube: document.getElementById("screen-add-youtube"),
    live: document.getElementById("screen-live-room"),
    avatar: document.getElementById("screen-customize-avatar"),
  };

  const roomBackBtn = document.getElementById("room-back-btn");
  const roomCodePill = document.getElementById("room-code-pill");
  const roomCodeText = document.getElementById("room-code-text");
  const roomGuestsText = document.getElementById("room-guests-text");

  // Connect screen elements
  const connectRoomTitle = document.getElementById("connect-room-title");
  const connectRoomSubtitle = document.getElementById("connect-room-subtitle");
  const connectGuestAvatars = document.getElementById("connect-guest-avatars");
  const connectLockedBanner = document.getElementById("connect-locked-banner");
  const connectReplacingBanner = document.getElementById("connect-replacing-banner");
  const connectServiceList = document.getElementById("connect-service-list");
  const connectContinueBtn = document.getElementById("connect-continue-btn");
  const connectOpenLiveBtn = document.getElementById("connect-open-live-btn");

  const serviceCards = {
    spotify: {
      card: document.getElementById("card-spotify"),
      badge: document.getElementById("spotify-status-badge"),
      meta: document.getElementById("spotify-meta"),
      btn: document.getElementById("btn-select-spotify"),
      label: "Spotify",
    },
    youtube: {
      card: document.getElementById("card-youtube"),
      badge: document.getElementById("youtube-status-badge"),
      meta: document.getElementById("youtube-meta"),
      btn: document.getElementById("btn-select-youtube"),
      label: "YouTube Music",
    },
  };

  // Add Playlist form configs (Spotify + YouTube Music)
  const paths = {
    spotify: {
      heading: document.getElementById("sp-heading"),
      replacingBanner: document.getElementById("sp-replacing-banner"),
      form: document.getElementById("sp-form"),
      nameInput: document.getElementById("sp-name"),
      urlInput: document.getElementById("sp-url"),
      previewBox: document.getElementById("sp-preview"),
      errorBox: document.getElementById("sp-error"),
      submitBtn: document.getElementById("sp-submit"),
      likedGuide: document.getElementById("sp-liked-guide"),
      label: "Spotify",
      previewTimer: null,
      lastPreviewedUrl: "",
    },
    youtube: {
      heading: document.getElementById("yt-heading"),
      replacingBanner: document.getElementById("yt-replacing-banner"),
      form: document.getElementById("yt-form"),
      nameInput: document.getElementById("yt-name"),
      urlInput: document.getElementById("yt-url"),
      previewBox: document.getElementById("yt-preview"),
      errorBox: document.getElementById("yt-error"),
      submitBtn: document.getElementById("yt-submit"),
      likedGuide: document.getElementById("yt-liked-guide"),
      label: "YouTube Music",
      previewTimer: null,
      lastPreviewedUrl: "",
    },
  };

  // Live Room elements
  const liveRoomTitle = document.getElementById("live-room-title");
  const liveRoomSubtitle = document.getElementById("live-room-subtitle");
  const openAvatarBtn = document.getElementById("open-avatar-btn");
  const npPickerAvatars = document.getElementById("np-picker-avatars");
  const npPickerLabel = document.getElementById("np-picker-label");
  const npSourcePill = document.getElementById("np-source-pill");
  const npArt = document.getElementById("np-art");
  const npTrackTitle = document.getElementById("np-track-title");
  const npTrackArtist = document.getElementById("np-track-artist");
  const npProgressFill = document.getElementById("np-progress-fill");
  const npTimeElapsed = document.getElementById("np-time-elapsed");
  const npTimeTotal = document.getElementById("np-time-total");
  const btnCheer = document.getElementById("btn-cheer");
  const btnSkip = document.getElementById("btn-skip");
  const cheerLabel = document.getElementById("cheer-label");
  const skipLabel = document.getElementById("skip-label");
  const tabUpNext = document.getElementById("tab-up-next");
  const tabPlaylists = document.getElementById("tab-playlists");
  const queueSummaryLabel = document.getElementById("queue-summary-label");
  const upNextList = document.getElementById("up-next-list");
  const playlistsList = document.getElementById("playlists-list");
  const liveAddPlaylistBtn = document.getElementById("live-add-playlist-btn");
  const liveAddPlaylistIcon = document.getElementById("live-add-playlist-icon");
  const liveAddPlaylistLabel = document.getElementById("live-add-playlist-label");

  // Customize Avatar elements
  const avatarRandomizeBtn = document.getElementById("avatar-randomize-btn");
  const previewVibePill = document.getElementById("preview-vibe-pill");
  const previewPedestal = document.getElementById("preview-pedestal");
  const previewAvatarAnim = document.getElementById("preview-avatar-anim");
  const clayRig = document.getElementById("clay-rig");
  const previewPropFloat = document.getElementById("preview-prop-float");
  const previewPropSvg = document.getElementById("preview-prop-svg");
  const previewShadow = document.getElementById("preview-shadow");
  const previewName = document.getElementById("preview-name");
  const partControls = document.getElementById("part-controls");
  const saveAvatarBtn = document.getElementById("save-avatar-btn");

  // App state
  const myClientId = getClientId();
  let currentRoom = null;
  let currentScreen = "connect";
  let selectedService = "spotify";
  let liveSubTab = "up-next";
  let mixedQueue = [];
  let sharedMatchCount = 0;
  let nowPlayingIndex = 0;

  // Live synced party state from /api/blends/<code>/live
  let liveState = null;
  let liveSyncedAtMs = Date.now();
  let lastSubmissionSig = "";
  let lastSkipNotifiedTrackId = null;
  let voteRequestInFlight = false;
  let myLocalVote = null; // "cheer" | "skip" | null (optimistic override)
  let myLocalVoteTrackKey = null;

  let myAvatar = loadSavedAvatar();
  let avatarDraft = { ...myAvatar };
  let activeAvatarTab = "head";

  // Keep saved name synced across inputs and avatar
  const savedName = getSavedName();
  if (savedName) {
    paths.spotify.nameInput.value = savedName;
    paths.youtube.nameInput.value = savedName;
    if (myAvatar.name === "You") {
      myAvatar.name = savedName.slice(0, 12);
      avatarDraft.name = myAvatar.name;
    }
  }
  paths.spotify.nameInput.addEventListener("input", () => {
    paths.youtube.nameInput.value = paths.spotify.nameInput.value;
  });
  paths.youtube.nameInput.addEventListener("input", () => {
    paths.spotify.nameInput.value = paths.youtube.nameInput.value;
  });

  function showScreen(name, { updateHash = true } = {}) {
    if (!screens[name]) name = "connect";
    currentScreen = name;
    for (const [key, el] of Object.entries(screens)) {
      el.classList.toggle("hidden", key !== name);
    }
    if (updateHash) {
      const targetHash = `#${name}`;
      if (window.location.hash !== targetHash) {
        history.pushState({ screen: name }, "", `${window.location.pathname}${targetHash}`);
      }
    }
    if (name === "avatar") {
      avatarDraft = { ...myAvatar };
      renderAvatarStudio();
    } else if (name === "live") {
      renderLiveRoom();
    }
    window.scrollTo({ top: 0, behavior: "instant" });
  }

  window.addEventListener("popstate", () => {
    const hash = window.location.hash.replace(/^#/, "");
    showScreen(screens[hash] ? hash : "connect", { updateHash: false });
  });

  roomBackBtn.addEventListener("click", () => {
    if (currentScreen === "spotify" || currentScreen === "youtube") {
      showScreen("connect");
    } else if (currentScreen === "avatar") {
      showScreen("live");
    } else if (currentScreen === "live") {
      showScreen("connect");
    } else {
      window.location.href = "/";
    }
  });

  // Share / Copy Invite Link (no QR screen needed)
  async function shareRoomLink() {
    const roomUrl = `${window.location.origin}/b/${encodeURIComponent(code)}`;
    const roomName = currentRoom?.name || "ViMusic Blend";
    if (navigator.share) {
      try {
        await navigator.share({
          title: `${roomName} — ViMusic Blend`,
          text: `Drop your Spotify or YouTube Music playlist into ${roomName}!`,
          url: roomUrl,
        });
        return;
      } catch (err) {
        if (err?.name === "AbortError") return;
      }
    }
    try {
      await navigator.clipboard.writeText(roomUrl);
      showToast("Invite link copied!");
    } catch {
      showToast(`Share: ${roomUrl}`);
    }
  }

  document.querySelectorAll(".invite-share-btn").forEach((btn) => {
    btn.addEventListener("click", shareRoomLink);
  });

  roomCodePill.addEventListener("click", shareRoomLink);

  function getMySubmission(room = currentRoom) {
    if (!room || !Array.isArray(room.submissions)) return null;
    if (room.mySubmissionId) {
      const byClient = room.submissions.find((s) => s.id === room.mySubmissionId);
      if (byClient) return byClient;
    }
    const tokens = getEditTokens();
    for (let i = room.submissions.length - 1; i >= 0; i--) {
      const sub = room.submissions[i];
      if (tokens[sub.id]) return sub;
    }
    return null;
  }

  function updatePlaylistActionUi() {
    if (!currentRoom) return;
    const mySub = getMySubmission(currentRoom);
    const hasSub = Boolean(mySub);

    // Live Room primary CTA: Change Playlist
    liveAddPlaylistIcon.innerHTML = ICON_SWAP;
    liveAddPlaylistLabel.textContent = "Change Playlist";
    liveAddPlaylistBtn.disabled = Boolean(currentRoom.locked);

    // Connect screen banner & Continue CTA
    if (hasSub) {
      const srcLabel = mySub.source === "spotify" ? "Spotify" : "YouTube Music";
      connectReplacingBanner.textContent = `Your current playlist: "${mySub.title}" (${srcLabel}). Pick a service below to change it.`;
      connectReplacingBanner.classList.remove("hidden");
      connectContinueBtn.textContent =
        selectedService === "spotify" ? "Change with Spotify" : "Change with YouTube Music";
    } else {
      connectReplacingBanner.classList.add("hidden");
      connectContinueBtn.textContent =
        selectedService === "spotify" ? "Continue with Spotify" : "Continue with YouTube Music";
    }

    // Spotify & YouTube Music form headings, banners, and submit buttons
    for (const key of ["spotify", "youtube"]) {
      const p = paths[key];
      const serviceLabel = p.label;
      if (hasSub) {
        p.heading.textContent = `Change ${serviceLabel} Playlist`;
        p.replacingBanner.textContent = `Replacing your current playlist: "${mySub.title}"`;
        p.replacingBanner.classList.remove("hidden");
        p.submitBtn.textContent = "Change Playlist";
        if (!p.nameInput.value.trim() && mySub.contributorName) {
          p.nameInput.value = mySub.contributorName;
        }
      } else {
        p.heading.textContent = `Add ${serviceLabel} Playlist`;
        p.replacingBanner.classList.add("hidden");
        p.submitBtn.textContent = `Add to ${currentRoom.name}`;
      }
    }
  }

  // =========================================================
  // SCREEN 1: BLEND CONNECT (Single-choice Spotify vs YT Music)
  // =========================================================
  function selectService(service) {
    selectedService = service === "youtube" ? "youtube" : "spotify";
    for (const key of ["spotify", "youtube"]) {
      const s = serviceCards[key];
      const isSelected = key === selectedService;
      s.card.setAttribute("data-selected", String(isSelected));
      s.btn.setAttribute("aria-checked", String(isSelected));
      s.badge.className = isSelected ? "pill pill-secondary" : "pill pill-neutral-soft";
      s.badge.textContent = isSelected ? "Selected" : "1 option only";
      s.btn.querySelector(".radio-icon").innerHTML = isSelected ? ICON_RADIO_ON : ICON_RADIO_OFF;
      s.btn.querySelector(".radio-label").textContent = isSelected
        ? "Selected"
        : `Select ${s.label}`;
    }
    const hasSub = Boolean(getMySubmission(currentRoom));
    connectContinueBtn.textContent = hasSub
      ? selectedService === "spotify"
        ? "Change with Spotify"
        : "Change with YouTube Music"
      : selectedService === "spotify"
      ? "Continue with Spotify"
      : "Continue with YouTube Music";
  }

  serviceCards.spotify.card.addEventListener("click", () => selectService("spotify"));
  serviceCards.youtube.card.addEventListener("click", () => selectService("youtube"));
  connectContinueBtn.addEventListener("click", () => {
    if (currentRoom?.locked) return;
    showScreen(selectedService);
    setTimeout(() => paths[selectedService].urlInput.focus(), 60);
  });
  connectOpenLiveBtn.addEventListener("click", () => showScreen("live"));
  selectService("spotify");

  // =========================================================
  // SCREENS 2A & 2B: ADD SPOTIFY / YOUTUBE MUSIC PLAYLIST
  // =========================================================
  function highlightLikedGuide(platform) {
    const guide = paths[platform].likedGuide;
    guide.open = true;
    guide.classList.add("is-highlighted");
    setTimeout(() => guide.classList.remove("is-highlighted"), 2600);
  }

  document.querySelectorAll("[data-paste-for]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const targetId = btn.getAttribute("data-paste-for");
      const input = document.getElementById(targetId);
      if (!input) return;
      try {
        const text = await navigator.clipboard.readText();
        if (text && text.trim()) {
          input.value = text.trim();
          input.dispatchEvent(new Event("input", { bubbles: true }));
          input.focus();
        } else {
          showToast("Clipboard is empty");
        }
      } catch {
        input.focus();
        showToast("Tap and hold the field to paste");
      }
    });
  });

  function renderPreviewCard(container, playlist) {
    const isSpotify = playlist.source === "spotify";
    const typeLabel = isSpotify ? "Public playlist" : "Public / unlisted playlist";
    const countLabel =
      playlist.trackCount > 0
        ? `${playlist.trackCount}${playlist.truncated ? "+" : ""} tracks`
        : "Full playlist synced on host";

    const samples = Array.isArray(playlist.sampleTracks) ? playlist.sampleTracks.slice(0, 3) : [];
    const tracksHtml =
      samples.length > 0
        ? `<ul class="preview-tracks">${samples
            .map((t) => {
              const label = t.artists ? `${t.artists} — ${t.title}` : t.title;
              const dur = formatDuration(t.durationMs);
              return `<li class="preview-track-row"><span class="preview-track-name">${escapeHtml(label)}</span>${dur ? `<span class="mono-sm" style="color: var(--on-surface-variant);">${escapeHtml(dur)}</span>` : ""}</li>`;
            })
            .join("")}</ul>`
        : "";

    container.classList.remove("hidden");
    container.innerHTML = `
      <div class="preview-head">
        <div style="min-width: 0;">
          <div class="card-title" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(playlist.title)}</div>
          <div class="label-sm" style="color: var(--on-surface-variant); margin-top: 2px;">${escapeHtml(typeLabel)} · ${escapeHtml(countLabel)}</div>
        </div>
        <span class="pill pill-secondary" style="padding: 3px 10px;">Ready</span>
      </div>
      ${tracksHtml}
    `;
  }

  function schedulePreview(platform, val) {
    const p = paths[platform];
    clearTimeout(p.previewTimer);
    p.errorBox.classList.add("hidden");

    if (!val || val.length < 12) {
      p.previewBox.classList.add("hidden");
      p.lastPreviewedUrl = "";
      return;
    }

    const intent = detectLinkIntent(val);
    if (intent.platform && intent.platform !== platform) {
      const target = intent.platform;
      p.urlInput.value = "";
      p.previewBox.classList.add("hidden");
      p.lastPreviewedUrl = "";
      selectService(target);
      showScreen(target);
      paths[target].urlInput.value = val;
      showToast(`Detected ${paths[target].label} link — switched path`);
      schedulePreview(target, val);
      return;
    }

    if (intent.likedSongs) {
      p.previewBox.classList.add("hidden");
      p.errorBox.textContent =
        platform === "youtube"
          ? "YouTube's Liked Music playlist is private. Follow the quick steps below to save it as an Unlisted playlist."
          : "Spotify's Liked Songs library is private. Follow the quick steps below to copy it to a public playlist.";
      p.errorBox.classList.remove("hidden");
      highlightLikedGuide(platform);
      return;
    }

    p.previewTimer = setTimeout(async () => {
      if (val === p.lastPreviewedUrl) return;
      p.lastPreviewedUrl = val;
      p.previewBox.classList.remove("hidden");
      p.previewBox.innerHTML = `<div class="preview-loading"><span class="spinner" aria-hidden="true"></span><span>Checking playlist link...</span></div>`;

      try {
        const { playlist } = await apiRequest("/api/preview", {
          method: "POST",
          body: JSON.stringify({ url: val }),
        });

        if (playlist.source && playlist.source !== platform && paths[playlist.source]) {
          const target = playlist.source;
          p.urlInput.value = "";
          p.previewBox.classList.add("hidden");
          p.lastPreviewedUrl = "";
          selectService(target);
          showScreen(target);
          paths[target].urlInput.value = val;
          paths[target].lastPreviewedUrl = val;
          showToast(`Detected ${paths[target].label} link — switched path`);
          renderPreviewCard(paths[target].previewBox, playlist);
          return;
        }

        renderPreviewCard(p.previewBox, playlist);
      } catch (err) {
        p.previewBox.classList.add("hidden");
        p.errorBox.textContent = err.message;
        p.errorBox.classList.remove("hidden");
      }
    }, 400);
  }

  for (const platform of ["spotify", "youtube"]) {
    const p = paths[platform];
    p.urlInput.addEventListener("input", () => {
      schedulePreview(platform, p.urlInput.value.trim());
    });

    p.form.addEventListener("submit", async (e) => {
      e.preventDefault();
      if (!currentRoom || currentRoom.locked) return;

      const contributorName = p.nameInput.value.trim();
      const playlistUrl = p.urlInput.value.trim();
      if (!contributorName || !playlistUrl) return;

      const intent = detectLinkIntent(playlistUrl);
      if (intent.likedSongs) {
        p.errorBox.textContent =
          platform === "youtube"
            ? "YouTube's Liked Music playlist is private. Save it as an Unlisted playlist first."
            : "Spotify's Liked Songs library is private. Copy it into a public playlist first.";
        p.errorBox.classList.remove("hidden");
        highlightLikedGuide(platform);
        return;
      }

      p.errorBox.classList.add("hidden");
      p.submitBtn.disabled = true;
      const existingSub = getMySubmission(currentRoom);
      const isReplacing = Boolean(existingSub);
      p.submitBtn.textContent = isReplacing ? "Changing playlist..." : "Adding playlist...";

      try {
        saveName(contributorName);
        if (myAvatar.name === "You") {
          myAvatar.name = contributorName.slice(0, 12);
          saveAvatarConfig(myAvatar);
        }

        let data;
        if (isReplacing) {
          const token = getEditTokens()[existingSub.id] || "";
          data = await apiRequest(
            `/api/blends/${encodeURIComponent(code)}/submissions/${encodeURIComponent(existingSub.id)}`,
            {
              method: "PUT",
              headers: {
                ...(token ? { "X-Edit-Token": token } : {}),
                "X-Client-Id": myClientId,
              },
              body: JSON.stringify({ contributorName, playlistUrl, clientId: myClientId }),
            }
          );
        } else {
          data = await apiRequest(`/api/blends/${encodeURIComponent(code)}/submissions`, {
            method: "POST",
            headers: { "X-Client-Id": myClientId },
            body: JSON.stringify({ contributorName, playlistUrl, clientId: myClientId }),
          });
        }

        if (data.submission?.id && data.editToken) {
          saveEditToken(data.submission.id, data.editToken);
        }
        p.urlInput.value = "";
        p.lastPreviewedUrl = "";
        p.previewBox.classList.add("hidden");
        await loadRoom();
        syncPresence({ includeAvatar: true });
        showToast(
          isReplacing
            ? `Changed playlist to "${data.submission.title}"!`
            : `Added "${data.submission.title}" to ${currentRoom.name}!`
        );
        showScreen("live");
      } catch (err) {
        if (err?.data?.code === "already_submitted") {
          await loadRoom({ silent: true });
        }
        p.errorBox.textContent = err.message;
        p.errorBox.classList.remove("hidden");
      } finally {
        p.submitBtn.disabled = false;
        updatePlaylistActionUi();
      }
    });
  }

  // =========================================================
  // ROOM DATA, QUEUE MIXING & LIVE ROOM RENDERING
  // =========================================================
  function getUniqueGuests(room) {
    const names = [];
    const seen = new Set();
    const pushName = (raw) => {
      const clean = String(raw || "").trim();
      if (!clean) return;
      const key = clean.toLowerCase();
      if (seen.has(key)) return;
      seen.add(key);
      names.push(clean);
    };
    pushName(room.hostName || "Host");
    for (const sub of room.submissions || []) {
      pushName(sub.contributorName);
    }
    return names;
  }

  function buildMixedQueue(room) {
    const byKey = new Map();
    const contributorBuckets = [];

    for (const sub of room.submissions || []) {
      const tracks = Array.isArray(sub.tracks) ? sub.tracks : [];
      if (tracks.length === 0) continue;
      const bucket = [];
      for (const t of tracks) {
        const key = normalizeTrackKey(t.title, t.artists);
        if (!byKey.has(key)) {
          byKey.set(key, {
            title: t.title,
            artists: t.artists || "",
            durationMs: t.durationMs || 210000,
            contributors: new Set([sub.contributorName]),
            picker: sub.contributorName,
            source: sub.source,
            thumbnailUrl: sub.thumbnailUrl || null,
          });
        } else {
          byKey.get(key).contributors.add(sub.contributorName);
        }
        bucket.push(key);
      }
      contributorBuckets.push(bucket);
    }

    const shared = [];
    const seenOut = new Set();
    for (const [key, item] of byKey.entries()) {
      if (item.contributors.size >= 2) {
        shared.push({ ...item, isMatch: true, matchCount: item.contributors.size });
        seenOut.add(key);
      }
    }

    const interleaved = [];
    const maxLen = contributorBuckets.reduce((m, b) => Math.max(m, b.length), 0);
    for (let i = 0; i < maxLen; i++) {
      for (const bucket of contributorBuckets) {
        const key = bucket[i];
        if (!key || seenOut.has(key)) continue;
        seenOut.add(key);
        const item = byKey.get(key);
        interleaved.push({ ...item, isMatch: false, matchCount: 1 });
      }
    }

    return {
      queue: [...shared, ...interleaved],
      sharedCount: shared.length,
    };
  }

  function getActiveTrackKey() {
    if (liveState?.isHostLive && liveState.nowPlaying?.trackId) {
      return liveState.nowPlaying.trackId;
    }
    const previewTrack = mixedQueue[nowPlayingIndex];
    if (previewTrack) {
      return `preview:${normalizeTrackKey(previewTrack.title, previewTrack.artists)}`;
    }
    return `room:${code}`;
  }

  function getMyCurrentVote() {
    const activeKey = getActiveTrackKey();
    if (myLocalVoteTrackKey === activeKey && myLocalVote !== undefined) {
      return myLocalVote;
    }
    if (liveState?.votes?.trackKey === activeKey) {
      return liveState.votes.byClient?.[myClientId] || null;
    }
    return null;
  }

  function findMatchingMixedTrack(title, artists) {
    const key = normalizeTrackKey(title, artists);
    return mixedQueue.find((t) => normalizeTrackKey(t.title, t.artists) === key) || null;
  }

  function getMyDisplayName() {
    return (myAvatar.name && myAvatar.name !== "You" ? myAvatar.name : getSavedName() || "You")
      .trim()
      .slice(0, 24) || "You";
  }

  let miniAvatarCounter = 0;

  function isMyPersonName(name) {
    const clean = String(name || "").trim().toLowerCase();
    if (!clean) return false;
    const candidates = [
      myAvatar.name && myAvatar.name !== "You" ? myAvatar.name : "",
      getSavedName(),
      getMySubmission(currentRoom)?.contributorName,
    ]
      .map((v) => String(v || "").trim().toLowerCase())
      .filter((v) => v && v !== "you");
    return candidates.includes(clean);
  }

  function resolveAvatarForPerson(name) {
    const clean = String(name || "Guest").trim() || "Guest";
    const key = clean.toLowerCase();

    if (isMyPersonName(clean)) {
      return { ...DEFAULT_AVATAR, ...myAvatar, name: clean };
    }

    const members = Array.isArray(liveState?.members) ? liveState.members : [];
    const hostKey = String(currentRoom?.hostName || "Host").trim().toLowerCase();

    const byName = members.find(
      (m) =>
        String(m.displayName || "").trim().toLowerCase() === key &&
        m.avatar &&
        Object.keys(m.avatar).length > 0
    );
    if (byName) {
      return { ...DEFAULT_AVATAR, ...byName.avatar, name: clean };
    }

    if (key === hostKey) {
      const hostMember = members.find(
        (m) => m.isHost && m.avatar && Object.keys(m.avatar).length > 0
      );
      if (hostMember) {
        return { ...DEFAULT_AVATAR, ...hostMember.avatar, name: clean };
      }
    }

    return createDeterministicAvatar(clean);
  }

  function dedupePickers(rawList, fallbackName) {
    const seen = new Set();
    const out = [];
    for (const item of rawList || []) {
      const clean = String(item || "").trim();
      if (!clean) continue;
      const key = clean.toLowerCase();
      if (seen.has(key)) continue;
      seen.add(key);
      out.push(clean);
    }
    if (out.length === 0 && fallbackName) {
      out.push(String(fallbackName).trim() || "Host");
    }
    return out;
  }

  function resolveTrackPickers(rawPickers, rawPickerName, matchedTrack, fallbackHost) {
    const merged = [];
    if (Array.isArray(rawPickers)) {
      for (const p of rawPickers) merged.push(p);
    }
    if (rawPickerName) {
      merged.push(rawPickerName);
    }
    if (matchedTrack?.contributors) {
      for (const c of matchedTrack.contributors) merged.push(c);
    } else if (matchedTrack?.picker) {
      merged.push(matchedTrack.picker);
    }
    return dedupePickers(merged, fallbackHost || currentRoom?.hostName || "Host");
  }

  function formatPickersText(pickers) {
    const names = (pickers || []).map((n) => (isMyPersonName(n) ? "You" : n));
    if (names.length === 0) return currentRoom?.hostName || "Host";
    if (names.length === 1) return names[0];
    if (names.length === 2) return `${names[0]} & ${names[1]}`;
    if (names.length === 3) return `${names[0]}, ${names[1]} & ${names[2]}`;
    return `${names[0]}, ${names[1]} & ${names.length - 2} others`;
  }

  function renderPickerAvatarStack(pickers, { size = "md", maxVisible = 3 } = {}) {
    const list = dedupePickers(pickers, currentRoom?.hostName || "Host");
    const visible = list.slice(0, maxVisible);
    const overflow = list.length - visible.length;
    const sizeCls = size === "sm" ? "is-sm" : "";

    const circles = visible
      .map((person, idx) => {
        const av = resolveAvatarForPerson(person);
        const isMe = isMyPersonName(person);
        const label = isMe ? `${person} (You)` : person;
        const idPrefix = `mav-${++miniAvatarCounter}`;
        return `<span class="picker-avatar-circle ${sizeCls} ${isMe ? "is-you" : ""}" style="z-index:${visible.length - idx};" title="${escapeHtml(label)}" aria-label="${escapeHtml(label)}"><svg viewBox="32 6 76 76" aria-hidden="true">${renderAvatarRigInner(av, idPrefix)}</svg></span>`;
      })
      .join("");

    const moreBadge =
      overflow > 0
        ? `<span class="picker-avatar-more" title="${escapeHtml(list.slice(maxVisible).join(", "))}">+${overflow}</span>`
        : "";

    return circles + moreBadge;
  }

  // 3D Dance Floor moved to Android Auto; guests still sync presence & custom avatars via /live.

  function updateLiveProgressBar() {
    if (!liveState?.isHostLive || !liveState.nowPlaying) return;
    const np = liveState.nowPlaying;
    const durationMs = np.durationMs || 0;
    const basePos = np.positionMs || 0;
    const elapsedMs = np.isPlaying
      ? Math.min(durationMs || basePos + 600000, basePos + Math.max(0, Date.now() - liveSyncedAtMs))
      : basePos;

    npTimeElapsed.textContent = formatDuration(elapsedMs) || "0:00";
    if (durationMs > 0) {
      npTimeTotal.textContent = formatDuration(durationMs);
      const pct = Math.max(2, Math.min(100, (elapsedMs / durationMs) * 100));
      npProgressFill.style.width = `${pct.toFixed(1)}%`;
    } else {
      npTimeTotal.textContent = np.isPlaying ? "LIVE" : "Paused";
      npProgressFill.style.width = np.isPlaying ? "100%" : "25%";
    }
  }

  function renderNowPlayingAndVotes() {
    if (!currentRoom) return;
    const hostLive = Boolean(liveState?.isHostLive && liveState.nowPlaying);
    const totalTrackCount = (currentRoom.submissions || []).reduce(
      (sum, s) => sum + (s.trackCount || s.tracks?.length || 0),
      0
    );

    if (hostLive) {
      const np = liveState.nowPlaying;
      const matched = findMatchingMixedTrack(np.title, np.artists);
      const pickers = resolveTrackPickers(np.pickers, np.pickerName, matched, currentRoom.hostName);
      npPickerAvatars.innerHTML = renderPickerAvatarStack(pickers, { size: "sm", maxVisible: 3 });
      npPickerLabel.textContent = `Picked by ${formatPickersText(pickers)}`;
      npSourcePill.textContent = np.isPlaying ? "ViMusic Live" : "Paused";
      npTrackTitle.textContent = np.title;
      npTrackArtist.textContent = np.artists || `Playing on ${currentRoom.hostName}'s ViMusic`;
      if (np.thumbnailUrl) {
        npArt.innerHTML = `<img src="${escapeHtml(np.thumbnailUrl)}" alt="" />`;
      } else {
        npArt.innerHTML = `<svg viewBox="0 0 24 24" fill="currentColor"><path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 14.5c-2.49 0-4.5-2.01-4.5-4.5S9.51 7.5 12 7.5s4.5 2.01 4.5 4.5-2.01 4.5-4.5 4.5zm0-5.5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1z"/></svg>`;
      }
      updateLiveProgressBar();
    } else {
      const currentTrack = mixedQueue[nowPlayingIndex] || null;
      if (currentTrack) {
        const pickers = resolveTrackPickers(null, currentTrack.picker, currentTrack, currentRoom.hostName);
        npPickerAvatars.innerHTML = renderPickerAvatarStack(pickers, { size: "sm", maxVisible: 3 });
        npPickerLabel.textContent = `Picked by ${formatPickersText(pickers)}`;
        npSourcePill.textContent = currentTrack.source === "spotify" ? "Spotify" : "YouTube Music";
        npTrackTitle.textContent = currentTrack.title;
        npTrackArtist.textContent = currentTrack.artists || "Mixed in ViMusic Blend";
        if (currentTrack.thumbnailUrl) {
          npArt.innerHTML = `<img src="${escapeHtml(currentTrack.thumbnailUrl)}" alt="" />`;
        } else {
          npArt.innerHTML = `<svg viewBox="0 0 24 24" fill="currentColor"><path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 14.5c-2.49 0-4.5-2.01-4.5-4.5S9.51 7.5 12 7.5s4.5 2.01 4.5 4.5-2.01 4.5-4.5 4.5zm0-5.5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1z"/></svg>`;
        }
        const totalMs = currentTrack.durationMs || 222000;
        npTimeTotal.textContent = formatDuration(totalMs) || "3:42";
        npTimeElapsed.textContent = "Preview";
        npProgressFill.style.width = "35%";
      } else if ((currentRoom.submissions || []).length > 0) {
        const subCount = currentRoom.submissions.length;
        npPickerAvatars.innerHTML = renderPickerAvatarStack([currentRoom.hostName], { size: "sm", maxVisible: 1 });
        npPickerLabel.textContent = `Hosted by ${currentRoom.hostName}`;
        npSourcePill.textContent = "Standby";
        npTrackTitle.textContent = `Waiting for ${currentRoom.hostName}'s ViMusic`;
        npTrackArtist.textContent = `Play this Blend in ViMusic to sync live · ${subCount} guest playlist${subCount === 1 ? "" : "s"} ready`;
        npArt.innerHTML = `<svg viewBox="0 0 24 24" fill="currentColor"><path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 14.5c-2.49 0-4.5-2.01-4.5-4.5S9.51 7.5 12 7.5s4.5 2.01 4.5 4.5-2.01 4.5-4.5 4.5zm0-5.5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1z"/></svg>`;
        npTimeElapsed.textContent = "STANDBY";
        npTimeTotal.textContent = "Ready";
        npProgressFill.style.width = "100%";
      } else {
        npPickerAvatars.innerHTML = renderPickerAvatarStack([currentRoom.hostName], { size: "sm", maxVisible: 1 });
        npPickerLabel.textContent = `Hosted by ${currentRoom.hostName}`;
        npSourcePill.textContent = "ViMusic";
        npTrackTitle.textContent = `${currentRoom.hostName}'s Favorites`;
        npTrackArtist.textContent = "Add a Spotify or YouTube Music playlist to blend";
        npTimeElapsed.textContent = "0:00";
        npTimeTotal.textContent = "Ready";
        npProgressFill.style.width = "20%";
      }
    }

    // Compute live Cheer / Skip totals (with optimistic local override)
    const activeKey = getActiveTrackKey();
    const serverVotes = liveState?.votes?.trackKey === activeKey ? liveState.votes : null;
    const serverMyVote = serverVotes?.byClient?.[myClientId] || null;
    const myVote = getMyCurrentVote();

    let cheerTotal = serverVotes ? serverVotes.cheerCount : 0;
    let skipTotal = serverVotes ? serverVotes.skipCount : 0;
    if (myLocalVoteTrackKey === activeKey && myVote !== serverMyVote) {
      if (serverMyVote === "cheer") cheerTotal = Math.max(0, cheerTotal - 1);
      if (serverMyVote === "skip") skipTotal = Math.max(0, skipTotal - 1);
      if (myVote === "cheer") cheerTotal += 1;
      if (myVote === "skip") skipTotal += 1;
    }
    const skipThreshold = serverVotes?.skipThreshold || Math.max(1, liveState?.votes?.skipThreshold || 1);

    btnCheer.setAttribute("aria-pressed", String(myVote === "cheer"));
    btnSkip.setAttribute("aria-pressed", String(myVote === "skip"));
    cheerLabel.textContent = `Cheer · ${cheerTotal}`;
    skipLabel.textContent = `Skip · ${skipTotal}/${skipThreshold}`;

    const totalPlaylists = (currentRoom.submissions?.length || 0) + 1;
    if (liveSubTab === "up-next") {
      const parts = [];
      if (hostLive && liveState.nowPlaying.upNext?.length > 0) {
        parts.push("Live queue");
      } else if (totalTrackCount > 0) {
        parts.push(`${totalTrackCount} tracks`);
      }
      if (sharedMatchCount > 0) {
        parts.push(`${sharedMatchCount} match${sharedMatchCount === 1 ? "" : "es"}`);
      }
      if (parts.length === 0) parts.push(`${totalPlaylists} playlists`);
      queueSummaryLabel.textContent = parts.join(" · ");
    } else {
      queueSummaryLabel.textContent = `${totalPlaylists} active`;
    }
  }

  function renderQueueAndPlaylists() {
    if (!currentRoom) return;

    // Up Next list: prefer host's REAL live ViMusic queue when broadcasting!
    const liveUpNext =
      liveState?.isHostLive && Array.isArray(liveState.nowPlaying?.upNext) && liveState.nowPlaying.upNext.length > 0
        ? liveState.nowPlaying.upNext.map((t) => {
            const matched = findMatchingMixedTrack(t.title, t.artists);
            const pickers = resolveTrackPickers(t.pickers, t.pickerName, matched, currentRoom.hostName);
            return {
              title: t.title,
              artists: t.artists || "",
              pickers,
              source: matched?.source || "vimusic",
              isMatch: pickers.length >= 2 || Boolean(matched?.isMatch),
            };
          })
        : null;

    const upcoming =
      liveUpNext ||
      mixedQueue.slice(nowPlayingIndex + 1, nowPlayingIndex + 7).map((t) => {
        const pickers = resolveTrackPickers(null, t.picker, t, currentRoom.hostName);
        return {
          title: t.title,
          artists: t.artists || "",
          pickers,
          source: t.source,
          isMatch: pickers.length >= 2 || Boolean(t.isMatch),
        };
      });

    if (upcoming.length > 0) {
      upNextList.innerHTML = upcoming
        .map((track) => {
          const avatarsHtml = renderPickerAvatarStack(track.pickers, { size: "md", maxVisible: 3 });
          const subText = [track.artists, `From ${formatPickersText(track.pickers)}`]
            .filter(Boolean)
            .join(" · ");
          return `
            <li class="queue-item">
              <div class="queue-left">
                <div class="picker-avatar-stack">${avatarsHtml}</div>
                <div class="queue-meta">
                  <span class="queue-title">${escapeHtml(track.title)}</span>
                  <span class="queue-sub">${escapeHtml(subText)}</span>
                </div>
              </div>
              ${track.isMatch ? `<span class="pill pill-secondary" style="padding: 3px 9px;">Match</span>` : ""}
            </li>
          `;
        })
        .join("");
    } else if ((currentRoom.submissions || []).length > 0) {
      upNextList.innerHTML = currentRoom.submissions
        .map((sub) => {
          const sourceLabel = sub.source === "spotify" ? "Spotify" : "YouTube Music";
          const count = sub.trackCount > 0 ? `${sub.trackCount} tracks` : "Full playlist on sync";
          const avatarsHtml = renderPickerAvatarStack([sub.contributorName], { size: "md", maxVisible: 1 });
          return `
            <li class="queue-item">
              <div class="queue-left">
                <div class="picker-avatar-stack">${avatarsHtml}</div>
                <div class="queue-meta">
                  <span class="queue-title">${escapeHtml(sub.title)}</span>
                  <span class="queue-sub">${escapeHtml(sub.contributorName)} · ${escapeHtml(sourceLabel)} · ${escapeHtml(count)}</span>
                </div>
              </div>
              <span class="pill pill-service">${escapeHtml(sourceLabel)}</span>
            </li>
          `;
        })
        .join("");
    } else {
      upNextList.innerHTML = `
        <li class="queue-item">
          <div class="queue-meta">
            <span class="queue-title">No guest tracks yet</span>
            <span class="queue-sub">Tap Change Playlist below to drop the first Spotify or YouTube Music playlist.</span>
          </div>
        </li>
      `;
    }

    // Submitted Playlists list (Host + all submissions with Remove support)
    const editTokens = getEditTokens();
    const mySub = getMySubmission(currentRoom);
    const hostAvatarHtml = renderPickerAvatarStack([currentRoom.hostName], { size: "md", maxVisible: 1 });
    const hostHtml = `
      <li class="queue-item">
        <div class="queue-left">
          <div class="picker-avatar-stack">${hostAvatarHtml}</div>
          <div class="queue-meta">
            <span class="queue-title">${escapeHtml(currentRoom.hostName)}&apos;s ViMusic Playlist</span>
            <span class="queue-sub">Host · Liked songs by default</span>
          </div>
        </div>
        <span class="pill pill-primary" style="padding: 3px 9px;">Host</span>
      </li>
    `;

    const subsHtml = (currentRoom.submissions || [])
      .map((sub) => {
        const isMine = Boolean(editTokens[sub.id] || (mySub && mySub.id === sub.id));
        const canRemove = Boolean(editTokens[sub.id]);
        const sourceLabel = sub.source === "spotify" ? "Spotify" : "YouTube Music";
        const countMeta =
          sub.trackCount > 0
            ? `${sub.trackCount}${sub.truncated ? "+" : ""} tracks`
            : "Full playlist on sync";
        const subAvatarHtml = renderPickerAvatarStack([sub.contributorName], { size: "md", maxVisible: 1 });
        return `
          <li class="queue-item ${isMine ? "is-mine" : ""}">
            <div class="queue-left">
              <div class="picker-avatar-stack">${subAvatarHtml}</div>
              <div class="queue-meta">
                <span class="queue-title">${escapeHtml(sub.title)}</span>
                <span class="queue-sub">${escapeHtml(sub.contributorName)} · ${escapeHtml(sourceLabel)} · ${escapeHtml(countMeta)}</span>
              </div>
            </div>
            ${
              canRemove
                ? `<button class="btn-danger-icon remove-sub-btn" data-id="${escapeHtml(sub.id)}" type="button" aria-label="Remove playlist" title="Remove playlist">${ICON_TRASH}</button>`
                : `<span class="pill pill-service">${escapeHtml(sourceLabel)}</span>`
            }
          </li>
        `;
      })
      .join("");

    playlistsList.innerHTML = hostHtml + subsHtml;

    playlistsList.querySelectorAll(".remove-sub-btn").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const id = btn.dataset.id;
        const token = getEditTokens()[id];
        btn.disabled = true;
        try {
          await apiRequest(
            `/api/blends/${encodeURIComponent(code)}/submissions/${encodeURIComponent(id)}`,
            {
              method: "DELETE",
              headers: { "X-Edit-Token": token },
            }
          );
          removeEditToken(id);
          showToast("Playlist removed");
          await loadRoom();
        } catch (err) {
          showToast(err.message);
          btn.disabled = false;
        }
      });
    });
  }

  function renderLiveRoom() {
    if (!currentRoom) return;
    liveRoomTitle.textContent = currentRoom.name;
    const onlineCount = Math.max(1, liveState?.onlineCount || 1);
    if (liveState?.isHostLive && liveState.nowPlaying) {
      const stateWord = liveState.nowPlaying.isPlaying ? "Live on" : "Paused on";
      liveRoomSubtitle.textContent = `${stateWord} ${currentRoom.hostName}'s ViMusic · ${onlineCount} on the floor`;
    } else {
      liveRoomSubtitle.textContent = `Waiting for ${currentRoom.hostName}'s ViMusic · Vote to cheer or skip`;
    }
    updatePlaylistActionUi();
    renderNowPlayingAndVotes();
    renderQueueAndPlaylists();
  }

  function applyLiveSnapshot(nextLive) {
    if (!nextLive) return;
    const prevTrackId = liveState?.nowPlaying?.trackId || null;
    liveState = nextLive;
    liveSyncedAtMs = Date.now();

    const nextTrackId = nextLive.nowPlaying?.trackId || null;
    if (nextTrackId && nextTrackId !== prevTrackId) {
      myLocalVote = null;
      myLocalVoteTrackKey = nextTrackId;
    }

    if (
      nextLive.isHostLive &&
      nextLive.skipCommand?.trackId &&
      nextLive.skipCommand.trackId === nextTrackId &&
      lastSkipNotifiedTrackId !== nextTrackId
    ) {
      lastSkipNotifiedTrackId = nextTrackId;
      showToast(`Crowd voted skip — signaling ${currentRoom?.hostName || "Host"}'s ViMusic`);
    }

    // Update topbar guest count cleanly with live members + contributors
    if (currentRoom) {
      const guestNames = new Set(getUniqueGuests(currentRoom).map((n) => n.toLowerCase()));
      for (const m of nextLive.members || []) {
        if (m.displayName) guestNames.add(m.displayName.trim().toLowerCase());
      }
      const totalGuests = Math.max(guestNames.size, nextLive.onlineCount || 1);
      roomGuestsText.textContent = `${totalGuests} Guest${totalGuests === 1 ? "" : "s"}`;
    }

    // Auto-reload room submissions when another guest adds or removes a playlist
    const subSig = `${nextLive.room?.submissionCount ?? 0}:${nextLive.room?.latestSubmissionAt ?? ""}`;
    if (lastSubmissionSig && subSig !== lastSubmissionSig) {
      lastSubmissionSig = subSig;
      loadRoom({ silent: true });
    } else if (!lastSubmissionSig) {
      lastSubmissionSig = subSig;
    }

    if (currentRoom) {
      renderLiveRoom();
    }
  }

  async function syncPresence({ includeAvatar = false } = {}) {
    try {
      const payload = {
        action: includeAvatar ? "avatar" : "presence",
        clientId: myClientId,
        displayName: getMyDisplayName(),
      };
      if (includeAvatar) {
        payload.avatar = myAvatar;
      }
      const live = await apiRequest(`/api/blends/${encodeURIComponent(code)}/live`, {
        method: "POST",
        body: JSON.stringify(payload),
      });
      applyLiveSnapshot(live);
    } catch {
      // Transient network hiccup — next poll will recover
    }
  }

  async function pollLiveState() {
    if (document.hidden) return;
    try {
      const trackKey = getActiveTrackKey();
      const live = await apiRequest(
        `/api/blends/${encodeURIComponent(code)}/live?trackKey=${encodeURIComponent(trackKey)}`
      );
      applyLiveSnapshot(live);
    } catch {
      // Ignore transient poll errors
    }
  }

  async function toggleVote(type) {
    if (voteRequestInFlight) return;
    const activeKey = getActiveTrackKey();
    const currentVote = getMyCurrentVote();
    const nextVote = currentVote === type ? null : type;

    // Optimistic UI update
    myLocalVote = nextVote;
    myLocalVoteTrackKey = activeKey;
    renderNowPlayingAndVotes();

    voteRequestInFlight = true;
    try {
      const live = await apiRequest(`/api/blends/${encodeURIComponent(code)}/live`, {
        method: "POST",
        body: JSON.stringify({
          action: "vote",
          clientId: myClientId,
          displayName: getMyDisplayName(),
          avatar: myAvatar,
          trackKey: activeKey,
          vote: nextVote,
        }),
      });
      myLocalVote = live.votes?.byClient?.[myClientId] || null;
      myLocalVoteTrackKey = live.votes?.trackKey || activeKey;
      applyLiveSnapshot(live);

      // In preview mode (host not currently broadcasting), advance local preview when skip threshold hits
      if (
        !live.isHostLive &&
        nextVote === "skip" &&
        live.votes?.skipTriggered &&
        mixedQueue.length > 1
      ) {
        nowPlayingIndex = (nowPlayingIndex + 1) % mixedQueue.length;
        myLocalVote = null;
        myLocalVoteTrackKey = getActiveTrackKey();
        showToast("Skipped to next track in preview");
        renderLiveRoom();
      }
    } catch (err) {
      showToast(err.message || "Could not sync vote");
    } finally {
      voteRequestInFlight = false;
    }
  }

  btnCheer.addEventListener("click", () => toggleVote("cheer"));
  btnSkip.addEventListener("click", () => toggleVote("skip"));

  function setLiveSubTab(tab) {
    liveSubTab = tab;
    const isUpNext = tab === "up-next";
    tabUpNext.setAttribute("aria-selected", String(isUpNext));
    tabPlaylists.setAttribute("aria-selected", String(!isUpNext));
    upNextList.classList.toggle("hidden", !isUpNext);
    playlistsList.classList.toggle("hidden", isUpNext);
    renderNowPlayingAndVotes();
  }

  tabUpNext.addEventListener("click", () => setLiveSubTab("up-next"));
  tabPlaylists.addEventListener("click", () => setLiveSubTab("playlists"));
  openAvatarBtn.addEventListener("click", () => showScreen("avatar"));
  liveAddPlaylistBtn.addEventListener("click", () => showScreen("connect"));

  // =========================================================
  // SCREEN 4: CUSTOMIZE AVATAR (8-part modular clay studio)
  // =========================================================
  function renderAvatarPreview() {
    clayRig.innerHTML = renderAvatarRigInner(avatarDraft, "studio");
    previewName.textContent = avatarDraft.name?.trim() || "You";

    const danceId = DANCE_STYLES.some((d) => d.id === avatarDraft.danceStyle)
      ? avatarDraft.danceStyle
      : "groove";
    const danceInfo = DANCE_STYLES.find((d) => d.id === danceId) || DANCE_STYLES[0];
    const vibe =
      avatarDraft.vibe === "cheer" || avatarDraft.vibe === "skip"
        ? avatarDraft.vibe
        : "gentle";

    previewAvatarAnim.className = `preview-rig-anim dance-${danceId} vibe-${vibe}`;

    if (vibe === "skip") {
      previewShadow.className = "preview-shadow-lg shadow-3d-sulk";
      previewVibePill.textContent = "Sulk";
    } else if (vibe === "cheer") {
      previewShadow.className = `preview-shadow-lg ${danceId === "hype" ? "shadow-3d-hype" : "shadow-3d-gentle"}`;
      previewVibePill.textContent = `${danceInfo.label} · Hype`;
    } else {
      previewShadow.className = `preview-shadow-lg ${danceId === "hype" ? "shadow-3d-hype" : "shadow-3d-gentle"}`;
      previewVibePill.textContent = danceInfo.label;
    }

    const pedMap = {
      oat: "pedestal-gentle",
      terracotta: "pedestal-hype",
      cobalt: "pedestal-cobalt",
      obsidian: "pedestal-obsidian",
    };
    const pedClass =
      vibe === "skip" && avatarDraft.pedestal === "oat"
        ? "pedestal-sulk"
        : pedMap[avatarDraft.pedestal] || "pedestal-gentle";
    previewPedestal.className = `preview-pedestal ${pedClass}`;

    const propInfo = PROPS_MAP[avatarDraft.prop];
    if (propInfo) {
      previewPropSvg.innerHTML = propInfo.svg;
      previewPropFloat.classList.remove("hidden");
    } else {
      previewPropFloat.classList.add("hidden");
    }
  }

  function renderChoiceRow(title, options, currentId, field) {
    const gridCls =
      options.length === 3 || options.length === 6
        ? "choice-grid-3"
        : options.length === 5
        ? "choice-grid-5"
        : "choice-grid-4";
    const fieldCls = `choice-field-${field}`;
    return `
      <div class="ctrl-group">
        <span class="field-label">${escapeHtml(title)}</span>
        <div class="${gridCls}" role="radiogroup" aria-label="${escapeHtml(title)}">
          ${options
            .map(
              (o) => `<button type="button" role="radio" class="choice-btn preview-choice-btn ${fieldCls}" aria-checked="${o.id === currentId}" aria-label="${escapeHtml(o.label)}" title="${escapeHtml(o.label)}" data-av-field="${field}" data-av-val="${o.id}">${renderAvatarOptionPreview(avatarDraft, field, o.id, `opt-${field}-${o.id}`)}</button>`
            )
            .join("")}
        </div>
      </div>
    `;
  }

  function renderSwatchRow(title, list, currentId, field) {
    const gridCls = list.length === 5 ? "choice-grid-5" : "choice-grid-6";
    return `
      <div class="ctrl-group">
        <span class="field-label">${escapeHtml(title)}</span>
        <div class="${gridCls}" role="radiogroup" aria-label="${escapeHtml(title)}">
          ${list
            .map(
              (c) => `<button type="button" role="radio" class="swatch-btn" aria-checked="${c.id === currentId}" aria-label="${escapeHtml(c.label)}" title="${escapeHtml(c.label)}" data-av-field="${field}" data-av-val="${c.id}">
                <span class="swatch-dot" style="background:radial-gradient(circle at 35% 30%, ${c.hex} 0%, ${c.shadow} 100%);"></span>
              </button>`
            )
            .join("")}
        </div>
      </div>
    `;
  }

  function renderAvatarPartControls() {
    const t = activeAvatarTab;
    if (t === "head") {
      partControls.innerHTML =
        renderChoiceRow(
          "Head Shape",
          [
            { id: "round", label: "Round" },
            { id: "oval", label: "Oval" },
            { id: "square", label: "Square" },
            { id: "chubby", label: "Chubby" },
          ],
          avatarDraft.headShape,
          "headShape"
        ) +
        renderSwatchRow("Skin Tone", SKIN_TONES, avatarDraft.skin, "skin") +
        renderChoiceRow(
          "Ear Accessories",
          [
            { id: "none", label: "None" },
            { id: "hoops", label: "Gold Hoops" },
            { id: "studs", label: "Studs" },
          ],
          avatarDraft.ears,
          "ears"
        );
    } else if (t === "hair") {
      partControls.innerHTML =
        renderChoiceRow(
          "Hair & Headwear",
          [
            { id: "wavy", label: "Wavy" },
            { id: "long", label: "Long" },
            { id: "bun", label: "Top Bun" },
            { id: "curly", label: "Curly" },
            { id: "spiky", label: "Spiky" },
            { id: "beanie", label: "Beanie" },
            { id: "cap", label: "Cap" },
            { id: "bald", label: "Bald" },
          ],
          avatarDraft.hairStyle,
          "hairStyle"
        ) + renderSwatchRow("Hair / Hat Color", HAIR_COLORS, avatarDraft.hairColor, "hairColor");
    } else if (t === "face") {
      partControls.innerHTML =
        renderChoiceRow(
          "Eyes & Eyewear",
          [
            { id: "classic", label: "Classic" },
            { id: "happy", label: "Happy" },
            { id: "wink", label: "Wink" },
            { id: "glasses", label: "Glasses" },
            { id: "shades", label: "Shades" },
          ],
          avatarDraft.eyes,
          "eyes"
        ) +
        renderChoiceRow(
          "Mouth & Facial Hair",
          [
            { id: "smile", label: "Smile" },
            { id: "grin", label: "Grin" },
            { id: "smirk", label: "Smirk" },
            { id: "oface", label: "Whoa" },
            { id: "beard", label: "Beard" },
          ],
          avatarDraft.mouth,
          "mouth"
        );
    } else if (t === "torso") {
      partControls.innerHTML =
        renderChoiceRow(
          "Top Style",
          [
            { id: "tee", label: "Crew Tee" },
            { id: "hoodie", label: "Hoodie" },
            { id: "jacket", label: "Jacket" },
            { id: "striped", label: "Striped" },
          ],
          avatarDraft.topStyle,
          "topStyle"
        ) + renderSwatchRow("Top Color", TOP_COLORS, avatarDraft.topColor, "topColor");
    } else if (t === "arms") {
      partControls.innerHTML =
        renderChoiceRow(
          "Sleeve Length",
          [
            { id: "short", label: "Short" },
            { id: "rolled", label: "3/4 Rolled" },
            { id: "long", label: "Long" },
          ],
          avatarDraft.sleeve,
          "sleeve"
        ) +
        renderChoiceRow(
          "Arm Pose",
          [
            { id: "relaxed", label: "Relaxed" },
            { id: "wave", label: "Wave" },
            { id: "hype", label: "Hands Up" },
            { id: "hips", label: "On Hips" },
          ],
          avatarDraft.armPose,
          "armPose"
        );
    } else if (t === "legs") {
      partControls.innerHTML =
        renderChoiceRow(
          "Pants Style",
          [
            { id: "joggers", label: "Joggers" },
            { id: "shorts", label: "Shorts" },
            { id: "cargo", label: "Cargo" },
            { id: "slim", label: "Slim" },
          ],
          avatarDraft.pantsStyle,
          "pantsStyle"
        ) + renderSwatchRow("Pants Color", PANTS_COLORS, avatarDraft.pantsColor, "pantsColor");
    } else if (t === "shoes") {
      partControls.innerHTML =
        renderChoiceRow(
          "Footwear Style",
          [
            { id: "sneakers", label: "Sneakers" },
            { id: "hightops", label: "High-Tops" },
            { id: "boots", label: "Boots" },
            { id: "slides", label: "Slides" },
          ],
          avatarDraft.shoeStyle,
          "shoeStyle"
        ) + renderSwatchRow("Shoe Color", SHOE_COLORS, avatarDraft.shoeColor, "shoeColor");
    } else if (t === "stage") {
      partControls.innerHTML =
        `<div class="ctrl-group">
          <label class="field-label" for="avatar-floor-name">Floor Name</label>
          <input id="avatar-floor-name" class="input" type="text" maxlength="12" value="${escapeHtml(avatarDraft.name)}" placeholder="Enter your name" />
        </div>` +
        renderChoiceRow(
          "Dance Style",
          DANCE_STYLES,
          avatarDraft.danceStyle || "groove",
          "danceStyle"
        ) +
        renderChoiceRow(
          "Stage Energy",
          [
            { id: "gentle", label: "Chill" },
            { id: "cheer", label: "Hype" },
            { id: "skip", label: "Sulk" },
          ],
          avatarDraft.vibe,
          "vibe"
        ) +
        renderChoiceRow(
          "Pedestal",
          [
            { id: "oat", label: "Oat" },
            { id: "terracotta", label: "Red" },
            { id: "cobalt", label: "Cobalt" },
            { id: "obsidian", label: "Dark" },
          ],
          avatarDraft.pedestal,
          "pedestal"
        ) +
        renderChoiceRow(
          "Floating Prop",
          [
            { id: "none", label: "None" },
            { id: "headphones", label: "Cans" },
            { id: "shades", label: "Shades" },
            { id: "star", label: "VIP" },
            { id: "mic", label: "Mic" },
          ],
          avatarDraft.prop,
          "prop"
        );

      const floorNameInput = document.getElementById("avatar-floor-name");
      if (floorNameInput) {
        floorNameInput.addEventListener("input", () => {
          avatarDraft.name = floorNameInput.value.slice(0, 12);
          previewName.textContent = avatarDraft.name.trim() || "You";
        });
      }
    }

    partControls.querySelectorAll("[data-av-field]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const field = btn.dataset.avField;
        const val = btn.dataset.avVal;
        avatarDraft[field] = val;
        if (field === "danceStyle" && avatarDraft.vibe === "skip") {
          avatarDraft.vibe = "gentle";
        }
        renderAvatarStudio();
      });
    });
  }

  function renderAvatarStudio() {
    document.querySelectorAll(".part-tab-btn").forEach((btn) => {
      btn.setAttribute("aria-selected", String(btn.dataset.part === activeAvatarTab));
    });
    renderAvatarPreview();
    renderAvatarPartControls();
  }

  previewVibePill.addEventListener("click", () => {
    const currentIdx = DANCE_STYLES.findIndex((d) => d.id === (avatarDraft.danceStyle || "groove"));
    const nextIdx = (currentIdx + 1) % DANCE_STYLES.length;
    avatarDraft.danceStyle = DANCE_STYLES[nextIdx].id;
    if (avatarDraft.vibe === "skip") {
      avatarDraft.vibe = "gentle";
    }
    renderAvatarStudio();
  });

  document.querySelectorAll(".part-tab-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      activeAvatarTab = btn.dataset.part;
      renderAvatarStudio();
    });
  });

  avatarRandomizeBtn.addEventListener("click", () => {
    avatarDraft = createRandomAvatar(avatarDraft.name || "You");
    renderAvatarStudio();
  });

  saveAvatarBtn.addEventListener("click", async () => {
    myAvatar = { ...avatarDraft, name: avatarDraft.name?.trim() || "You" };
    saveAvatarConfig(myAvatar);
    if (myAvatar.name !== "You") {
      saveName(myAvatar.name);
      paths.spotify.nameInput.value = myAvatar.name;
      paths.youtube.nameInput.value = myAvatar.name;
    }
    saveAvatarBtn.disabled = true;
    saveAvatarBtn.textContent = "Syncing Avatar...";
    try {
      await syncPresence({ includeAvatar: true });
      showToast("Avatar synced live to Android Auto!");
    } finally {
      saveAvatarBtn.disabled = false;
      saveAvatarBtn.textContent = "Save & Sync Avatar";
    }
    showScreen("live");
  });

  // =========================================================
  // RENDER ROOM ACROSS ALL SCREENS
  // =========================================================
  function renderRoom(room) {
    currentRoom = room;
    const guests = getUniqueGuests(room);
    const guestCount = Math.max(guests.length, 1);

    document.title = `${room.name} — ViMusic Blend`;
    roomCodeText.textContent = room.code.toUpperCase();
    roomGuestsText.textContent = `${guestCount} Guest${guestCount === 1 ? "" : "s"}`;

    connectRoomTitle.textContent = room.name;
    connectRoomSubtitle.textContent = `Pick one music service to pull your group's favorite tracks into ${room.name}.`;

    // Render compact guest clay avatar stack
    connectGuestAvatars.innerHTML = renderPickerAvatarStack(guests, { size: "sm", maxVisible: 4 });

    // Service card stats
    const spSubs = (room.submissions || []).filter((s) => s.source === "spotify");
    const ytSubs = (room.submissions || []).filter((s) => s.source === "youtube");
    const spTracks = spSubs.reduce((sum, s) => sum + (s.trackCount || 0), 0);
    const ytTracks = ytSubs.reduce((sum, s) => sum + (s.trackCount || 0), 0);

    serviceCards.spotify.meta.textContent =
      spSubs.length > 0
        ? `${spSubs.length} playlist${spSubs.length === 1 ? "" : "s"}${spTracks > 0 ? ` · ${spTracks} tracks ready` : ""}`
        : "Public playlists · No sign-in";

    serviceCards.youtube.meta.textContent =
      ytSubs.length > 0
        ? `${ytSubs.length} playlist${ytSubs.length === 1 ? "" : "s"}${ytTracks > 0 ? ` · ${ytTracks} tracks ready` : ""}`
        : "Public or unlisted · No sign-in";

    // Lock state
    connectLockedBanner.classList.toggle("hidden", !room.locked);
    connectServiceList.classList.toggle("hidden", Boolean(room.locked));
    connectContinueBtn.classList.toggle("hidden", Boolean(room.locked));

    // Update Add vs Change Playlist labels across Connect, Spotify, YouTube, and Live Room
    updatePlaylistActionUi();

    // Build mixed queue for Live Room
    const mixed = buildMixedQueue(room);
    mixedQueue = mixed.queue;
    sharedMatchCount = mixed.sharedCount;
    if (nowPlayingIndex >= mixedQueue.length) nowPlayingIndex = 0;

    renderLiveRoom();
  }

  async function loadRoom({ silent = false } = {}) {
    try {
      const room = await apiRequest(`/api/blends/${encodeURIComponent(code)}`, {
        headers: { "X-Client-Id": myClientId },
      });
      renderRoom(room);
    } catch (err) {
      if (silent) return;
      roomFlow.classList.add("hidden");
      errorView.classList.remove("hidden");
      document.getElementById("error-title").textContent = "Blend not found";
      document.getElementById("error-message").textContent = err.message;
    }
  }

  // Fetch room data AND live playback state in parallel so the live track renders immediately
  await Promise.all([loadRoom(), syncPresence({ includeAvatar: true })]);

  // Start real-time party sync (shared avatars, live Cheer/Skip votes, host Now Playing)
  setInterval(pollLiveState, 3000);
  setInterval(() => {
    if (!document.hidden) syncPresence({ includeAvatar: false });
  }, 30000);
  setInterval(updateLiveProgressBar, 500);
  document.addEventListener("visibilitychange", () => {
    if (!document.hidden) {
      pollLiveState();
      syncPresence({ includeAvatar: false });
    }
  });

  const initialHash = window.location.hash.replace(/^#/, "");
  if (screens[initialHash]) {
    showScreen(initialHash, { updateHash: false });
  } else {
    showScreen("connect", { updateHash: false });
  }
}

initTheme();

const roomMatch = window.location.pathname.match(/^\/b\/([^/]+)\/?$/);
if (roomMatch) {
  initRoom(decodeURIComponent(roomMatch[1]));
} else {
  initHome();
}
