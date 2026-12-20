const homeView = document.getElementById("home-view");
const roomView = document.getElementById("room-view");
const errorView = document.getElementById("error-view");
const copyLinkBtn = document.getElementById("copy-link-btn");
const toastEl = document.getElementById("toast");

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

function getEditTokens() {
  try {
    return JSON.parse(localStorage.getItem("vimusic_blend_edit_tokens") || "{}");
  } catch {
    return {};
  }
}

function saveEditToken(submissionId, token) {
  const tokens = getEditTokens();
  tokens[submissionId] = token;
  localStorage.setItem("vimusic_blend_edit_tokens", JSON.stringify(tokens));
}

function getSavedName() {
  return localStorage.getItem("vimusic_blend_contributor_name") || "";
}

function saveName(name) {
  localStorage.setItem("vimusic_blend_contributor_name", name);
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
    throw new Error(data.error || `Request failed (${resp.status})`);
  }
  return data;
}

function extractCodeFromInput(input) {
  const trimmed = input.trim();
  const match = trimmed.match(/\/b\/([a-zA-Z0-9_-]+)/);
  if (match) return match[1].toLowerCase();
  return trimmed.toLowerCase();
}

function renderCover(thumbnailUrl, fallbackChar) {
  if (thumbnailUrl) {
    return `<img class="cover" src="${escapeHtml(thumbnailUrl)}" alt="" loading="lazy" />`;
  }
  return `<div class="cover" aria-hidden="true">${escapeHtml(fallbackChar)}</div>`;
}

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
      createBtn.textContent = "Create Blend Link";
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

