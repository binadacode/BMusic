// Modular 3D Matte-Clay Avatar Engine (from Stitch CustomizeAvatar + Blend Party Design System)

export const SKIN_TONES = [
  { id: "porcelain", hex: "#FCE0CE", shadow: "#E3B89E", label: "Fair" },
  { id: "peach", hex: "#F9C7A8", shadow: "#D99E7B", label: "Peach" },
  { id: "warm", hex: "#E8A87C", shadow: "#C48155", label: "Warm" },
  { id: "caramel", hex: "#C68258", shadow: "#9B5D38", label: "Tan" },
  { id: "chestnut", hex: "#93573A", shadow: "#6B3B24", label: "Brown" },
  { id: "espresso", hex: "#633724", shadow: "#422214", label: "Deep" },
];

export const HAIR_COLORS = [
  { id: "ink", hex: "#2B211E", shadow: "#17110F", label: "Ink" },
  { id: "auburn", hex: "#8A4424", shadow: "#5E2B14", label: "Auburn" },
  { id: "terracotta", hex: "#C84B31", shadow: "#932E19", label: "Rust" },
  { id: "gold", hex: "#D9A441", shadow: "#A87922", label: "Gold" },
  { id: "cream", hex: "#E8DED3", shadow: "#BFB2A3", label: "Platinum" },
  { id: "cobalt", hex: "#0051D5", shadow: "#003694", label: "Cobalt" },
];

export const TOP_COLORS = [
  { id: "terracotta", hex: "#C84B31", shadow: "#8F2D18", label: "Clay Red" },
  { id: "cobalt", hex: "#0051D5", shadow: "#003794", label: "Cobalt" },
  { id: "teal", hex: "#00647D", shadow: "#004354", label: "Teal" },
  { id: "ochre", hex: "#E0A100", shadow: "#A67500", label: "Ochre" },
  { id: "charcoal", hex: "#31302D", shadow: "#1C1C19", label: "Charcoal" },
  { id: "oat", hex: "#E8DED3", shadow: "#C2B6A8", label: "Oat" },
];

export const PANTS_COLORS = [
  { id: "charcoal", hex: "#31302D", shadow: "#1C1C19", label: "Charcoal" },
  { id: "denim", hex: "#3D5A80", shadow: "#263B57", label: "Denim" },
  { id: "taupe", hex: "#8C716B", shadow: "#634E49", label: "Taupe" },
  { id: "olive", hex: "#5D6650", shadow: "#3E4535", label: "Olive" },
  { id: "clay", hex: "#A6331B", shadow: "#752110", label: "Rust" },
];

export const SHOE_COLORS = [
  { id: "white", hex: "#F6F3EE", shadow: "#C9C3B9", label: "Cream" },
  { id: "black", hex: "#262522", shadow: "#141311", label: "Ink" },
  { id: "red", hex: "#C84B31", shadow: "#8F2D18", label: "Red" },
  { id: "cobalt", hex: "#0051D5", shadow: "#003794", label: "Cobalt" },
  { id: "gold", hex: "#E0A100", shadow: "#A67500", label: "Gold" },
];

export const PROPS_MAP = {
  none: null,
  headphones: { label: "Cans", svg: '<path d="M3 18v-6a9 9 0 0 1 18 0v6"/><path d="M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3zM3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z"/>' },
  shades: { label: "Shades", svg: '<rect x="2" y="9" width="8" height="6" rx="2"/><rect x="14" y="9" width="8" height="6" rx="2"/><path d="M10 11h4"/>' },
  star: { label: "VIP", svg: '<polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/>' },
  mic: { label: "Mic", svg: '<path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><line x1="12" y1="19" x2="12" y2="22"/>' },
};

export const DANCE_STYLES = [
  { id: "groove", label: "Two-Step" },
  { id: "disco", label: "Disco" },
  { id: "shuffle", label: "Shuffle" },
  { id: "robot", label: "Robot" },
  { id: "hype", label: "Party Jump" },
  { id: "headbang", label: "Headbang" },
];

export const DEFAULT_AVATAR = {
  name: "You",
  headShape: "round",
  skin: "peach",
  ears: "none",
  hairStyle: "wavy",
  hairColor: "ink",
  eyes: "classic",
  mouth: "smile",
  topStyle: "hoodie",
  topColor: "terracotta",
  sleeve: "long",
  armPose: "relaxed",
  pantsStyle: "joggers",
  pantsColor: "charcoal",
  shoeStyle: "sneakers",
  shoeColor: "white",
  danceStyle: "groove",
  vibe: "gentle",
  pedestal: "oat",
  prop: "none",
};

