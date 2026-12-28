// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// Proliferate: "Rate Proliferate" (owner, Dec 27, 2026). Only the Microsoft Store copy: nobody else can rate there. The menu has the link
// for good; the line after a game shows ONCE ever, for everybody alike (won or lost), never during play and never on the same evening as the support line.
// The Store's rules: ask for an honest rating, never for a good one, offer nothing for it, and send everybody to the same place.
import { STORE_PAGE_URL, loadAppSettings } from './store.js';
import { gamesFinished, shownThisEvening } from './supportnudge.js';

const KEY = 'stackwise.rateLine';
export const RATE_AFTER = 3;   // finished games

/** GET /api/status says "store": true in the copy from the Microsoft Store. A phone that opened this PC's page can't rate it. */
export function markStoreCopy(status, host = location.hostname) {
  document.documentElement.classList.toggle('store-copy', status?.store === true && /^(localhost|127\.0\.0\.1|\[::1\])$/.test(host));
}
/** The line on the game-over card, or ''. Call after supportNote (it counts the game). */
export function rateNote(m, { supportShown = false, guest = false } = {}) {
  try {
    if (!m || m.practiceGame || m.stuck || supportShown || guest || !document.documentElement.classList.contains('store-copy')) return '';
    if (localStorage.getItem(KEY) || gamesFinished() < RATE_AFTER || shownThisEvening() || loadAppSettings().showSupportBanner === false) return '';
    localStorage.setItem(KEY, String(Date.now()));
    return `<p class="tw-over-rate">An honest rating in the Microsoft Store helps other players decide. <a href="${STORE_PAGE_URL}" target="_blank" rel="noopener">Rate Proliferate</a></p>`;
  } catch { return ''; }
}