async function initRoom(code) {
  roomView.classList.remove("hidden");
  copyLinkBtn.classList.remove("hidden");

  const roomTitle = document.getElementById("room-title");
  const roomSubtitle = document.getElementById("room-subtitle");
  const roomStatusPill = document.getElementById("room-status-pill");
  const roomCodePill = document.getElementById("room-code-pill");
  const lockedBanner = document.getElementById("locked-banner");
  const submitCard = document.getElementById("submit-card");
  const submissionForm = document.getElementById("submission-form");
  const contributorInput = document.getElementById("contributor-name");
  const urlInput = document.getElementById("playlist-url");
  const previewBox = document.getElementById("preview-box");
  const formError = document.getElementById("form-error");
  const submitBtn = document.getElementById("submit-btn");
  const submissionsList = document.getElementById("submissions-list");
  const submissionCount = document.getElementById("submission-count");

  if (getSavedName()) contributorInput.value = getSavedName();

  copyLinkBtn.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(window.location.href);
      showToast("Blend link copied!");
    } catch {
      showToast("Copy the URL from your address bar");
    }
  });

  let currentRoom = null;

  function renderRoom(room) {
    currentRoom = room;
    document.title = `${room.name} — ViMusic Blend`;
    roomTitle.textContent = room.name;
    roomSubtitle.textContent = `Hosted by ${room.hostName} in ViMusic. Paste your Spotify or YouTube Music playlist to join the mix.`;
    roomCodePill.textContent = `#${room.code}`;

    if (room.locked) {
      roomStatusPill.textContent = "Locked";
      roomStatusPill.className = "pill pill-locked";
      lockedBanner.classList.remove("hidden");
      submitCard.classList.add("hidden");
    } else {
      roomStatusPill.textContent = "Open for playlists";
      roomStatusPill.className = "pill pill-live";
      lockedBanner.classList.add("hidden");
      submitCard.classList.remove("hidden");
    }

    const totalCount = room.submissions.length + 1;
    submissionCount.textContent = `${totalCount} playlist${totalCount === 1 ? "" : "s"}`;

    const editTokens = getEditTokens();
    const hostCardHtml = `
      <div class="playlist-row">
        ${renderCover(null, "♪")}
        <div class="playlist-info">
          <div class="playlist-title">${escapeHtml(room.hostName)}&apos;s ViMusic Playlist</div>
          <div class="playlist-sub">
            <span class="pill pill-host">Host</span>
            <span>Included from ViMusic (Liked songs by default)</span>
          </div>
        </div>
      </div>
    `;

    const subsHtml = room.submissions
      .map((sub) => {
        const badgeClass = sub.source === "spotify" ? "pill-spotify" : "pill-youtube";
        const badgeLabel = sub.source === "spotify" ? "Spotify" : "YouTube Music";
        const trackMeta =
          sub.trackCount > 0
            ? `${sub.trackCount}${sub.truncated ? "+" : ""} tracks`
            : "Full playlist on sync";
        const canRemove = Boolean(editTokens[sub.id]);
        return `
          <div class="playlist-row" data-sub-id="${escapeHtml(sub.id)}">
            ${renderCover(sub.thumbnailUrl, sub.source === "spotify" ? "S" : "Y")}
            <div class="playlist-info">
              <div class="playlist-title">${escapeHtml(sub.title)}</div>
              <div class="playlist-sub">
                <span>${escapeHtml(sub.contributorName)}</span>
                <span class="pill ${badgeClass}">${badgeLabel}</span>
                <span>${escapeHtml(trackMeta)}</span>
              </div>
            </div>
            ${
              canRemove
                ? `<button class="btn btn-danger-ghost remove-btn" data-id="${escapeHtml(sub.id)}" type="button">Remove</button>`
                : ""
            }
          </div>
        `;
      })
      .join("");

    submissionsList.innerHTML = hostCardHtml + subsHtml;

    submissionsList.querySelectorAll(".remove-btn").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const id = btn.dataset.id;
        const token = getEditTokens()[id];
        btn.disabled = true;
        btn.textContent = "...";
        try {
          await apiRequest(`/api/blends/${encodeURIComponent(code)}/submissions/${encodeURIComponent(id)}`, {
            method: "DELETE",
            headers: { "X-Edit-Token": token },
          });
          showToast("Playlist removed");
          await loadRoom();
        } catch (err) {
          showToast(err.message);
          btn.disabled = false;
          btn.textContent = "Remove";
        }
      });
    });
  }

  async function loadRoom() {
    try {
      const room = await apiRequest(`/api/blends/${encodeURIComponent(code)}`);
      renderRoom(room);
    } catch (err) {
      roomView.classList.add("hidden");
      copyLinkBtn.classList.add("hidden");
      errorView.classList.remove("hidden");
      document.getElementById("error-title").textContent = "Blend not found";
      document.getElementById("error-message").textContent = err.message;
    }
  }

  // Live debounced URL preview
  let previewTimer = null;
  let lastPreviewedUrl = "";
  urlInput.addEventListener("input", () => {
    formError.classList.add("hidden");
    const val = urlInput.value.trim();
    clearTimeout(previewTimer);
    if (!val || val.length < 12) {
      previewBox.classList.add("hidden");
      lastPreviewedUrl = "";
      return;
    }
    previewTimer = setTimeout(async () => {
      if (val === lastPreviewedUrl) return;
      lastPreviewedUrl = val;
      previewBox.classList.remove("hidden");
      previewBox.innerHTML = `<span class="muted">Checking playlist link...</span>`;
      try {
        const { playlist } = await apiRequest("/api/preview", {
          method: "POST",
          body: JSON.stringify({ url: val }),
        });
        const badgeClass = playlist.source === "spotify" ? "pill-spotify" : "pill-youtube";
        const badgeLabel = playlist.source === "spotify" ? "Spotify" : "YouTube Music";
        const note = playlist.truncated
          ? " • First 100 tracks (Spotify public embed limit)"
          : playlist.trackCount > 0
          ? ` • ${playlist.trackCount} tracks`
          : "";
        previewBox.innerHTML = `
          ${renderCover(playlist.thumbnailUrl, playlist.source === "spotify" ? "S" : "Y")}
          <div class="playlist-info">
            <div class="playlist-title">${escapeHtml(playlist.title)}</div>
            <div class="playlist-sub">
              <span class="pill ${badgeClass}">${badgeLabel}</span>
              <span>Ready to add${escapeHtml(note)}</span>
            </div>
          </div>
        `;
      } catch (err) {
        previewBox.classList.add("hidden");
        formError.textContent = err.message;
        formError.classList.remove("hidden");
      }
    }, 450);
  });

  submissionForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    if (!currentRoom || currentRoom.locked) return;

    const contributorName = contributorInput.value.trim();
    const playlistUrl = urlInput.value.trim();
    if (!contributorName || !playlistUrl) return;

    formError.classList.add("hidden");
    submitBtn.disabled = true;
    submitBtn.textContent = "Adding playlist...";

    try {
      saveName(contributorName);
      const data = await apiRequest(`/api/blends/${encodeURIComponent(code)}/submissions`, {
        method: "POST",
        body: JSON.stringify({ contributorName, playlistUrl }),
      });
      if (data.submission?.id && data.editToken) {
        saveEditToken(data.submission.id, data.editToken);
      }
      urlInput.value = "";
      lastPreviewedUrl = "";
      previewBox.classList.add("hidden");
      showToast(`Added "${data.submission.title}" to the blend!`);
      await loadRoom();
    } catch (err) {
      formError.textContent = err.message;
      formError.classList.remove("hidden");
    } finally {
      submitBtn.disabled = false;
      submitBtn.textContent = "Add to Blend";
    }
  });

  await loadRoom();
}

const roomMatch = window.location.pathname.match(/^\/b\/([^/]+)\/?$/);
if (roomMatch) {
  initRoom(decodeURIComponent(roomMatch[1]));
} else {
  initHome();
}
