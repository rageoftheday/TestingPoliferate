// Told while another window is in front (common/awaynote.js, common/joinnotes.js; player wish fb-0427): once, softly, and nothing while the player looks.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
export default async ({ eq, page }) => {
  const names = ['document', 'localStorage', 'Notification', 'isSecureContext', 'window', 'location', 'Worker'], had = names.map(n => Object.getOwnPropertyDescriptor(globalThis, n)), wait = () => new Promise(r => setTimeout(r, 5));
  const set = (n, value) => Object.defineProperty(globalThis, n, { value, configurable: true, writable: true });
  const on = {}, store = new Map(), shown = [], doc = { hidden: false, title: 'Play · Proliferate', focus: true, hasFocus() { return this.focus; }, addEventListener: (n, f) => { on[n] = f; }, querySelector: () => null };
  set('document', doc); set('localStorage', { getItem: k => store.get(k) ?? null, setItem: (k, v) => store.set(k, v), removeItem: k => store.delete(k) });
  set('window', { focus() { shown.push('FOCUS'); } }); set('location', { hash: '#/online' }); set('isSecureContext', true); set('Notification', undefined);
  try {
    const a = await page('common/awaynote.js'); let now = 1e6, heard = 0, chosen = null; a.parts.now = () => now; a.parts.play = c => { heard++; chosen = c; };
    const away = h => { doc.hidden = h; if (!h) on.visibilitychange(); };
    eq('looking: nothing extra', [a.awayNote('x', 'ask', 'Someone wants to join'), heard, doc.title], [false, 0, 'Play · Proliferate']);
    away(true); eq('... and what they saw is not said later', [a.awayNote('x', 'ask', 'T'), heard], [false, 0]);
    eq('no Notification in this browser: sound and title', [a.canTell(), a.tellChoice('Tell me'), a.awayNote('y', 'ask', 'Someone wants to join'), heard, doc.title], [false, '', true, 1, 'Someone wants to join · Proliferate']);
    for (let i = 0; i < 9; i++) { now += 500; a.awayNote('q' + i, 'ask', 'Someone wants to join'); } eq('many requests quickly: one sound', heard, 1);
    a.awayNote('y', 'ask', 'T'); eq('the same event: once', [heard, doc.title], [1, 'Someone wants to join · Proliferate']);
    a.awayNote('', 'start', 'The game is starting'); eq('another kind of news is heard', [heard, doc.title], [2, 'The game is starting · Proliferate']);
    away(false); await wait(); eq('back: the title too', doc.title, 'Play · Proliferate');
    a.over('y'); away(true); now += 5000; a.awayNote('y', 'ask', 'T'); eq('asks, goes, asks: not again at once', heard, 2);
    a.over('y'); now += 1e5; a.awayNote('y', 'ask', 'T'); eq('... but later', heard, 3); away(false); await wait();
    doc.focus = false; now += 1e5; a.awayNote('z', 'ask', 'T'); eq('on another screen, but not in front: said', heard, 4); doc.focus = true; away(false); await wait();

    // a stranger's name
    eq('names', ['Ben', '<b>Ben</b>', 'Ben\n\u202Egro', 'https://evil.example', 'go to evil.example', 'www.x', '', null, 'B'.repeat(80), '😀'.repeat(30)].map(n => a.plainName(n)),
      ['Ben', 'b Ben /b', 'Ben gro', 'Someone', 'Someone', 'Someone', 'Someone', 'Someone', 'B'.repeat(23) + '…', '😀'.repeat(23) + '…']);

    // the message of the computer
    let answer = 'granted', asked = 0;
    class N { static permission = 'default'; static requestPermission() { asked++; N.permission = answer; return Promise.resolve(answer); } constructor(t, o) { if (N.bad) throw new TypeError('Illegal constructor'); Object.assign(this, { t, ...o }); shown.push(this); } close() { this.closed = true; } }
    set('Notification', N); away(true); now += 1e5; a.awayNote('', 'ask', 'T', 'B'); eq('never asked for by itself, and nothing without a yes', [asked, shown.length, chosen], [0, 0, false]);
    const says = { textContent: '' }, box = { checked: true, matches: s => s === '[data-tell]', closest: () => ({ querySelector: () => says }) }, click = async v => { box.checked = v; on.change({ target: box }); await wait(); };
    eq('the choice, off', [/data-tell >/.test(a.tellChoice('Tell me')), /checked/.test(a.tellChoice('Tell me'))], [true, false]);
    answer = 'denied'; await click(true); eq('the browser says no: said in words, and off', [asked, box.checked, /blocks/.test(says.textContent)], [1, false, true]);
    N.permission = 'default'; answer = 'granted'; await click(true); eq('yes', [asked, box.checked, says.textContent, /checked/.test(a.tellChoice('Tell me'))], [2, true, '', true]);
    now += 1e5; let ran = 0; a.awayNote('', 'ask', 'Someone wants to join', 'Ben wants to join your table.', () => ran++); now += 100; a.awayNote('', 'ask', 'Someone wants to join', 'Ben and Olga want to join your table.');
    eq('one message at a time, no sound of its own, the second quietly in its place', shown.map(n => [n.t, n.body, n.tag, n.silent, n.renotify]), [['Someone wants to join', 'Ben wants to join your table.', 'proliferate-join', true, true], ['Someone wants to join', 'Ben and Olga want to join your table.', 'proliferate-join', true, false]]);
    eq('ticked: the bell knows it', chosen, true); shown[0].onclick(); eq('a click brings the app to the front', [shown.at(-1), shown[0].closed, ran], ['FOCUS', true, 1]);
    away(false); await wait(); eq('back: the message goes', shown[1].closed, true);
    N.bad = true; away(true); now += 1e5; const h0 = heard; eq('a browser that throws: sound and title', [a.awayNote('', 'ask', 'T'), heard - h0], [true, 1]); N.bad = false;
    await click(false); shown.length = 0; now += 1e5; a.awayNote('', 'ask', 'T'); eq('switched off again', [shown.length, asked, chosen], [0, 2, false]);
    await click(true); set('isSecureContext', false); now += 1e5; a.awayNote('', 'ask', 'T'); eq('no https: no choice, and an old one does not count', [a.tellChoice('Tell me'), chosen], ['', false]); set('isSecureContext', true); away(false); await wait();

    // what the server says -> what the player hears
    set('Worker', class { terminate() {} });
    const j = await page('common/joinnotes.js'), titles = []; await click(true); const news = f => { now += 1e5; shown.length = 0; f(); return shown.map(n => [n.t, n.body]); };
    const seat = (id, name) => ({ kind: 'friend', id, name }), room = (free, ...seats) => ({ hosting: true, free, seats: [{ kind: 'host', name: 'Hana' }, ...seats] });
    j.roomNews(room(2)); away(true); void titles;
    eq('asked from the open list', news(() => { j.friendsNews({ knocks: [{ id: 'A', name: 'Ben' }] }); j.friendsNews({ knocks: [{ id: 'A', name: 'Ben' }] }); j.askNews([{ id: 'A', name: 'Ben' }]); }), [['Someone wants to join', 'Ben wants to join your table.']]);
    eq('asked with the link', news(() => j.roomNews({ ...room(2), door: [{ id: 'g1', name: 'Olga' }] })), [['Someone wants to join', 'Olga wants to join your table.']]);
    eq('a friend is in', news(() => { j.roomNews(room(1, seat('g1', 'Olga'))); j.roomNews(room(1, seat('g1', 'Olga'))); }), [['Someone has joined', 'Olga has joined your table.']]);
    eq('the last seat', news(() => j.roomNews(room(0, seat('g1', 'Olga'), seat('g2', 'Ben')))), [['Your table is full', 'Ben has joined your table. Every seat is taken.']]);
    eq('the table is closed: silence', news(() => j.roomNews({ hosting: false })), []);
    const ask = (...states) => news(() => { for (const s of states) j.friendsNews({ knocks: [], ...(s ? { knock: { table: 't', name: 'Ben', state: s } } : {}) }); });
    eq('let in', ask('waiting', 'in', 'in'), [['The host lets you in', 'Ben lets you in. Come back to the table.']]);
    eq('turned down', ask('waiting', 'no'), [['The host said no', 'The host said no this time. Try another table.']]);
    eq('ran out', ask('waiting', 'waiting', 'late'), [["The host didn't answer", "The host didn't answer. Try another table."]]);
    eq('stopped asking', ask('waiting', ''), []);
    away(false); await wait();
  } finally { names.forEach((n, i) => { if (had[i]) Object.defineProperty(globalThis, n, had[i]); else delete globalThis[n]; }); }
};
