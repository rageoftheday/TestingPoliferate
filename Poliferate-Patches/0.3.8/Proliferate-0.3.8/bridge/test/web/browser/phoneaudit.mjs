// What a finger and an eye need on a phone, measured on the page itself.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// Used by phonelight.browser.mjs. Runs inside the page: returns a list of what is wrong, [] when all is well.
export const SIZES = ['360x640', '360x800', '375x667', '390x844', '430x932', '640x360', '800x360', '667x375', '844x390', '932x430'];

/** least = the smallest touch target, text = the smallest letters (px). */
export function audit({ least = 44, text = 12 } = {}) {
  const W = innerWidth, H = innerHeight, bad = [], seen = new Set();
  const say = (what, e, more = '') => { const s = `${what}: ${e.id ? '#' + e.id : e.tagName.toLowerCase() + '.' + String(e.className?.baseVal ?? e.className).split(' ').slice(0, 3).join('.')} "${(e.getAttribute?.('aria-label') || e.textContent || '').trim().replace(/\s+/g, ' ').slice(0, 30)}" ${more}`; if (!seen.has(s)) { seen.add(s); bad.push(s); } };
  const vis = e => { const r = e.getBoundingClientRect(); return r.width > 1 && r.height > 1 && e.checkVisibility({ opacityProperty: true, visibilityProperty: true, checkOpacity: true, checkVisibilityCSS: true }); };
  // the part of an element its scrolling or clipping parents leave in sight
  const shown = e => {
    let { left: l, top: t, right: r, bottom: b } = e.getBoundingClientRect(), scrolls = false;
    for (let p = e.parentElement; p && p !== document.documentElement; p = p.parentElement) {
      const c = getComputedStyle(p); if (c.display === 'contents') continue;
      const ox = c.overflowX !== 'visible', oy = c.overflowY !== 'visible'; if (!ox && !oy) continue;
      const q = p.getBoundingClientRect();
      if (/auto|scroll/.test(c.overflowX) && p.scrollWidth > p.clientWidth + 2 || /auto|scroll/.test(c.overflowY) && p.scrollHeight > p.clientHeight + 2) scrolls = true;
      if (ox) { l = Math.max(l, q.left); r = Math.min(r, q.right); } if (oy) { t = Math.max(t, q.top); b = Math.min(b, q.bottom); }
      if (c.position === 'fixed') break;
    }
    return { l, t, r, b, scrolls };
  };
  // the page itself never scrolls sideways
  if (document.documentElement.scrollWidth > W + 1) bad.push(`the page is ${document.documentElement.scrollWidth} px wide on ${W}`);
  const modal = [...document.querySelectorAll('dialog[open], .tw-modal:not([hidden]):not(.tw-minimized), .tw-lift:not([hidden]), .tw-moremenu:not([hidden]), .tw-over:not([hidden])')].filter(vis).pop();
  const scope = modal || document.body;
  const list = document.querySelector('.tw-stack.tw-p2-sopen');   // the open list of the stack lies over the boards on purpose
  const TAP = 'button, a[href], input, select, textarea, [role=button], .tw-otab, .tw-me-chip, .tw-field .tw-card, .tw-hand > .tw-card, .tw-tile .tw-card, .tw-r-land.tw-p2-lstack, .tw-stack:not(.tw-p2-sopen)';
  for (const e of scope.querySelectorAll(TAP)) {
    if (!vis(e) || e.disabled || e.closest('.tw-tuck, [inert], [aria-hidden=true]') || e.parentElement?.closest('.tw-p2-lstack, .tw-stack') || getComputedStyle(e).pointerEvents === 'none' || list && !list.contains(e)) continue;
    const r = e.getBoundingClientRect(), s = shown(e), hand = e.matches('.tw-hand > .tw-card');
    if (!s.scrolls && (r.left < -1.5 || r.top < -1.5 || r.right > W + 1.5 || r.bottom > H + 1.5)) { if (!hand) say('leaves the screen', e, `${Math.round(r.left)},${Math.round(r.top)} ${Math.round(r.right)},${Math.round(r.bottom)} of ${W}x${H}`); }
    else if (!s.scrolls && (s.r - s.l < r.width - 6 || s.b - s.t < r.height - 6)) say('is cut off', e, `${Math.round(s.r - s.l)}x${Math.round(s.b - s.t)} of ${Math.round(r.width)}x${Math.round(r.height)}`);
    if (s.r - s.l < 12 || s.b - s.t < 12) continue;   // scrolled out of sight
    // the point a finger aims at is really this thing
    const next = hand && e.nextElementSibling?.matches('.tw-card') ? e.nextElementSibling.getBoundingClientRect() : null;
    const right = next && next.left > r.left + 4 ? Math.min(s.r, next.left) : s.r, x = (s.l + right) / 2, y = (s.t + s.b) / 2;
    if (x < 0 || y < 0 || x > W || y > H) continue;
    const own = (px, py) => { const a = document.elementFromPoint(px, py); return !!a && (e.contains(a) || a.contains(e) && a !== document.body && a.matches('label, button, a, .tw-r-land') || a.closest?.('label')?.contains(e)); };
    if (!own(x, y)) { const a = document.elementFromPoint(x, y); if (!a?.closest('.tw-toasts, .tw-countb, .tw-arrows')) say('is covered', e, `at ${Math.round(x)},${Math.round(y)} by ${a ? a.tagName.toLowerCase() + '.' + String(a.className?.baseVal ?? a.className).split(' ').slice(0, 2).join('.') : 'nothing'}`); continue; }
    if (s.scrolls && (s.r - s.l < r.width - 2 || s.b - s.t < r.height - 2)) continue;   // half scrolled: its size says nothing
    const w = right - s.l, h = s.b - s.t, k = least / 2 - 2;
    const wide = w >= least - 1 || own(x - k, y) && own(x + k, y), high = h >= least - 1 || own(x, y - k) && own(x, y + k);
    if ((!wide || !high) && !e.matches(".tw-field .tw-countb")) { const lab = e.closest('label'); if (!(lab && lab.getBoundingClientRect().height >= least - 1)) say('is too small for a finger', e, `${Math.round(w)}x${Math.round(h)}`); }
  }
  const walk = document.createTreeWalker(scope, NodeFilter.SHOW_TEXT);
  for (let n; (n = walk.nextNode());) {
    const e = n.parentElement;
    if (!n.nodeValue.trim() || !e || e.closest('svg, script, style, .tw-frame, .tw-p2-lstack > .tw-card, option, .sr-only') || !vis(e)) continue;
    const c = getComputedStyle(e), px = parseFloat(c.fontSize); if (px >= text - 0.05 || px < 1) continue;
    const range = document.createRange(); range.selectNodeContents(n); const r = range.getBoundingClientRect(); if (r.width < 2 || r.right < 0 || r.left > W || r.bottom < 0 || r.top > H) continue;
    if (e.closest('.tw-card') && !e.closest('.tw-field, .tw-hand')) continue;
    say(`letters of ${px} px`, e);
  }
  return bad;
}