const STORAGE_AVATAR = "vimusic_blend_avatar";

export function loadSavedAvatar() {
  try {
    const raw = localStorage.getItem(STORAGE_AVATAR);
    if (!raw) return { ...DEFAULT_AVATAR };
    return { ...DEFAULT_AVATAR, ...JSON.parse(raw) };
  } catch {
    return { ...DEFAULT_AVATAR };
  }
}

export function saveAvatarConfig(config) {
  try {
    localStorage.setItem(STORAGE_AVATAR, JSON.stringify(config));
  } catch {}
}

function getColor(list, id) {
  return list.find((c) => c.id === id) || list[0];
}

function hashString(str) {
  let h = 2166136261;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return h >>> 0;
}

export function createDeterministicAvatar(name, seedOffset = 0) {
  const h = hashString(`${String(name || "Guest").toLowerCase()}:${seedOffset}`);
  const pick = (arr, shift) => arr[(h >>> shift) % arr.length];
  return {
    ...DEFAULT_AVATAR,
    name: String(name || "Guest").slice(0, 12),
    headShape: pick(["round", "oval", "square", "chubby"], 0),
    skin: pick(SKIN_TONES, 2).id,
    ears: pick(["none", "none", "hoops", "studs"], 5),
    hairStyle: pick(["wavy", "long", "bun", "curly", "spiky", "beanie", "cap"], 7),
    hairColor: pick(HAIR_COLORS, 10).id,
    eyes: pick(["classic", "happy", "wink", "glasses", "shades"], 13),
    mouth: pick(["smile", "grin", "smirk", "oface", "beard"], 16),
    topStyle: pick(["tee", "hoodie", "jacket", "striped"], 19),
    topColor: pick(TOP_COLORS, 21).id,
    sleeve: pick(["short", "rolled", "long"], 24),
    armPose: pick(["relaxed", "wave", "hype", "hips"], 26),
    pantsStyle: pick(["joggers", "shorts", "cargo", "slim"], 28),
    pantsColor: pick(PANTS_COLORS, 3).id,
    shoeStyle: pick(["sneakers", "hightops", "boots", "slides"], 9),
    shoeColor: pick(SHOE_COLORS, 14).id,
    danceStyle: pick(DANCE_STYLES, 18).id,
    pedestal: "oat",
    prop: "none",
  };
}

export function createRandomAvatar(currentName = "You") {
  const pick = (arr) => arr[Math.floor(Math.random() * arr.length)];
  return {
    name: currentName,
    headShape: pick(["round", "oval", "square", "chubby"]),
    skin: pick(SKIN_TONES).id,
    ears: pick(["none", "hoops", "studs"]),
    hairStyle: pick(["wavy", "long", "bun", "curly", "spiky", "beanie", "cap", "bald"]),
    hairColor: pick(HAIR_COLORS).id,
    eyes: pick(["classic", "happy", "wink", "glasses", "shades"]),
    mouth: pick(["smile", "grin", "smirk", "oface", "beard"]),
    topStyle: pick(["tee", "hoodie", "jacket", "striped"]),
    topColor: pick(TOP_COLORS).id,
    sleeve: pick(["short", "rolled", "long"]),
    armPose: pick(["relaxed", "wave", "hype", "hips"]),
    pantsStyle: pick(["joggers", "shorts", "cargo", "slim"]),
    pantsColor: pick(PANTS_COLORS).id,
    shoeStyle: pick(["sneakers", "hightops", "boots", "slides"]),
    shoeColor: pick(SHOE_COLORS).id,
    danceStyle: pick(DANCE_STYLES).id,
    vibe: pick(["gentle", "cheer", "skip"]),
    pedestal: pick(["oat", "terracotta", "cobalt", "obsidian"]),
    prop: pick(Object.keys(PROPS_MAP)),
  };
}

