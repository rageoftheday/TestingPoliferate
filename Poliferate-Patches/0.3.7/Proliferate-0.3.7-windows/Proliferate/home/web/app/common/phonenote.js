// Proliferate 0.3.6: one calm line for friends who open an invite on a phone (join.html, seek.html). It never stands in the way of joining.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.

/** A phone: a finger, and a short side no tablet has (a tablet's is 740 px or more). A narrow window on a computer is none. */
export const isPhone = () => typeof matchMedia === 'function' && matchMedia('(pointer: coarse)').matches && Math.min(innerWidth, innerHeight) <= 600;

async function copy(text) {
  try { await navigator.clipboard.writeText(text); return true; } catch { /* the host's own page is plain http: no clipboard there */ }
  const a = Object.assign(document.createElement('textarea'), { value: text, readOnly: true });
  a.style.cssText = 'position:fixed;opacity:0'; document.body.append(a); a.select();
  let ok = false; try { ok = document.execCommand('copy'); } catch { /* shown instead */ }
  a.remove(); return ok;
}

/** Puts the line before this element (the name row), on a phone only. The line goes with the row (online.css). */
export function phoneNote(before) {
  if (!isPhone()) return;
  const link = location.origin + location.pathname, el = document.createElement('div'), b = document.createElement('button'), t = document.createElement('span');
  el.className = 'ol-phone-note'; t.setAttribute('role', 'status');
  t.textContent = "Best on a computer for now. On a phone it works, but it's still a bit rough.";
  b.type = 'button'; b.className = 'btn sm'; b.textContent = 'Send myself the link';
  b.onclick = async () => {
    if (navigator.share) try { await navigator.share({ title: 'Magic on Proliferate', url: link }); return; } catch (e) { if (e && e.name === 'AbortError') return; }
    t.textContent = await copy(link) ? 'Link copied. Send it to yourself and open it on your computer.' : `Open this on your computer: ${link}`;
  };
  el.append(t, b); before.before(el);
}
