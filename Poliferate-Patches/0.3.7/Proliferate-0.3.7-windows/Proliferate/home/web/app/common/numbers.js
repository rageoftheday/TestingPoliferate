// Proliferate: "Your numbers" (0.3.6): the pieces shared by its page, Home, the Deck Lab and the result screen.
// GET /api/records/numbers (RecordNumbers.java). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { get } from './api.js';
import { esc, h, timeAgo } from './ui.js';

export const FEW = 5;   // fewer games than this: counts, no percentages

/** The numbers, or null when there are none (no finished game, or no records on this server). days: 0 = all time. */
export async function numbers(days = 0) {
  const n = await get('/api/records/numbers' + (days ? '?days=' + days : ''));
  return n && n.ok ? n : null;
}

export const plural = (n, one, many = one + 's') => `${n} ${n === 1 ? one : many}`;
export const record = t => `${t.wins}–${t.losses}${t.draws ? `–${t.draws}` : ''}`;
export const recordWords = t => `${plural(t.wins, 'win')}, ${plural(t.losses, 'loss', 'losses')}${t.draws ? `, ${plural(t.draws, 'draw')}` : ''}`;
export const share = t => (t.games ? Math.round(100 * t.wins / t.games) : 0);

/** "3 wins in a row", or '' for a run that is not worth a word (a single game, losses, draws). */
export const streakText = s => (s && s.result === 'win' && s.n > 1 ? `${s.n} wins in a row` : '');

/** Minutes as people say them: "24 min", "3 h", "1 h 20 min". */
export function howLong(min) {
  if (min < 60) return `${min} min`;
  const hours = Math.floor(min / 60), rest = min % 60;
  return hours >= 10 || !rest ? `${Math.round(min / 60)} h` : `${hours} h ${rest} min`;
}

const WORD = { win: 'Won', loss: 'Lost', draw: 'Draw' };
/** The last games as small bars, oldest first: a win stands tall in gold, a loss stays low and grey (never colour alone). */
export function formStrip(form, max = 30) {
  const last = (form || []).slice(-max), wins = last.filter(g => g.result === 'win').length;
  return `<span class="nb-strip" role="img" aria-label="${wins} of your last ${plural(last.length, 'game')} won">${last.map(g =>
    `<i class="${esc(g.result)}" title="${esc(`${WORD[g.result] || ''} with ${g.deck}, ${timeAgo(g.at)}`)}"></i>`).join('')}</span>`;
}

/** Home's quiet way in: the last games, the record, and the page behind them. Nothing at all before the first finished game. */
export async function numbersLink() {
  try {
    const n = await numbers();
    if (!n || !n.games) return null;
    return h(`<a class="nb-peek" href="#/numbers" aria-label="Your numbers: ${esc(recordWords(n))}">${formStrip(n.form, 12)}<b>${record(n)}</b><span>Your numbers ›</span></a>`);
  } catch { return null; }
}

/** Home's row: the last played deck first, the never played ones by date, the newest first. lastAt: file -> when a game with it ended. */
export function playedFirst(list, lastAt = {}, mtimes = {}) {
  const at = d => Math.max(d.at || 0, lastAt[d.file || d.from] || 0), made = d => mtimes[d.file] || 0;
  return [...list].sort((a, b) => at(b) - at(a) || made(b) - made(a));
}

/**
 * One line for the result screen once this game is on file: "Firesong is 9–8 now. That's 3 wins in a row." '' when the game
 * was not filed (practice, a house-rules game). since = when the result came up.
 */
export async function resultLine(since) {
  for (const wait of [300, 700, 1500, 3000]) {
    await new Promise(r => setTimeout(r, wait));
    const n = await numbers().catch(() => null);
    const last = n && (n.form || []).slice(-1)[0];
    if (!last || last.at < since - 5000) continue;
    const d = n.decks.reduce((a, b) => (b.lastAt > a.lastAt ? b : a));
    const name = d.precon ? (await import('./precons.js')).preconTitle(d.name) : d.name, s = last.result === 'win' ? streakText(d.streak) : '';
    if (d.games === 1) return `That was your first finished game with ${name}.`;
    return `${name} is ${record(d)} now.${s ? ` That’s ${s}.` : ''}`;
  }
  return '';
}