function buildPalette(avatar, idPrefix) {
  const skin = getColor(SKIN_TONES, avatar.skin);
  const hair = getColor(HAIR_COLORS, avatar.hairColor);
  const top = getColor(TOP_COLORS, avatar.topColor);
  const pants = getColor(PANTS_COLORS, avatar.pantsColor);
  const shoe = getColor(SHOE_COLORS, avatar.shoeColor);

  const gSkin = `${idPrefix}-skin`;
  const gHair = `${idPrefix}-hair`;
  const gTop = `${idPrefix}-top`;
  const gPants = `${idPrefix}-pants`;
  const gShoe = `${idPrefix}-shoe`;

  const defs = `
    <defs>
      <radialGradient id="${gSkin}" cx="35%" cy="30%" r="70%">
        <stop offset="0%" stop-color="${skin.hex}"/>
        <stop offset="100%" stop-color="${skin.shadow}"/>
      </radialGradient>
      <radialGradient id="${gHair}" cx="35%" cy="25%" r="75%">
        <stop offset="0%" stop-color="${hair.hex}"/>
        <stop offset="100%" stop-color="${hair.shadow}"/>
      </radialGradient>
      <linearGradient id="${gTop}" x1="0%" y1="0%" x2="100%" y2="100%">
        <stop offset="0%" stop-color="${top.hex}"/>
        <stop offset="100%" stop-color="${top.shadow}"/>
      </linearGradient>
      <linearGradient id="${gPants}" x1="0%" y1="0%" x2="100%" y2="100%">
        <stop offset="0%" stop-color="${pants.hex}"/>
        <stop offset="100%" stop-color="${pants.shadow}"/>
      </linearGradient>
      <linearGradient id="${gShoe}" x1="0%" y1="0%" x2="0%" y2="100%">
        <stop offset="0%" stop-color="${shoe.hex}"/>
        <stop offset="100%" stop-color="${shoe.shadow}"/>
      </linearGradient>
    </defs>
  `;

  return { skin, hair, top, pants, shoe, gSkin, gHair, gTop, gPants, gShoe, defs };
}

function buildBackHair(hairStyle, p) {
  if (hairStyle === "long") {
    return `<path d="M40 36 C33 52, 32 78, 38 92 L102 92 C108 78, 107 52, 100 36 Z" fill="url(#${p.gHair})"/>`;
  }
  if (hairStyle === "wavy") {
    return `<path d="M42 34 C36 48, 36 66, 42 74 L98 74 C104 66, 104 48, 98 34 Z" fill="url(#${p.gHair})"/>`;
  }
  return "";
}

function buildLegSide(side, pantsStyle, p) {
  const isLeft = side === "l";
  const legWidth = pantsStyle === "cargo" ? 18 : pantsStyle === "slim" ? 13 : 16;
  const legX = (isLeft ? 50 : 74) + (16 - legWidth) / 2;
  if (pantsStyle === "shorts") {
    const shortX = isLeft ? 49 : 73;
    const calfX = isLeft ? 52 : 76;
    return `
      <rect x="${shortX}" y="126" width="18" height="26" rx="7" fill="url(#${p.gPants})"/>
      <rect x="${calfX}" y="148" width="12" height="24" rx="6" fill="url(#${p.gSkin})"/>
    `;
  }
  const pocket =
    pantsStyle === "cargo"
      ? isLeft
        ? `<rect x="${legX - 2}" y="144" width="6" height="10" rx="2" fill="${p.pants.shadow}"/>`
        : `<rect x="${legX + legWidth - 4}" y="144" width="6" height="10" rx="2" fill="${p.pants.shadow}"/>`
      : "";
  return `
    <rect x="${legX}" y="126" width="${legWidth}" height="46" rx="7" fill="url(#${p.gPants})"/>
    ${pocket}
  `;
}

function buildLegs(pantsStyle, p) {
  return buildLegSide("l", pantsStyle, p) + buildLegSide("r", pantsStyle, p);
}

function buildShoeSide(side, shoeStyle, p) {
  const isLeft = side === "l";
  if (shoeStyle === "boots") {
    return `
      <rect x="${isLeft ? 46 : 72}" y="164" width="22" height="18" rx="6" fill="url(#${p.gShoe})"/>
      <rect x="${isLeft ? 45 : 71}" y="178" width="24" height="5" rx="2.5" fill="#1C1C19"/>
    `;
  }
  if (shoeStyle === "hightops") {
    return `
      <rect x="${isLeft ? 47 : 72}" y="165" width="21" height="16" rx="6" fill="url(#${p.gShoe})"/>
      <rect x="${isLeft ? 46 : 71}" y="177" width="23" height="5" rx="2.5" fill="#F6F3EE"/>
    `;
  }
  if (shoeStyle === "slides") {
    return `
      <rect x="${isLeft ? 48 : 74}" y="169" width="18" height="11" rx="5" fill="url(#${p.gSkin})"/>
      <rect x="${isLeft ? 46 : 72}" y="171" width="22" height="7" rx="3.5" fill="url(#${p.gShoe})"/>
    `;
  }
  return `
    <rect x="${isLeft ? 46 : 72}" y="169" width="22" height="13" rx="6" fill="url(#${p.gShoe})"/>
    <rect x="${isLeft ? 45 : 71}" y="178" width="24" height="4" rx="2" fill="#E5E2DD"/>
  `;
}

