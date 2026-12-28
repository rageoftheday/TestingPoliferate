// Proliferate: the light version for phones (the Android and iPhone app). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// The app says so in its user agent ("Proliferate-Phone/<version>"); "?lite=1" does the same in a browser ("?lite=0" undoes it).
// <html class="lite">: four screens (Home, Play vs AI, Join friends, My decks) and Settings; no Deck Builder, Deck Lab,
// Collection or numbers. The PC and Mac app never has it, whatever the size of its window.
export const lite = (() => {
  if (/\bProliferate-(Phone|iPhone)\b/.test(navigator.userAgent || '')) return true;
  try {
    const p = new URLSearchParams(location.search).get('lite');
    if (p != null) sessionStorage.setItem('app.lite', p === '1' ? '1' : '');
    return sessionStorage.getItem('app.lite') === '1';
  } catch { return false; }
})();
if (lite) document.documentElement.classList.add('lite');

/** The screens of the light version; any other address shows Home. */
export const LITE_ROUTES = {
  home: () => import('../views/litehome.js'),
  play: () => import('../views/liteplay.js'),
  decks: () => import('../views/litedecks.js'),
  getdecks: () => import('../views/litegetdecks.js'),
};
export const LITE_ALSO = ['online', 'settings', 'about', 'support'];
