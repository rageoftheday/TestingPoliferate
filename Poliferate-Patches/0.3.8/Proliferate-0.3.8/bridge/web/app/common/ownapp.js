// Proliferate: the first question of somebody who opens a friend's link: in the app with their own decks, or here in the browser? (join.html, seek.html)
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.

import { isPhone } from './phonenote.js';

const KEY = 'join.way';   // what worked the last time: 'app' or 'browser' (kept at the relay's address, for every later link)
const last = () => { try { return localStorage.getItem(KEY) || ''; } catch { return ''; } };
const keep = way => { try { localStorage.setItem(KEY, way); } catch { /* private mode: asked again next time */ } };
/** How long an app may take to come to the front before we say that nothing opened. */
export const WAIT_MS = 3000;
const onPhone = () => /Android|iPhone|iPad|Mobile/i.test(navigator.userAgent) || isPhone() || onMac() && navigator.maxTouchPoints > 1;   // (an iPad says that it is a Mac)
const onMac = () => /Macintosh/.test(navigator.userAgent);

/**
 * box: an empty element before the name field. address: proliferate://join/<CODE> or proliferate://table/<LINK>. link: this page's address (the app
 * takes it too). home: a page from the host's own PC, whose address no app link may carry. here: they have played in this browser at this table.
 * onWay(way): 'ask' = nothing chosen yet, 'app', 'browser' (show the name field).
 * Phones: the browser at once, as ever. A Mac, and a home game: the app does not hear the link there, so its button copies it.
 */
export function ownApp({ box, address, link, home = false, here = false, onWay }) {
  if (onPhone()) { box.hidden = true; onWay('browser'); return { hide() {}, browser() {} }; }
  const copies = home || onMac(), IN = 'In Proliferate, open <b>Play with friends</b> and paste it there.';
  let timer = 0, off = null;
  const stop = () => { clearTimeout(timer); if (off) removeEventListener('blur', off); off = null; };
  const show = html => { box.hidden = false; box.innerHTML = html; };
  const on = (q, f) => box.querySelectorAll(q).forEach(b => { b.onclick = f; });
  const BROWSER = text => `<button type="button" class="btn" data-way="browser">${text}</button>`;
  const wire = () => { on('[data-way="browser"]', () => browser(true)); on('[data-way="app"]', open); on('[data-copy]', copy); };

  function ask() {
    show(`<div class="ol-way" role="group" aria-label="How do you want to play?">
      <button type="button" class="btn ol-way-b" data-way="app"><b>${copies ? 'Play in Proliferate' : 'Open in Proliferate'}</b><span>Play with your own saved decks.</span></button>
      <button type="button" class="btn ol-way-b" data-way="browser"><b>Play in this browser</b><span>No download, no account. You get a deck here.</span></button></div>`);
    wire(); onWay('ask');
  }
  function browser(chosen) {
    stop(); if (chosen) keep('browser');
    show(`<p class="ol-way-back small dim">Playing in this browser. <button type="button" class="ol-way-link" data-way="app">${copies ? 'Play in Proliferate instead' : 'Open in Proliferate instead'}</button></p>`);
    wire(); onWay('browser', chosen);
  }
  function open() {
    stop(); onWay('app');
    if (copies) { copy(); return; }
    show(`<div class="notice" role="status"><span class="spinner"></span><div><b>Opening Proliferate…</b><br><span class="small">If your browser asks, allow it.</span></div></div>
      <div class="row ol-way-row">${BROWSER('Play in this browser instead')}</div>`);
    wire();
    let left = !document.hasFocus();   // (a page that never had the focus can't lose it: then we can't tell, and don't say that it failed)
    off = () => { left = true; };      // (the browser's own question, or the app, is in front now)
    addEventListener('blur', off);
    // Through a frame nobody sees: a browser that knows no such app stays on this page (Firefox and Safari would show an error page)
    let f = document.querySelector('#ownAppFrame');
    if (!f) { f = Object.assign(document.createElement('iframe'), { id: 'ownAppFrame', hidden: true, title: '' }); document.body.append(f); }
    f.src = address;
    timer = setTimeout(() => { const ok = left; stop(); if (ok) opened(); else nothing(); }, WAIT_MS);
  }
  function opened() {
    keep('app');
    show(`<div class="notice"><div><b>Go on in Proliferate.</b><br><span class="small">The code is filled in there: press Join. You can close this page.</span></div></div>
      <div class="row ol-way-row"><button type="button" class="btn" data-way="app">Open it again</button>${BROWSER('Play in this browser instead')}</div>
      <p class="small dim ol-way-more">Nothing opened? <button type="button" class="ol-way-link" data-copy>Copy this link</button> and paste it in Proliferate under <b>Play with friends</b>.</p>`);
    wire();
  }
  function nothing() {
    if (last() === 'app') keep('');   // (it does not work here any more: ask again next time)
    show(`<div class="notice warn" role="status"><div><b>Proliferate did not open.</b><br><span class="small">It may not be on this computer, or it is older than 0.3.6. You can play right here, or copy this link and paste it in Proliferate under <b>Play with friends</b>.</span></div></div>
      <div class="row ol-way-row">${BROWSER('Play in this browser')}<button type="button" class="btn" data-copy>Copy this link</button><button type="button" class="ol-way-link" data-way="app">Try again</button></div>`);
    wire();
  }
  async function copy() {
    let ok = true;
    try { await navigator.clipboard.writeText(link); } catch { ok = false; }   // (a home game: http has no clipboard)
    if (copies) keep('app');
    show(`<div class="notice good" role="status"><div><b>${ok ? 'Link copied.' : 'Copy this link:'}</b>${ok ? '' : ` <span class="ol-way-url">${link.replace(/[&<>"]/g, '')}</span>`}<br><span class="small">${IN}</span></div></div>
      <div class="row ol-way-row">${ok ? '<button type="button" class="btn" data-copy>Copy it again</button>' : ''}${BROWSER('Play in this browser instead')}</div>`);
    wire();
  }

  if (here || last() === 'browser') browser(false);
  else if (last() === 'app') { if (copies) ask(); else open(); }   // (nothing is copied without a click)
  else ask();
  return { hide() { stop(); box.hidden = true; }, browser: () => browser(false) };
}
