// Host a game / Join a game (common/findgame.js): which table fits my deck, which of my decks fit a table, what the ready sentences say, and
// that the page, the app and the relay know the same ones.
import fs from 'node:fs';
export default async ({ eq, page }) => {
  const { above, aboveWords, answers, fitting, limit, other, says, sayings, sortTables, tableWord } = await page('common/findgame.js');
  const T = (id, more) => ({ id, name: id, format: 'commander', power: 0, people: 4, free: 2, v: 1, ...more }), ids = (l, me) => sortTables(l, { format: 'commander', bracket: 2, v: 1, ...me }).map(t => t.id).join(' ');
  eq('the strongest bracket: said, from an older app\'s word, or any', [T('a', { bracket: 2, power: 1 }), T('a', { power: 1 }), T('a', { power: 2 }), T('a', { power: 3 }), T('a'), T('a', { format: 'constructed', bracket: 2 }), null].map(limit), [2, 2, 4, 5, 0, 0, 0]);
  eq('above: only when both are known', [[3, 2], [2, 2], [1, 2], [0, 2], [5, 0]].map(([d, b]) => above(d, T('a', { bracket: b }))), [true, false, false, false, false]);
  eq('in words', [T('a', { bracket: 2 }), T('a', { bracket: 4 }), T('a', { power: 1 }), T('a'), T('a', { format: 'constructed' })].map(tableWord), ['Bracket 2, like a precon', 'Bracket 4, high power', 'Casual decks', 'Any deck', 'Constructed']);
  eq('before I ask', [aboveWords(4, T('a', { bracket: 2 })), aboveWords(5, T('a', { power: 2 }))], ['This table is Bracket 2. Your deck looks like a 4.', 'This table is for strong decks. Your deck looks like a 5.']);
  const l = [T('con', { format: 'constructed' }), T('b1', { bracket: 1 }), T('b4', { bracket: 4 }), T('any'), T('b2', { bracket: 2 }), T('new', { v: 2, bracket: 2 }), T('pal', { bracket: 5, friend: true })];
  eq('those that fit my deck first; a friend before all; too low, another version and another format last', [ids(l), ids(l, { bracket: 4 }), ids(l, { bracket: 0 })], ['pal b2 any b4 b1 new con', 'pal b4 any b2 b1 con new', 'pal b1 b4 any b2 con new']);
  eq('nothing there', [sortTables(undefined, {}), other(T('a', { v: 2 }), { v: 1 }), other(T('a', { v: undefined }), { v: 1 })], [[], true, false]);
  const D = (v, bracket, at) => ({ v, title: v, bracket, at });
  eq('decks that fit: the strongest first, then the newest, three at most, none unknown', [fitting([D('a', 4, 9), D('b', 2, 1), D('c', 1, 9), D('d', 2, 5), D('e', 0, 9), D('f', 2, 3)], 2).map(d => d.v), fitting([D('a', 4)], 2), fitting([D('a', 1, 1), D('b', 2, 1)], 3, 1).map(d => d.v)], [['d', 'f', 'b'], [], ['b']]);
  eq('the ready sentences', [says(1, 2, 4), says(2), says(3), says(4), says(1, 0, 4), says('x'), says(undefined), answers(1), answers(2)], ["We're playing Bracket 2. Your deck looks like a 4. Do you have a lower one?", 'One minute, please.', "We're waiting for one more.", '', '', '', '', "I'd like to keep this one.", '']);
  eq('about the deck only when it is above the table', [sayings(2, 4), sayings(2, 2), sayings(2, 0), sayings(0, 5)], [[1, 2, 3], [2, 3], [2, 3], [2, 3]]);
  const at = new URL('../../../', import.meta.url), read = p => fs.readFileSync(new URL(p, at), 'utf8'), num = (t, k) => +(new RegExp(`\\b${k} = (\\d+)`).exec(t) || [])[1], relay = read('tools/relay-cloudflare/src/friends.js'), java = read('bridge/src/mtgar/bridge/Friends.java');
  eq('the relay and the app know as many sentences', [relay, java].map(t => ['SAY', 'ANSWER', 'SAID'].map(k => num(t, k))), [[3, 1, 3], [3, 1, 3]]);
  const plain = await page('common/bracket.js').then(m => [1, 2, 3, 4, 5].map(m.bracketPlain)), words = t => eval((/BRACKET = (\[[^\]]*\])/.exec(t) || [])[1]).slice(1);
  eq('the same plain words on Discord and on the page of its link', [words(read('tools/relay-cloudflare/src/seek.js')), words(read('bridge/web/app/seek.html'))], [plain, plain]);
};