function buildShoes(shoeStyle, p) {
  return buildShoeSide("l", shoeStyle, p) + buildShoeSide("r", shoeStyle, p);
}

function buildArms(armPose, sleeve, p) {
  const sleeveFill = sleeve === "long" ? `url(#${p.gTop})` : `url(#${p.gSkin})`;
  const downCuff = (x, y, rot, cx, cy) =>
    sleeve === "short"
      ? `<rect x="${x}" y="${y}" width="15" height="17" rx="7.5" fill="url(#${p.gTop})" transform="rotate(${rot} ${cx} ${cy})"/>`
      : sleeve === "rolled"
      ? `<rect x="${x}" y="${y}" width="15" height="26" rx="7.5" fill="url(#${p.gTop})" transform="rotate(${rot} ${cx} ${cy})"/>`
      : "";
  const upCuff = (x, rot, cx, cy) =>
    sleeve === "short"
      ? `<rect x="${x}" y="77" width="15" height="19" rx="7.5" fill="url(#${p.gTop})" transform="rotate(${rot} ${cx} ${cy})"/>`
      : sleeve === "rolled"
      ? `<rect x="${x}" y="69" width="15" height="27" rx="7.5" fill="url(#${p.gTop})" transform="rotate(${rot} ${cx} ${cy})"/>`
      : "";

  if (armPose === "wave") {
    return `
      <g class="rig-arm-l">
        <rect x="35" y="83" width="14" height="45" rx="7" fill="${sleeveFill}" transform="rotate(14 42 90)"/>
        ${downCuff(34.5, 82, 14, 42, 90)}
        <circle cx="34" cy="123" r="7" fill="url(#${p.gSkin})"/>
      </g>
      <g class="rig-arm-r">
        <rect x="91" y="48" width="14" height="49" rx="7" fill="${sleeveFill}" transform="rotate(26 98 90)"/>
        ${upCuff(90.5, 26, 98, 90)}
        <circle cx="115" cy="54" r="7" fill="url(#${p.gSkin})"/>
      </g>
    `;
  }
  if (armPose === "hype") {
    return `
      <g class="rig-arm-l">
        <rect x="35" y="48" width="14" height="49" rx="7" fill="${sleeveFill}" transform="rotate(-26 42 90)"/>
        ${upCuff(34.5, -26, 42, 90)}
        <circle cx="25" cy="54" r="7" fill="url(#${p.gSkin})"/>
      </g>
      <g class="rig-arm-r">
        <rect x="91" y="48" width="14" height="49" rx="7" fill="${sleeveFill}" transform="rotate(26 98 90)"/>
        ${upCuff(90.5, 26, 98, 90)}
        <circle cx="115" cy="54" r="7" fill="url(#${p.gSkin})"/>
      </g>
    `;
  }
  if (armPose === "hips") {
    return `
      <g class="rig-arm-l">
        <path d="M44 90 C26 95, 26 113, 46 118" fill="none" stroke="${sleeve === "long" ? p.top.hex : p.skin.hex}" stroke-width="13" stroke-linecap="round"/>
        <circle cx="46" cy="118" r="6.5" fill="url(#${p.gSkin})"/>
      </g>
      <g class="rig-arm-r">
        <path d="M96 90 C114 95, 114 113, 94 118" fill="none" stroke="${sleeve === "long" ? p.top.hex : p.skin.hex}" stroke-width="13" stroke-linecap="round"/>
        <circle cx="94" cy="118" r="6.5" fill="url(#${p.gSkin})"/>
      </g>
    `;
  }
  return `
    <g class="rig-arm-l">
      <rect x="35" y="83" width="14" height="45" rx="7" fill="${sleeveFill}" transform="rotate(14 42 90)"/>
      ${downCuff(34.5, 82, 14, 42, 90)}
      <circle cx="34" cy="123" r="7" fill="url(#${p.gSkin})"/>
    </g>
    <g class="rig-arm-r">
      <rect x="91" y="83" width="14" height="45" rx="7" fill="${sleeveFill}" transform="rotate(-14 98 90)"/>
      ${downCuff(90.5, 82, -14, 98, 90)}
      <circle cx="106" cy="123" r="7" fill="url(#${p.gSkin})"/>
    </g>
  `;
}

