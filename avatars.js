// Animated avatars. Drawn as small SVG pictures, so no image files are needed.
// The animation (floating + blinking) is done in style.css.
// These strings are fixed text written by us, never user input, so innerHTML is safe here.
const AVATARS = {
  // male: short hair
  m: `<svg viewBox="0 0 64 64" aria-hidden="true">
    <rect width="64" height="64" fill="#2a1760"/>
    <g class="bob">
      <path d="M6 64C8 50 20 46 32 46s24 4 26 18z" fill="#8b5cf6"/>
      <rect x="27" y="38" width="10" height="11" rx="4" fill="#e8b896"/>
      <circle cx="20" cy="31" r="2.6" fill="#f2c9a5"/><circle cx="44" cy="31" r="2.6" fill="#f2c9a5"/>
      <ellipse cx="32" cy="30" rx="12" ry="14" fill="#f2c9a5"/>
      <path d="M19.5 29C17.5 14 26 9.5 33 9.5S47.5 15 44.5 29C43 23 38 20 32 20s-11 3-12.500 9z" fill="#2d1f3d"/>
      <ellipse class="blink" cx="27" cy="31" rx="1.8" ry="2.3" fill="#1c0f3f"/>
      <ellipse class="blink" cx="37" cy="31" rx="1.8" ry="2.3" fill="#1c0f3f"/>
      <path d="M24.500 26.500q2.500-1.500 5 0M34.500 26.500q2.500-1.500 5 0" stroke="#2d1f3d" stroke-width="1.400" fill="none" stroke-linecap="round"/>
      <path d="M28 37.500Q32 41 36 37.500" stroke="#1c0f3f" stroke-width="1.600" fill="none" stroke-linecap="round"/>
    </g></svg>`,

  // female: long hair
  f: `<svg viewBox="0 0 64 64" aria-hidden="true">
    <rect width="64" height="64" fill="#2a1760"/>
    <g class="bob">
      <path class="sway" d="M16.500 30C14 11 25 7.500 32 7.500S50 11 47.500 30L50 54C45 52 42 49.500 41 44H23c-1 5.500-4 8-9 10z" fill="#3a1d4f"/>
      <path d="M6 64C8 50 20 46 32 46s24 4 26 18z" fill="#e9ddff"/>
      <rect x="27" y="38" width="10" height="11" rx="4" fill="#e8b896"/>
      <ellipse cx="32" cy="30" rx="11.500" ry="14" fill="#f2c9a5"/>
      <path d="M20 29C20 16 27 12.500 33 12.500S45 17 44 29C41.500 23 37 20 32 20s-9.500 3-12 9z" fill="#3a1d4f"/>
      <circle cx="24.500" cy="35" r="2.600" fill="#ff9bb8" opacity=".4"/><circle cx="39.500" cy="35" r="2.600" fill="#ff9bb8" opacity=".4"/>
      <ellipse class="blink" cx="27.500" cy="31" rx="1.800" ry="2.400" fill="#1c0f3f"/>
      <ellipse class="blink" cx="36.500" cy="31" rx="1.800" ry="2.400" fill="#1c0f3f"/>
      <path d="M25 29.500l-1.600-1M39 29.500l1.600-1" stroke="#1c0f3f" stroke-width="1" stroke-linecap="round"/>
      <path d="M28.500 37.500Q32 40.500 35.500 37.500" stroke="#c2415f" stroke-width="1.600" fill="none" stroke-linecap="round"/>
    </g></svg>`,

  // group icon: three people
  g: `<svg viewBox="0 0 64 64" aria-hidden="true">
    <rect width="64" height="64" fill="#2a1760"/>
    <g fill="#cdb8ff"><circle cx="32" cy="24" r="8"/><path d="M18 52c0-9 6-14 14-14s14 5 14 14z"/>
    <circle cx="15" cy="28" r="5.500" opacity=".7"/><circle cx="49" cy="28" r="5.500" opacity=".7"/></g></svg>`,
};

/** A round avatar of the given size in pixels. kind: "m", "f" or "g" (group). */
function avatar(kind, size = 40) {
  const node = document.createElement('span');
  node.className = 'avatar';
  node.style.setProperty('--s', size + 'px');
  node.innerHTML = AVATARS[kind] || AVATARS.m;
  return node;
}

// Fill the avatar pictures on the login screen: <span data-avatar="m" data-size="56">
for (const slot of document.querySelectorAll('[data-avatar]')) {
  slot.replaceWith(avatar(slot.dataset.avatar, Number(slot.dataset.size) || 56));
}
