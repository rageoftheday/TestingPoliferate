// Pictures while Scryfall is busy, away or slow (common/scryqueue.js, common/images.js, table/images.js), on a clock of its own: nothing here waits for real.
import fs from 'node:fs'; import os from 'node:os'; import path from 'node:path'; import { pathToFileURL } from 'node:url';
export default async ({ eq, root }) => {
  const app = path.join(root, 'bridge/web/app'), made = [];
  const was = {}, put = (k, v) => { was[k] ??= Object.getOwnPropertyDescriptor(globalThis, k) || null; Object.defineProperty(globalThis, k, { value: v, configurable: true, writable: true }); };
  const realNow = Date.now;
  let now = 1.8e12, timers = [], ids = 1, calls = [], answer = null, probes = 0;
  const card = (name, set = 'def', n = '1') => ({ name, set, collector_number: n, lang: 'en', image_uris: { normal: `https://pics/${name}/${set}/${n}`, art_crop: `https://crop/${name}` } });
  const okay = c => c.body ? { data: c.body.identifiers.map(i => card(i.name || 'No ' + i.collector_number, i.set, i.collector_number)) }
    : /named/.test(c.path) ? card(decodeURIComponent(c.path.split('exact=')[1])) : card('No ' + c.path.split('/')[3], c.path.split('/')[2], c.path.split('/')[3]);
  const start = async () => {   // the page's files, fresh
    const d = fs.mkdtempSync(path.join(os.tmpdir(), 'scryqueue-')); made.push(d);
    for (const x of ['common', 'table']) { fs.mkdirSync(path.join(d, x)); for (const f of fs.readdirSync(path.join(app, x))) if (f.endsWith('.js')) fs.copyFileSync(path.join(app, x, f), path.join(d, x, f)); }
    fs.writeFileSync(path.join(d, 'package.json'), '{"type":"module"}');
    timers = []; calls = []; probes = 0; answer = okay;
    const load = f => import(pathToFileURL(path.join(d, f)).href);
    return { ...await load('common/images.js'), queue: await load('common/scryqueue.js'), table: await load('table/images.js') };
  };
  const settle = async () => { for (let i = 0; i < 12; i++) await new Promise(r => setImmediate(r)); };
  const run = async ms => {
    const end = now + ms;
    for (;;) {
      await settle();
      const t = timers.filter(t => t.at <= end).sort((a, b) => a.at - b.at || a.id - b.id)[0];
      if (!t) break;
      timers = timers.filter(x => x !== t); now = Math.max(now, t.at); t.f();
    }
    now = end; await settle();
  };
  const names = (n, p = 'Card ') => Array.from({ length: n }, (_, i) => ({ name: p + i }));
  const fill = (m, l, prio) => { const got = new Map(); m.imageUrls(l, (c, u) => got.set(c.name, u), 'art_crop', prio); return got; };
  const filled = got => [...got.values()].filter(Boolean).length;
  const no = (status, after) => ({ status, after });
  put('fetch', (u, o = {}) => {
    u = String(u);
    if (!new Error().stack.includes('scryqueue-')) return Promise.reject(new TypeError('offline'));   // another check's queue, still asking: not one of ours
    if (!u.startsWith('https://api.scryfall.com')) { probes++; return Promise.resolve({ status: 204, headers: { get: () => '' } }); }
    const c = { path: u.slice(24), body: o.body && JSON.parse(o.body), at: now }; calls.push(c);
    const a = answer(c, calls.length);
    return new Promise((yes, not) => {
      o.signal?.addEventListener('abort', () => not(new Error('aborted')));
      if (a === 'silent') return;
      globalThis.setTimeout(() => a === 'offline' ? not(new TypeError('Failed to fetch')) : yes(a && a.status ? { ok: false, status: a.status, headers: { get: h => h === 'Retry-After' ? a.after || null : null } } : { ok: true, status: 200, headers: { get: () => null }, json: async () => a }), 100);
    });
  });
  put('setTimeout', (f, ms = 0) => { timers.push({ f, at: now + ms, id: ids }); return ids++; });
  put('clearTimeout', id => { timers = timers.filter(t => t.id !== id); });
  put('Image', class { set src(v) { queueMicrotask(() => this.onerror()); } });
  put('location', { protocol: 'http:', origin: 'http://localhost', href: 'http://localhost/' });
  Date.now = () => now;
  try {
    let m = await start(), got = fill(m, names(30));
    await run(400);
    eq('a page of 30 cards: one question, all pictures', [filled(got), calls.length, calls[0].path], [30, 1, '/cards/collection']);

    for (const [what, first, from, to] of [['429 without a word how long', no(429), 2000, 2900], ['429 with Retry-After: 7', no(429, '7'), 7000, 7900], ['503', no(503), 2000, 2900], ['no connection (or a refusal the page may not read)', 'offline', 2000, 2900], ['403', no(403), 2000, 2900], ['no answer at all', 'silent', 13900, 14900]]) {
      m = await start(); answer = (c, n) => n === 1 ? first : okay(c);
      const t0 = now; got = fill(m, names(21));
      await run(from - 100); eq(`${what}: nobody asks in the pause`, [calls.length, got.size], [1, 0]);
      await run(to - from + 200); eq(`${what}: then all 21 come by themselves`, [filled(got), calls.length, calls[1].at - t0 >= from], [21, 2, true]);
    }

    m = await start(); answer = c => no(429, '5');
    got = fill(m, names(5)); await run(300);
    eq('the printing window says at once that there is no answer', await (async () => { const t = {}; return [await m.scryJson('/cards/search?q=x', t), t.transient, calls.length]; })(), [null, true, 1]);
    const later = Array.from({ length: 12 }, (_, i) => m.imageUrl({ name: 'No ' + i, set: 'abc', collectorNumber: String(i) })), t1 = m.table.imageUrl({ name: 'No 50', set: 'abc', collectorNumber: '50' });
    await run(4600); eq('a refusal stops everything, the table too', calls.length, 1);
    await run(5000); eq('one question finds out whether it answers again', calls.length, 2);
    answer = okay; await run(8000);
    eq('then everybody gets theirs, the right printing', [filled(got), await later[11], await t1], [5, 'https://pics/No 11/abc/11', 'https://pics/No 50/abc/50']);

    m = await start(); answer = (c, n) => n <= 5 ? 'offline' : okay(c);
    got = fill(m, names(9)); await run(110000); eq('five times nothing: still not given up', got.size, 0);
    await run(10000); eq('and there after it', filled(got), 9);

    m = await start(); const low = fill(m, names(300, 'Later '), 0); await run(300);
    const page = fill(m, names(12, 'Now '), 2); await run(700);
    eq('the open page passes 225 waiting cards', [filled(page), filled(low), calls.length, calls[1].body.identifiers[0].name], [12, 138, 2, 'Now 0']);
    await run(3000); eq('the others follow', [filled(low), calls.length], [300, 5]);
    m = await start(); fill(m, names(300, 'Later '), 0); await run(300);
    const same = fill(m, [{ name: 'Later 290' }], 2); await run(600); eq('a card that waits becomes urgent when it is on the screen', filled(same), 1);

    m = await start(); answer = c => /named/.test(c.path) ? card('x') : c.body ? { data: [] } : okay(c);
    fill(m, names(12)); for (let i = 0; i < 20; i++) m.table.imageUrl({ name: 'No ' + i, set: 'abc', collectorNumber: String(i) });
    await run(12000);
    const gaps = l => Math.min(...l.slice(1).map((c, i) => c.at - l[i].at)), hard = calls.filter(c => /collection|named|search/.test(c.path));
    eq('never over 2 a second for names, searches and lists, 8 a second in all', [calls.length, hard.length, gaps(hard) >= 500, gaps(calls) >= 125], [33, 13, true, true]);

    m = await start(); const tiles = await Promise.all([Promise.all(Array.from({ length: 16 }, (_, i) => m.imageUrl({ name: 'No ' + i, set: 'CMR', collectorNumber: String(i) }, 'normal', 1))), run(1500)]);
    eq('16 decks: one question, each deck\'s own printing', [calls.length, tiles[0][0], tiles[0][15]], [1, 'https://pics/No 0/cmr/0', 'https://pics/No 15/cmr/15']);
    eq('six tries tell that this PC has no pictures', probes, 6);
    const one = m.imageUrl({ name: 'No 99', set: 'CMR', collectorNumber: '99' }); await run(300);
    eq('one card alone: asked for by its number', [await one, calls[1].path], ['https://pics/No 99/cmr/99', '/cards/cmr/99']);

    m = await start(); answer = (c, n) => n === 1 ? no(429) : okay(c);
    const own = m.imageUrl({ name: 'No 7', set: 'SLD', collectorNumber: '7' }); await run(3000);
    eq('a refused printing is asked for again, not replaced by another one', await own, 'https://pics/No 7/sld/7');

    m = await start(); answer = c => c.body ? { data: c.body.identifiers.filter(i => i.name !== 'Odd' && i.collector_number !== '3').map(i => card(i.name || 'No ' + i.collector_number, i.set, i.collector_number)) } : c.path.includes('Gone') ? no(404) : okay(c);
    const some = Promise.all([{ name: 'Odd' }, { name: 'Real' }, { name: 'No 3', set: 'abc', collectorNumber: '3' }, { name: "Lim-D\u00fbl's Vault" }].map(c => m.imageUrl(c, 'art_crop'))); await run(4000);
    eq('what a list doesn\'t know is looked up alone; a number it doesn\'t know, by name', await some, ['https://crop/Odd', 'https://crop/Real', 'https://crop/No 3', "https://crop/Lim-D\u00fbl's Vault"]);
    m = await start(); answer = c => c.body ? no(400) : okay(c);
    got = fill(m, names(4)); await run(4000); eq('a list it does not take: one by one', [filled(got), calls.length], [4, 5]);

    m = await start(); answer = c => c.path.includes('/bad/') ? no(500) : okay(c);
    const bad = m.table.imageUrl({ name: 'Bad', set: 'BAD', collectorNumber: '1' }); await run(200);
    got = fill(m, names(10)); await run(3000); eq('a card the server chokes on does not hold up the others', filled(got), 10);
    for (let i = 0; i < 12; i++) { fill(m, names(2, `More ${i} `)); await run(20000); }
    eq('and is given up in the end: the usual picture of that name', [await bad, calls.filter(c => c.path.includes('/bad/')).length], ['https://pics/Bad/def/1', 6]);

    m = await start(); m.imageUrl({ name: 'Moved' }, 'art_crop'); await run(300); m.forget({ name: 'Moved' }, 'art_crop'); m.imageUrl({ name: 'Moved' }, 'art_crop'); await run(1000);
    eq('a picture whose address is dead is looked up again', calls.length, 2);
    eq('Retry-After as a date, nonsense, a day', [m.queue.retryAfter(new Date(now + 9000).toUTCString(), now) > 7000, m.queue.retryAfter('soon', now), m.queue.retryAfter('86400', now)], [true, 0, 3600000]);

    const { faceArt } = await import(pathToFileURL(path.join(made[0], 'common/faceart.js')).href), src = fs.readFileSync(path.join(app, 'views/builder.js'), 'utf8');
    const FACE = new Function('return ' + /const FACE = (\{[\s\S]*?\});/.exec(src)[1])();
    eq('the faces of all kinds have their address with the app', Object.values(FACE).filter(n => !/^https:\/\/cards\.scryfall\.io\/art_crop\/front\/(.)\/(.)\/\1\2[0-9a-f-]{34}\.jpg\?\d+$/.test(faceArt(n))), []);
    eq('an unknown face has none', [faceArt('Nobody'), faceArt('constructor')], [null, null]);
  } finally {
    Date.now = realNow;
    for (const k in was) if (was[k]) Object.defineProperty(globalThis, k, was[k]); else delete globalThis[k];
    for (const d of made) fs.rmSync(d, { recursive: true, force: true });
  }
};