function buildTorso(topStyle, p) {
  let torsoExtra = "";
  if (topStyle === "hoodie") {
    torsoExtra = `
      <path d="M53 82 Q70 92 87 82" fill="none" stroke="${p.top.shadow}" stroke-width="4" stroke-linecap="round"/>
      <rect x="53" y="110" width="34" height="16" rx="6" fill="${p.top.shadow}" opacity="0.45"/>
      <line x1="63" y1="88" x2="63" y2="100" stroke="#F6F3EE" stroke-width="2" stroke-linecap="round"/>
      <line x1="77" y1="88" x2="77" y2="100" stroke="#F6F3EE" stroke-width="2" stroke-linecap="round"/>
    `;
  } else if (topStyle === "jacket") {
    torsoExtra = `
      <rect x="61" y="80" width="18" height="54" rx="4" fill="#F6F3EE"/>
      <line x1="61" y1="82" x2="61" y2="134" stroke="${p.top.shadow}" stroke-width="2.5"/>
      <line x1="79" y1="82" x2="79" y2="134" stroke="${p.top.shadow}" stroke-width="2.5"/>
    `;
  } else if (topStyle === "striped") {
    torsoExtra = `
      <rect x="44" y="94" width="52" height="6" rx="2" fill="#F6F3EE" opacity="0.85"/>
      <rect x="44" y="108" width="52" height="6" rx="2" fill="#F6F3EE" opacity="0.85"/>
      <rect x="44" y="122" width="52" height="6" rx="2" fill="#F6F3EE" opacity="0.85"/>
    `;
  }
  return `
    <circle cx="45" cy="90" r="7.5" fill="url(#${p.gTop})"/>
    <circle cx="95" cy="90" r="7.5" fill="url(#${p.gTop})"/>
    <rect x="44" y="79" width="52" height="56" rx="18" fill="url(#${p.gTop})"/>
    ${torsoExtra}
  `;
}

function buildEarrings(ears) {
  if (ears === "hoops") {
    return `<circle cx="43" cy="61" r="3.5" fill="none" stroke="#E0A100" stroke-width="1.8"/><circle cx="97" cy="61" r="3.5" fill="none" stroke="#E0A100" stroke-width="1.8"/>`;
  }
  if (ears === "studs") {
    return `<circle cx="43" cy="58" r="2.1" fill="#E8DED3" stroke="rgba(28,28,25,0.22)" stroke-width="0.5"/><circle cx="97" cy="58" r="2.1" fill="#E8DED3" stroke="rgba(28,28,25,0.22)" stroke-width="0.5"/>`;
  }
  return "";
}

function buildEyes(eyes) {
  const classic = `
    <ellipse cx="60" cy="49" rx="2.6" ry="3.4" fill="#1C1C19"/>
    <ellipse cx="80" cy="49" rx="2.6" ry="3.4" fill="#1C1C19"/>
    <circle cx="59" cy="47.8" r="0.9" fill="#FFFFFF"/>
    <circle cx="79" cy="47.8" r="0.9" fill="#FFFFFF"/>
  `;
  if (eyes === "happy") {
    return `
      <path d="M56 50 Q60 45 64 50" fill="none" stroke="#1C1C19" stroke-width="2.4" stroke-linecap="round"/>
      <path d="M76 50 Q80 45 84 50" fill="none" stroke="#1C1C19" stroke-width="2.4" stroke-linecap="round"/>
    `;
  }
  if (eyes === "wink") {
    return `
      <ellipse cx="60" cy="49" rx="2.6" ry="3.4" fill="#1C1C19"/>
      <circle cx="59" cy="47.8" r="0.9" fill="#FFFFFF"/>
      <path d="M76 50 Q80 46 84 50" fill="none" stroke="#1C1C19" stroke-width="2.4" stroke-linecap="round"/>
    `;
  }
  if (eyes === "shades") {
    return `
      <rect x="51" y="44" width="16" height="10" rx="3" fill="#1C1C19"/>
      <rect x="73" y="44" width="16" height="10" rx="3" fill="#1C1C19"/>
      <line x1="67" y1="48" x2="73" y2="48" stroke="#1C1C19" stroke-width="2.2"/>
      <line x1="54" y1="47" x2="58" y2="47" stroke="#FFFFFF" stroke-width="1.2" opacity="0.5" stroke-linecap="round"/>
      <line x1="76" y1="47" x2="80" y2="47" stroke="#FFFFFF" stroke-width="1.2" opacity="0.5" stroke-linecap="round"/>
    `;
  }
  if (eyes === "glasses") {
    return (
      classic +
      `
      <circle cx="60" cy="49" r="7.5" fill="none" stroke="#1C1C19" stroke-width="2"/>
      <circle cx="80" cy="49" r="7.5" fill="none" stroke="#1C1C19" stroke-width="2"/>
      <line x1="67.5" y1="49" x2="72.5" y2="49" stroke="#1C1C19" stroke-width="2"/>
    `
    );
  }
  return classic;
}

