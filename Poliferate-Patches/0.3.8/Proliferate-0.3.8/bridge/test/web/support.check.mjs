// The quiet support line: who sees it, when, how often, and what ends it (common/supportnudge.js, table/supportnote.js).
export default async ({ eq, page }) => {
  const had = Object.getOwnPropertyDescriptor(globalThis, 'localStorage'), m = new Map();
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: { getItem: k => m.has(k) ? m.get(k) : null, setItem: (k, v) => m.set(k, String(v)), removeItem: k => m.delete(k), key: i => [...m.keys()][i], get length() { return m.size; } } });
  try {
    const n = await page('common/supportnudge.js');
    const DAY = 86400000, at = (day, hour = 20) => new Date(2027, 0, 1 + day, hour).getTime();
    let id = 0;
    const game = (day, o = {}, hour) => n.gameOver({ id: 'g' + ++id, won: true, ...o }, at(day, hour)).show;
    const fresh = (s = {}) => { m.clear(); if (Object.keys(s).length) m.set('stackwise.supportNudge', JSON.stringify({ v: 2, ...s })); };
    const ready = { games: 6, evenings: 2, lastEvening: 'x' };

    fresh(); eq('five wins in one evening, also after midnight: nothing yet', [20, 21, 22, 23, 27, 28].map(h => game(0, {}, h)), [false, false, false, false, false, false]);
    eq('the next evening, a win: there it is', game(1), true);
    eq('... and not again that evening, nor the next week', [game(1), game(2), game(8)], [false, false, false]);
    fresh(); eq('four games on two evenings are too few', [game(0), game(0), game(1), game(1)], [false, false, false, false]);
    fresh(ready); eq('a loss or a draw: never', [game(3, { won: false }), game(3, { won: false })], [false, false]);
    fresh(ready); eq('practice, a friend at the table: not there', [game(3, { practice: true }), game(3, { friends: true })], [false, false]);
    eq('... but the game with friends counted, practice did not', n.gamesFinished(), 7);
    fresh(ready); eq('the same game twice counts once', [n.gameOver({ id: 'same', won: false }, at(3)).show, n.gameOver({ id: 'same', won: true }, at(3)).show, n.gamesFinished()], [false, false, 7]);

    // ignored: three times ever
    fresh(ready); const seen = [];
    for (let d = 3; d < 400; d++) if (game(d)) seen.push([d, n.gamesFinished()]);
    eq('looked past: three times ever, further apart each time', seen.map(x => x[0]), [3, 21, 96]);
    eq('... after 25 and 100 games', [seen[1][1] >= 25, seen[2][1] >= 100], [true, true]);

    for (const [name, press] of [['No thanks or the link', () => n.end()], ['I already do', () => n.markSupporter(true)]]) {
      fresh(ready); eq(name + ': shown once', game(3), true); press();
      let again = 0; for (let d = 4; d < 400; d += 3) again += game(d) + n.testFinished('t' + d, true, at(d)).show;
      eq(name + ': never again', again, 0);
    }
    eq('the check box on the Support page can be taken back, the line stays gone', [n.isSupporter(), n.markSupporter(false), n.isSupporter(), game(500)], [true, undefined, false, false]);
    n.reenable(); eq('switched on again in Settings: it may come once more', game(600), true);

    // trouble
    fresh(ready); n.trouble(at(3)); eq('a week without it after a crash, a freeze or a bug report', [game(4), game(9), game(11)], [false, false, true]);
    fresh(ready); eq('a game that got stuck is trouble too', [game(3, { stuck: true }), game(5), game(11)], [false, false, true]);

    // the rating line
    fresh(ready); m.set('stackwise.rateLine', String(at(3, 21))); eq('never on the evening of the rating line', [game(3, {}, 23), game(3, {}, 27), game(4)], [false, false, true]);
    eq('... and the rating line waits as well', [n.shownThisEvening(at(4, 23)), n.shownThisEvening(at(5))], [true, false]);

    // deck tests
    fresh(); eq('three deck tests on two evenings', [0, 0, 1].map((d, i) => n.testFinished('a' + i, true, at(d)).show), [false, false, true]);
    fresh(); eq('a test without usable numbers: not there', [0, 0, 1].map((d, i) => n.testFinished('a' + i, false, at(d)).show), [false, false, false]);
    eq('a test opened again later is no new one', n.testFinished('a2', true, at(2)).show, false);

    // before 0.3.8
    const old = s => { m.clear(); m.set('stackwise.supportNudge', JSON.stringify({ games: 12, wins: 4, migrated: true, ...s })); };
    for (const s of [{ dismissals: 1 }, { clickedAt: 5 }, { supported: true }]) { old(s); eq('pressed on the old line: never the new one ' + JSON.stringify(s), [game(1), game(9), n.gamesFinished()], [false, false, 14]); }
    old({}); m.set('stackwise.bannerDismissed', 'true'); eq('... also the oldest one', game(9), false);
    old({ lastShown: at(1) }); eq('only looked past the old line: a week later at the earliest', [game(3), game(7), game(9)], [false, false, true]);
    old({}); m.set('app.settings', JSON.stringify({ showSupportBanner: false })); eq('switched off in Settings: never', [game(1), game(9)], [false, false]);

    // the words
    fresh(); const note = await page('table/supportnote.js');
    const words = html => html.replace(/<svg[\s\S]*?<\/svg>|<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();
    const won = { winner: 'You', turns: 9 }, t0 = Date.now();
    m.set('stackwise.supportNudge', JSON.stringify({ v: 2, ...ready })); const first = words(note.supportNote(won, 'You'));
    m.set('stackwise.supportNudge', JSON.stringify({ v: 2, ...ready, games: 40, shown: 1, lastShown: t0 - 20 * DAY })); const second = words(note.supportNote({ ...won, turns: 10 }, 'You'));
    m.set('stackwise.supportNudge', JSON.stringify({ v: 2, ...ready })); const test = words(note.supportTestNote('x', true));
    const ask = " Proliferate is free and staying free. If you ever feel like buying me a coffee, it goes right back into the app. No pressure at all. $ Support Proliferate No thanks I already do";
    eq('the words', [first, second, test], ['Nice win!' + ask, 'Nice win, and thank you for playing 41 games.' + ask, 'Your numbers are in.' + ask]);
    eq('no question, no please, no donate, no tip, no long dash', [first, second, test].filter(t => /[?—–]|please|donat|\btips?\b/i.test(t)), []);
  } finally { if (had) Object.defineProperty(globalThis, 'localStorage', had); else delete globalThis.localStorage; }
};
