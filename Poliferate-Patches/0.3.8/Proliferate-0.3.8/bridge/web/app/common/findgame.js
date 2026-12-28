// Proliferate: Host a game / Join a game (Play with friends): which tables fit my deck, which of my decks fit a table, and the ready sentences between
// a host and who asks. Only rules and words, no page in it: views/friends.js draws it. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { bracketPlain } from './bracket.js';

/** How strong a table of an app before 0.3.8 is (it knows no brackets). */
export const POWER = ['Any deck', 'Casual decks', 'Strong decks', 'No limits'];
/** The strongest bracket a table is meant for; 0 = any. (An older app's table: its word.) */
export const limit = t => !t || t.format === 'constructed' ? 0 : t.bracket || [0, 2, 4, 5][t.power] || 0;
/** Is a deck of this bracket too strong there? (0 = nobody knows its bracket: then nobody is warned.) */
export const above = (bracket, t) => !!bracket && !!limit(t) && bracket > limit(t);
/** "Bracket 2, like a precon", "Casual decks", "Any deck"; without Commander "Constructed". */
export const tableWord = t => t.format === 'constructed' ? 'Constructed' : t.bracket ? `Bracket ${t.bracket}, ${bracketPlain(t.bracket)}` : POWER[t.power] || POWER[0];
/** "This table is Bracket 2. Your deck looks like a 4." */
export const aboveWords = (bracket, t) => `This table is ${t.bracket ? 'Bracket ' + t.bracket : `for ${POWER[t.power].toLowerCase()}`}. Your deck looks like a ${bracket}.`;

/** The open tables, those that fit my deck first. me = {format, bracket (0 = not known), v = the rules version of my app}. */
export function sortTables(list, me) {
  const far = t => !limit(t) || !me.bracket ? .5 : t.bracket ? Math.abs(limit(t) - me.bracket) : 0;
  const key = t => [other(t, me) || t.format !== me.format, above(me.bracket, t), !t.friend, far(t), t.free];
  return (list || []).map(t => [key(t), t]).sort(([a], [b]) => { for (let i = 0; i < a.length; i++) if (+a[i] !== +b[i]) return a[i] - b[i]; return 0; }).map(x => x[1]);
}
/** An app with other rules for a room: it can't sit there. */
export const other = (t, me) => !!t.v && !!me.v && t.v !== me.v;

/** My decks for this table, the strongest that still fits first, newest first among equals. decks = [{v, title, bracket, at}] */
export const fitting = (decks, max, n = 3) => decks.filter(d => d.bracket && d.bracket <= max).sort((a, b) => b.bracket - a.bracket || (b.at || 0) - (a.at || 0)).slice(0, n);

// ---------------------------------------------------------------- ready sentences: only their number travels (the relay knows no others: tools/relay-cloudflare/src/friends.js)
/** What a host can say to who asks. t = the table's bracket, d = the bracket of their deck. */
const SAY = { 1: (t, d) => `We're playing Bracket ${t}. ${d ? `Your deck looks like a ${d}. Do you have a lower one?` : 'Does your deck fit?'}`, 2: () => 'One minute, please.', 3: () => "We're waiting for one more." };
/** What they can answer, once. */
const ANSWER = { 1: "I'd like to keep this one." };
export const says = (n, t, d) => n === 1 && !t ? '' : SAY[n]?.(t, d) || '';
export const answers = n => ANSWER[n] || '';
/** The sentences that make sense now: about the deck only where it is above the table. */
export const sayings = (t, d) => Object.keys(SAY).map(Number).filter(n => n > 1 || t && d > t);