function buildMouth(mouth, p) {
  if (mouth === "grin") {
    return `<path d="M62 62 Q70 70 78 62 Z" fill="#FFFFFF" stroke="#6B3B24" stroke-width="1.8" stroke-linejoin="round"/>`;
  }
  if (mouth === "smirk") {
    return `<path d="M64 64 Q72 65 78 61" fill="none" stroke="#6B3B24" stroke-width="2.2" stroke-linecap="round"/>`;
  }
  if (mouth === "oface") {
    return `<ellipse cx="70" cy="65" rx="3.5" ry="4.5" fill="#6B3B24"/>`;
  }
  if (mouth === "beard") {
    return `
      <path d="M48 56 C48 76, 92 76, 92 56 C86 64, 54 64, 48 56 Z" fill="url(#${p.gHair})" opacity="0.9"/>
      <path d="M64 63 Q70 67 76 63" fill="none" stroke="#FCE0CE" stroke-width="2" stroke-linecap="round"/>
    `;
  }
  return `<path d="M63 63 Q70 68 77 63" fill="none" stroke="#6B3B24" stroke-width="2.2" stroke-linecap="round"/>`;
}

function buildFrontHair(hairStyle, p) {
  if (hairStyle === "wavy") {
    return `<path d="M43 44 C42 15, 98 15, 97 44 C89 32, 75 34, 70 29 C64 35, 51 32, 43 44 Z" fill="url(#${p.gHair})"/>`;
  }
  if (hairStyle === "long") {
    return `<path d="M42 46 C41 14, 99 14, 98 46 C89 34, 76 35, 70 28 C64 35, 51 34, 42 46 Z" fill="url(#${p.gHair})"/>`;
  }
  if (hairStyle === "bun") {
    return `
      <circle cx="70" cy="15" r="11" fill="url(#${p.gHair})"/>
      <path d="M44 43 C44 16, 96 16, 96 43 C87 33, 53 33, 44 43 Z" fill="url(#${p.gHair})"/>
    `;
  }
  if (hairStyle === "curly") {
    return `
      <circle cx="52" cy="26" r="9" fill="url(#${p.gHair})"/>
      <circle cx="63" cy="20" r="10" fill="url(#${p.gHair})"/>
      <circle cx="77" cy="20" r="10" fill="url(#${p.gHair})"/>
      <circle cx="88" cy="26" r="9" fill="url(#${p.gHair})"/>
      <circle cx="46" cy="35" r="7" fill="url(#${p.gHair})"/>
      <circle cx="94" cy="35" r="7" fill="url(#${p.gHair})"/>
    `;
  }
  if (hairStyle === "spiky") {
    return `<path d="M45 38 L51 17 L61 25 L70 12 L79 25 L89 17 L95 38 C85 31, 55 31, 45 38 Z" fill="url(#${p.gHair})"/>`;
  }
  if (hairStyle === "beanie") {
    return `
      <path d="M43 38 C44 14, 96 14, 97 38 Z" fill="url(#${p.gHair})"/>
      <rect x="41" y="31" width="58" height="9" rx="4.5" fill="${p.hair.shadow}"/>
    `;
  }
  if (hairStyle === "cap") {
    return `
      <path d="M44 36 C45 15, 95 15, 96 36 Z" fill="url(#${p.gHair})"/>
      <path d="M42 34 L103 34 C106 34, 106 39, 96 39 L42 38 Z" fill="${p.hair.shadow}"/>
    `;
  }
  return "";
}

