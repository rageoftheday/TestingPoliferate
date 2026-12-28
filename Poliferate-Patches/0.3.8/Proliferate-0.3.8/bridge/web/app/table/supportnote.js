// Proliferate: the quiet support line, on the result screen after a win and under the win rate of a deck test.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// When it may be there, and that any of its buttons ends it for good: common/supportnudge.js.
import * as nudge from '../common/supportnudge.js';
import { iWon } from './util.js';

const ASK = "Proliferate is free and staying free. If you ever feel like buying me a coffee, it goes right back into the app. No pressure at all.";
const line = lead => `<div class="support-note" role="note" aria-label="Support Proliferate"><p>${lead} ${ASK}</p>
  <div class="support-note-btns"><a href="${String(nudge.donateLink()).replace(/"/g, '%22')}" target="_blank" rel="noopener" data-support="yes"><span class="dollar" aria-hidden="true">$</span> Support Proliferate</a><button type="button" data-support="no">No thanks</button><button type="button" data-support="already">I already do</button></div></div>`;

/** On the result screen. quiet: a friend's table, or one with friends at it (the game still counts). */
export function supportNote(m, me, { quiet = false } = {}) {
  try {
    if (!m || !me) return '';
    const r = nudge.gameOver({ id: `${m.turns}|${m.winner}|${m.durationMs || ''}`, won: iWon(m, me), practice: !!m.practiceGame, stuck: !!m.stuck, friends: quiet });
    return r.show ? line(r.time > 1 ? `Nice win, and thank you for playing ${r.games} games.` : 'Nice win!') : '';
  } catch { return ''; }
}
/** Under the win rate of a test that just finished. */
export function supportTestNote(id, good) {
  try { return nudge.testFinished(id, good).show ? line('Your numbers are in.') : ''; } catch { return ''; }
}

const AFTER = {
  yes: "Thank you! Ko-fi opens in your browser. You won't see this again.",
  no: "All good. You won't see this again. Have fun!",
  already: "Thank you so much! You won't see this again.",
};
export function bindSupportNote(root) {
  const box = root && root.querySelector('.support-note');
  if (box) box.addEventListener('click', e => {
    const k = e.target.closest('[data-support]')?.dataset.support;
    if (!k) return;
    if (k === 'already') nudge.markSupporter(true); else nudge.end();
    setTimeout(() => {   // (after the link has opened)
      const p = document.createElement('p'); p.textContent = AFTER[k]; p.setAttribute('role', 'status'); p.tabIndex = -1; p.style.outline = 'none';
      box.replaceChildren(p); p.focus({ preventScroll: true });
    }, 0);
  });
}
