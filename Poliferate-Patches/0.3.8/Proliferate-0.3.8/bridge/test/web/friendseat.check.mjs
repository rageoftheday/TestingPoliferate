// 0.3.6: a friend's browser keeps the seat after its tab was closed; two friends in one browser keep one each.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import fs from 'node:fs'; import path from 'node:path';
export default async function ({ eq, page, root }) {
  // the notice "your host's PC doesn't answer" once took the class of the "What just happened" box, and removed that box: every later question threw
  const src = fs.readFileSync(path.join(root, 'bridge/web/app/table/table.js'), 'utf8').replaceAll('\r\n', '\n'), away = src.slice(src.indexOf('function showAway('), src.indexOf('let failedTries'));
  const own = away.match(/querySelector\('\.([\w-]+)'\)/)?.[1];
  eq('the notice has its own class', [own, src.split(own).length - 1], ['tw-hostaway', 2]);
  eq('the host\'s app was closed or fell over: the page doesn\'t only promise to keep trying', /hostGone \? "[^"]*If Proliferate was closed there, this game is over: ask your host for a new link/.test(src), true);
  { // 0.3.8 host switching: while a friend's app goes on the panel has nothing to ask for; the real drawing is tried in browser/friends.browser.mjs
    const timers = [], seen = [], body = away.slice(0, away.indexOf('\n  }\n') + 4), box = { setAttribute() {}, remove() {} };
    const run = (line, onLine = true) => new Function('clearTimeout', 'setTimeout', 'signal', 'root', 'el', 'navigator', 'friends', 'decide', 'seen', `let awayTimer = 0, hostGone = true, calm = false, ended = false, gameOver = false; ${body}; return { showAway, get calm() { return calm; } };`)(() => {}, (f, ms) => timers.push([f, ms]), { aborted: false }, { querySelector: () => null, appendChild: () => box }, () => box, { onLine }, { goesOnLine: () => line }, { render: () => seen.push(1) }, seen);
    const t = run('Ben goes on'); t.showAway(true); const states = [t.calm]; timers.shift()[0](); states.push(t.calm); const late = timers.shift(); late[0](true); states.push(t.calm); eq('calm from the notice on, until it took too long', [states, late[1], seen.length], [[false, true, false], 240000, 2]);
    const u = run('Ben goes on'); u.showAway(true); timers.shift()[0](); u.showAway(false); eq('the host is back', u.calm, false); timers.length = 0;
    eq('nobody can go on, or this PC is offline: never', [run(''), run('Ben goes on', false)].map(x => { x.showAway(true); timers.shift()[0](); timers.length = 0; return x.calm; }), [false, false]);
  }
  const store = () => { const m = new Map(); return { getItem: k => m.has(k) ? m.get(k) : null, setItem: (k, v) => m.set(k, String(v)), removeItem: k => m.delete(k) }; };
  const had = { l: globalThis.localStorage, s: globalThis.sessionStorage, now: Date.now };
  globalThis.localStorage = store(); globalThis.sessionStorage = store();
  try {
    const l = await page('common/lobby.js'), url = 'ws://x/g/K7QP4M', names = u => l.savedSeats(u).map(s => s.name);
    eq('nothing saved', [l.savedSeats(), l.savedSeats(url)], [[], []]);
    Date.now = () => 1000; l.saveRoom(url, { code: 'K7QP4M', name: 'Gus', key: 'k1' });
    Date.now = () => 2000; l.saveRoom(url, { code: 'K7QP4M', name: 'Gil', key: 'k2' });
    eq('two friends, one browser: both seats', names(url), ['Gil', 'Gus']);
    eq('each with its own key', l.savedSeats(url).map(s => s.key), ['k2', 'k1']);
    Date.now = () => 3000; l.saveRoom(url, { code: 'K7QP4M', name: 'Gus', key: 'k3' });
    eq('a new key replaces the old one', l.savedSeats().map(s => s.key), ['k3', 'k2']);
    l.forgetRoom(url, 'none'); eq('an unknown key forgets nobody', names(url).length, 2);
    eq('pressing Join with the old name while the game runs: that seat', [['gus ', 'back'], ['Gus', 'refused'], ['Gus', 'unreachable'], ['Gus', 'kicked'], ['Zed', 'back'], ['', 'back']].map(([n, w]) => l.seatInstead(url, n, w)), ['k3', 'k3', '', '', '', '']);
    l.forgetRoom(url, 'k2'); eq('one leaves, the other stays', names(url), ['Gus']);
    Date.now = () => 3000 + 13 * 3600_000; eq('a room lives 12 hours', names(url), []);
    { // 0.3.8 host switching: a game that ran here goes on elsewhere
      globalThis.sessionStorage = store(); const back = { url: 'ws://x/g/HANA22', code: 'HANA22', name: 'Hana', key: 'h1' }, kept = () => JSON.parse(sessionStorage.getItem('online.guest') || 'null')?.key;
      eq('nothing to go back to', [l.takeBack({}), l.takeBack(null), kept()], [false, false, undefined]);
      eq('the first start goes to the seat and says why', [l.takeBack({ back }), kept(), l.returned(), l.returned()], [true, 'h1', "The game went on in a friend's Proliferate. You are back in your seat.", '']);
      globalThis.sessionStorage = store(); eq('the next start goes there too, without the word', [l.takeBack({ back }), kept(), l.returned()], [true, 'h1', '']);
      globalThis.sessionStorage = store(); l.returnTo(back, 'away'); eq('a PC that was silent: its own word', [l.takeBack({ back }), /offline or asleep/.test(l.returned())], [true, true]);
      sessionStorage.setItem('online.guest', JSON.stringify({ url, key: 'k9' })); eq('at another table in this window: left alone', [l.takeBack({ back }), kept()], [false, 'k9']);
      globalThis.sessionStorage = store();
    }
    l.rememberSeat(url, 'T1'); eq('the tab has its own ticket', [sessionStorage.getItem('play.token.' + url), localStorage.getItem('play.token.' + url)], ['T1', 'T1']);
    eq('a full room or a lost line is no reason to forget', ['kicked', 'closed', 'back', 'refused', 'unreachable', 'replaced'].map(l.seatGone), [true, true, true, false, false, false]);
  } finally { globalThis.localStorage = had.l; globalThis.sessionStorage = had.s; Date.now = had.now; }
}