function buildHeadGroup(avatar, p, { animated = true, includeHair = true } = {}) {
  const headRx = avatar.headShape === "chubby" ? 28 : avatar.headShape === "oval" ? 22 : 25;
  const headRy = avatar.headShape === "oval" ? 28 : 25;
  const headRectRx = avatar.headShape === "square" ? 14 : headRx;
  const cls = animated ? ' class="rig-head"' : "";

  return `
    <g${cls}>
      <rect x="63" y="68" width="14" height="16" rx="5" fill="${p.skin.shadow}"/>
      <circle cx="44" cy="52" r="6" fill="url(#${p.gSkin})"/>
      <circle cx="96" cy="52" r="6" fill="url(#${p.gSkin})"/>
      ${buildEarrings(avatar.ears)}
      <rect x="${70 - headRx}" y="${50 - headRy}" width="${headRx * 2}" height="${headRy * 2}" rx="${headRectRx}" fill="url(#${p.gSkin})"/>
      <ellipse cx="53" cy="57" rx="4" ry="2.2" fill="#E67A6B" opacity="0.3"/>
      <ellipse cx="87" cy="57" rx="4" ry="2.2" fill="#E67A6B" opacity="0.3"/>
      <line x1="56" y1="42" x2="64" y2="41.5" stroke="#3E2A20" stroke-width="2.4" stroke-linecap="round"/>
      <line x1="76" y1="41.5" x2="84" y2="42" stroke="#3E2A20" stroke-width="2.4" stroke-linecap="round"/>
      ${buildEyes(avatar.eyes)}
      <ellipse cx="70" cy="55" rx="3" ry="2.4" fill="${p.skin.shadow}"/>
      ${buildMouth(avatar.mouth, p)}
      ${includeHair ? buildFrontHair(avatar.hairStyle, p) : ""}
    </g>
  `;
}

export function renderAvatarRigInner(avatar, idPrefix = "av") {
  const p = buildPalette(avatar, idPrefix);
  const armPose = avatar.armPose || "relaxed";
  const backHair = buildBackHair(avatar.hairStyle, p);
  return `
    ${p.defs}
    <g class="rig-root" data-arm-pose="${armPose}">
      <g class="rig-legs">
        <g class="rig-leg-l">
          ${buildLegSide("l", avatar.pantsStyle, p)}
          ${buildShoeSide("l", avatar.shoeStyle, p)}
        </g>
        <g class="rig-leg-r">
          ${buildLegSide("r", avatar.pantsStyle, p)}
          ${buildShoeSide("r", avatar.shoeStyle, p)}
        </g>
      </g>
      <g class="rig-upper">
        ${backHair ? `<g class="rig-head-back">${backHair}</g>` : ""}
        <g class="rig-torso">
          ${buildTorso(avatar.topStyle, p)}
        </g>
        ${buildArms(armPose, avatar.sleeve, p)}
        ${buildHeadGroup(avatar, p)}
      </g>
    </g>
  `;
}

export function renderAvatarSvg(avatar, idPrefix = "av", className = "avatar-svg") {
  return `<svg viewBox="0 0 140 200" class="${className}" role="img" aria-label="${String(avatar.name || "Guest").replace(/"/g, "&quot;")}">${renderAvatarRigInner(avatar, idPrefix)}</svg>`;
}

