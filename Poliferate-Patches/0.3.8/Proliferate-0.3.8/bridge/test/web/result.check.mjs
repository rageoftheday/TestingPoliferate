// the moment between "game over" and the saved result (table.js overBack, overOnArrival and the "waiting" message, cut out of it)
import fs from 'node:fs';
import path from 'node:path';
export default async ({ eq, root }) => {
  const src = fs.readFileSync(path.join(root, 'bridge/web/app/table/table.js'), 'utf8').replace(/\r\n/g, '\n');
  const fn = name => { const a = src.indexOf(`  async function ${name}() {`); return src.slice(a, src.indexOf('\n  }\n', a) + 4); };
  const waiting = /case 'waiting': (.*?) break;/.exec(src)[1];
  const words = /const againText = .*?;/.exec(src)[0];   // a phone says "Play again"
  const table = (o = {}) => {
    const w = { status: { status: 'playing', over: false }, got: [], asked: 0, btn: { disabled: true, textContent: 'Reconnecting…', isConnected: true } };
    const env = { signal: { aborted: false }, ctx: { state: {}, decision: null }, isRemote: !!o.friend, location: { protocol: 'http:' }, $: () => ({ textContent: '' }), againBtn: () => w.btn, onMessage: m => w.got.push(m.type), fetch: async () => { w.asked++; const s = w.status; if (w.hold) await new Promise(r => w.hold.push(r)); return { ok: true, json: async () => s }; } };
    w.t = new Function('env', `const { signal, ctx, isRemote, location, $, againBtn, onMessage, fetch } = env, ws = 'ws://x', sock = {}; let gameOver = ${!!o.result}, ended = false, lostAt = 0, retry = 0, waitingNewGame = false, resultPending = false, backAsk = 0; const device = { phone: false }, movedOver = () => false; ${words}\n${fn('overBack')}\n${fn('overOnArrival')}\nreturn { overBack, overOnArrival, waiting() { ${waiting} } };`)(env);
    w.rest = async () => { for (let i = 0; i < 20; i++) await 0; }; return w;
  };
  const over = { status: 'over', over: true, lastResult: { winner: 'You' } };
  { // the page is reloaded just then: a board without a result
    const w = table(); await w.t.overOnArrival(); eq('still "playing": no result yet', w.got, []);
    w.status = over; w.t.waiting(); await w.rest(); eq('"waiting": the result comes up', w.got, ['gameOver']);
  }
  { // connected again on the result screen
    const w = table({ result: true }); await w.t.overBack(); eq('still "playing": Starting…', [w.btn.disabled, w.btn.textContent], [true, 'Starting…']);
    w.status = over; w.t.waiting(); await w.rest(); eq('"waiting": Rematch can be pressed', [w.btn.disabled, w.btn.textContent], [false, 'Rematch']);
  }
  if (src.includes('function movedOver(')) { // 0.3.8: a game that moved to a friend's app is over: that friend starts the next one
    const cut = src.slice(src.indexOf('  function movedOver(')), body = cut.slice(0, cut.indexOf('\n  }\n') + 4), say = (moved, { closed = false, hash = '#/game', isRemote = true, waiting = false } = {}) => { const again = { disabled: true, textContent: 'as before', classList: { toggle() {} } }, note = { textContent: '' };
      const f = new Function('friends', 'ctx', 'isRemote', 'location', '$', 'againBtn', 'againText', 'waitingNewGame', 'exit', 'closed', `${body}; return movedOver(closed);`)({ moved }, { me: 'Ben' }, isRemote, { hash }, () => note, () => again, () => 'Rematch', waiting, () => {}, closed); return [f, note.textContent, !!again.hidden, again.disabled, again.textContent]; };
    eq('whose app runs it: a moment, then Rematch', [say('Ben'), say('Ben', { waiting: true })].map(x => x.slice(3)), [[true, 'One moment…'], [false, 'Rematch']]);
    eq('everybody else waits for them', [say('Hana'), say('Hana', { waiting: true })].map(x => x.slice(1)), Array(2).fill(['', false, true, 'Waiting for Hana']));
    const words = 'This table is closed. To play again, one of you hosts a new table.';
    eq('closed, in the app: the words, and the button that leads there', say('Hana', { closed: true }), [true, words, false, false, 'Play with friends']);
    eq('closed, in a browser: only the words', say('Hana', { closed: true, hash: '' }).slice(0, 3), [true, words, true]);
    eq('every other game: as ever', [say(''), say('Hana', { isRemote: false })].map(x => [x[0], x[4]]), [[false, 'as before'], [false, 'as before']]);
  }
  for (const order of [[0, 1], [1, 0]]) { // "waiting" arrives while the page is still asking; the two answers in either order
    const w = table({ result: true }); w.hold = []; w.t.overBack(); await w.rest(); w.status = over; w.t.waiting(); await w.rest();
    for (const i of order) { w.hold[i]?.(); await w.rest(); }
    eq(`"waiting" while asking, answers ${order}: Rematch can be pressed`, [w.asked, w.btn.disabled, w.btn.textContent], [2, false, 'Rematch']);
  }
  { // a Rematch you pressed yourself, and a friend's page: as before
    const w = table({ result: true }); w.btn.textContent = 'Starting…'; w.t.waiting(); await w.rest(); eq('your own Rematch stays on Starting…', [w.asked, w.btn.disabled, w.btn.textContent], [0, true, 'Starting…']);
    const f = table({ friend: true }), g = table({ friend: true, result: true }); f.t.waiting(); g.t.waiting(); await f.rest(); await g.t.overBack(); eq('a friend asks nothing', [f.asked, g.asked, g.btn.textContent], [0, 0, 'Reconnecting…']);
  }
  { // J-18: the server sends the result again to a page that comes back after the end
    const a = src.indexOf("  let shownResult = '';"), cut = src.slice(a, src.indexOf('\n  }\n', a) + 4), first = /case 'gameOver': (.*?) if \(sandbox/.exec(src)[1];
    const page = new Function(`let gameOver = false, shown = 0, resets = 0; const newGameReset = () => { gameOver = false; resets++; };\n${cut}\nreturn { over(m) { for (;;) { ${first} gameOver = true; shown++; break; } return shown; }, newGame() { gameOver = false; }, resets: () => resets };`);
    const won = { winner: 'Ann', turns: 9, durationMs: 600000, eliminated: [{ player: 'You', turn: 9 }], cast: { Ann: ['Opt'] }, state: { turn: 9 } }, { cast, ...again } = won, t = page();
    eq('a page that never had it shows it', page().over(again), 1);
    eq('the same result again, without its extras: not twice', [t.over(won), t.over(again), t.over({ ...again, state: {} })], [1, 1, 1]);
    eq('and nothing is put away for it', t.resets(), 0);
    eq('a whole game played while away, with the same ending: its result is shown', t.over({ ...won, durationMs: 700000 }), 2);
    eq('and the last game (life chart, hits, log) is put away first', t.resets(), 1);
    t.newGame(); eq('after a Rematch the same ending counts again', [t.over({ ...won, turns: 12 }), t.over({ ...won, turns: 12 })], [3, 3]);
    eq('asked before the normal, the Practice and the Watch result', /resultAgain\(m\)\) break; if \(sandbox\.gameOver.*showGameOver\(m\); watch\.gameOver/.test(src), true);
  }
};