export function renderAvatarOptionPreview(baseAvatar, field, value, idPrefix = "opt") {
  const merged = { ...DEFAULT_AVATAR, ...baseAvatar, [field]: value };

  if (field === "danceStyle") {
    const pedMap = {
      oat: "pedestal-gentle",
      terracotta: "pedestal-hype",
      cobalt: "pedestal-cobalt",
      obsidian: "pedestal-obsidian",
    };
    const pedClass = pedMap[merged.pedestal] || "pedestal-gentle";
    return `
      <span class="opt-vibe-stage" aria-hidden="true">
        <span class="opt-vibe-pedestal ${pedClass}"></span>
        <span class="opt-vibe-rig dance-${value} vibe-gentle">
          <svg viewBox="0 0 140 200" class="opt-preview-svg">${renderAvatarRigInner(merged, idPrefix)}</svg>
        </span>
      </span>
    `;
  }

  if (field === "vibe") {
    const danceKey = merged.danceStyle || "groove";
    const vibeClass =
      value === "cheer"
        ? "vibe-cheer"
        : value === "skip"
        ? "vibe-skip"
        : "vibe-gentle";
    const pedClass =
      value === "cheer"
        ? "pedestal-hype"
        : value === "skip"
        ? "pedestal-sulk"
        : "pedestal-gentle";
    return `
      <span class="opt-vibe-stage" aria-hidden="true">
        <span class="opt-vibe-pedestal ${pedClass}"></span>
        <span class="opt-vibe-rig dance-${danceKey} ${vibeClass}">
          <svg viewBox="0 0 140 200" class="opt-preview-svg">${renderAvatarRigInner(merged, idPrefix)}</svg>
        </span>
      </span>
    `;
  }

  if (field === "pedestal") {
    const pedMap = {
      oat: "pedestal-gentle",
      terracotta: "pedestal-hype",
      cobalt: "pedestal-cobalt",
      obsidian: "pedestal-obsidian",
    };
    const pedClass = pedMap[value] || "pedestal-gentle";
    return `
      <span class="opt-pedestal-stage" aria-hidden="true">
        <span class="opt-pedestal-block ${pedClass}"></span>
      </span>
    `;
  }

  if (field === "prop") {
    const propInfo = PROPS_MAP[value];
    if (!propInfo) {
      return `
        <span class="opt-prop-badge is-none" aria-hidden="true">
          <svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><line x1="5.6" y1="5.6" x2="18.4" y2="18.4"/></svg>
        </span>
      `;
    }
    return `
      <span class="opt-prop-badge" aria-hidden="true">
        <svg viewBox="0 0 24 24">${propInfo.svg}</svg>
      </span>
    `;
  }

  const p = buildPalette(merged, idPrefix);

  if (field === "headShape") {
    const cleanHead = {
      ...merged,
      ears: "none",
      hairStyle: "bald",
      mouth: merged.mouth === "beard" ? "smile" : merged.mouth,
    };
    return `<svg viewBox="34 15 72 72" class="opt-preview-svg" aria-hidden="true">${p.defs}${buildHeadGroup(cleanHead, p, { animated: false, includeHair: false })}</svg>`;
  }

  if (field === "ears") {
    const earAvatar = { ...merged, headShape: "round", hairStyle: "bald" };
    return `<svg viewBox="70 34 38 36" class="opt-preview-svg is-cropped" aria-hidden="true">${p.defs}${buildHeadGroup(earAvatar, p, { animated: false, includeHair: false })}</svg>`;
  }

  if (field === "hairStyle") {
    return `<svg viewBox="26 2 88 94" class="opt-preview-svg" aria-hidden="true">${p.defs}${buildBackHair(merged.hairStyle, p)}${buildHeadGroup(merged, p, { animated: false, includeHair: true })}</svg>`;
  }

  if (field === "eyes") {
    const eyesAvatar = { ...merged, hairStyle: "bald", mouth: "smile" };
    return `<svg viewBox="36 28 68 42" class="opt-preview-svg is-cropped" aria-hidden="true">${p.defs}${buildHeadGroup(eyesAvatar, p, { animated: false, includeHair: false })}</svg>`;
  }

  if (field === "mouth") {
    const mouthAvatar = { ...merged, hairStyle: "bald" };
    return `<svg viewBox="36 42 68 42" class="opt-preview-svg is-cropped" aria-hidden="true">${p.defs}${buildHeadGroup(mouthAvatar, p, { animated: false, includeHair: false })}</svg>`;
  }

  if (field === "topStyle") {
    const neck = `<rect x="63" y="68" width="14" height="14" rx="5" fill="${p.skin.shadow}"/>`;
    return `<svg viewBox="22 72 96 68" class="opt-preview-svg is-cropped" aria-hidden="true">${p.defs}${neck}${buildLegs(merged.pantsStyle, p)}${buildTorso(merged.topStyle, p)}${buildArms("relaxed", merged.sleeve, p)}</svg>`;
  }

  if (field === "sleeve") {
    const neck = `<rect x="63" y="68" width="14" height="14" rx="5" fill="${p.skin.shadow}"/>`;
    return `<svg viewBox="18 75 104 64" class="opt-preview-svg is-cropped" aria-hidden="true">${p.defs}${neck}${buildTorso(merged.topStyle, p)}${buildArms("relaxed", merged.sleeve, p)}</svg>`;
  }

  if (field === "armPose") {
    return `<svg viewBox="8 8 124 132" class="opt-preview-svg is-cropped" aria-hidden="true">${p.defs}${buildBackHair(merged.hairStyle, p)}${buildTorso(merged.topStyle, p)}${buildArms(merged.armPose, merged.sleeve, p)}${buildHeadGroup(merged, p, { animated: false, includeHair: true })}</svg>`;
  }

  if (field === "pantsStyle") {
    return `<svg viewBox="32 120 76 66" class="opt-preview-svg is-cropped" aria-hidden="true">${p.defs}${buildLegs(merged.pantsStyle, p)}${buildShoes(merged.shoeStyle, p)}${buildTorso(merged.topStyle, p)}</svg>`;
  }

  if (field === "shoeStyle") {
    return `<svg viewBox="38 152 64 34" class="opt-preview-svg is-cropped" aria-hidden="true">${p.defs}${buildLegs(merged.pantsStyle, p)}${buildShoes(merged.shoeStyle, p)}</svg>`;
  }

  return `<svg viewBox="0 0 140 200" class="opt-preview-svg" aria-hidden="true">${renderAvatarRigInner(merged, idPrefix)}</svg>`;
}
