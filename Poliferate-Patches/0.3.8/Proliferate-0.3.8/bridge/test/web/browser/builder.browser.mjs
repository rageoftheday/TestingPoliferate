// The Deck Builder in a hidden Chrome against the app's own server with its real cards (not the made-up server of fake.mjs).
// Start a quiet test server first (own --port and data folder, with the scryfall files in it), then:
//   PORT=18961 node bridge/test/web/browser/builder.browser.mjs [case ...]      exit code 0 = every case passed. Not part of run.mjs.
// No shop is ever opened: /api/app/open-* is answered here.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { createRequire } from 'node:module'; import path from 'node:path'; import { fileURLToPath } from 'node:url';
import { enoughMemory, tellCrash } from './fake.mjs';
const here = path.dirname(fileURLToPath(import.meta.url)), from = process.env.PLAYWRIGHT || path.resolve(here, '../../../../site/package.json');
const { chromium } = createRequire(from)('playwright'), PORT = process.env.PORT || 18961, APP = `http://127.0.0.1:${PORT}/app/`, only = process.argv.slice(2);
const cases = {}, OWNED = ['Sol Ring', 'Arcane Signet', 'Swords to Plowshares', 'Goblin Glasswright'];
const sleep2 = ms => new Promise(r => setTimeout(r, ms));
let bad = 0, good = 0;
await enoughMemory();
const chrome = await chromium.launch({ channel: process.env.CHANNEL || 'chrome', headless: true, args: ['--mute-audio'] });
async function open({ w = 1920, h = 1080, phone = false, cards = false, prefs = false } = {}) {
  const c = await chrome.newContext(phone ? { viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true, userAgent: 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36' } : { viewport: { width: w, height: h } });
  await c.grantPermissions(['clipboard-read', 'clipboard-write'], { origin: `http://127.0.0.1:${PORT}` });
  const t = { stores: [], errs: [], asked: [] };
  await c.route('**/api/app/open-*', r => { t.stores.push(r.request().postDataJSON()); r.fulfill({ json: { ok: true } }); });
  if (!cards) await c.route('**/api/collection', r => r.fulfill({ json: { ok: true, owned: 0, names: 0 } }));
  if (!prefs) await c.route('**/api/prefs*', r => r.fulfill({ json: { ok: false } }));   // every case starts as somebody new
  await c.addInitScript(() => { try { localStorage.setItem('app.tourSeen', '1'); localStorage.setItem('app.walkthrough', '{"off":true}'); } catch { /* not yet */ } });
  const p = t.p = await c.newPage(); tellCrash(p);
  p.setDefaultTimeout(15000);
  p.on('pageerror', e => t.errs.push(String(e.stack || e).slice(0, 300)));
  p.on('request', r => { if (/\/api\/builder\//.test(r.url())) t.asked.push([r.url().replace(/.*builder\//, ''), r.postDataJSON?.() || null]); });
  t.peek = (f, a) => p.evaluate(`(async()=>{const m=await import('/app/views/builder.js');return (${f})(m.peek,${JSON.stringify(a ?? null)})})()`);
  t.text = q => p.$eval(q, e => e.textContent.replace(/\s+/g, ' ').trim());
  t.count = q => p.$$eval(q, l => l.length);
  t.home = async (hash = 'builder') => { await p.goto(APP + '#/' + hash); await p.waitForSelector('.dbk .ct:not(.ghostt), .dbk .dir:not(.ghostd), .dbk #cols .r', { timeout: 60000 }); };
  t.pick = async name => { await p.click('[data-a=door][data-v=know]'); await p.fill('#q', name); await p.waitForFunction(n => document.querySelector('.dbk .ct:not(.ghostt)')?.dataset.c === n, name); await p.click('.dbk .ct >> nth=0'); await p.waitForSelector('.dir:not(.ghostd)'); };
  t.build = async () => { await p.click(phone ? '#dbdock [data-a=build]' : '.how [data-a=build]'); await p.waitForSelector('#cols .r', { timeout: 60000 }); };
  t.sum = () => t.peek('p => ({ n: Object.values(p.now().m).reduce((a, b) => a + b, 0) + p.now().cmd.length, m: p.now().m, cur: p.S.cur, vers: p.S.vers.length, step: p.S.step, say: p.S.say })');
  t.end = () => c.close();
  return t;
}
const is = (name, got, want = true) => { if (JSON.stringify(got) === JSON.stringify(want)) { good++; return; } bad++; console.log(`  FAIL ${name}\n     got:  ${JSON.stringify(got).slice(0, 400)}\n     want: ${JSON.stringify(want).slice(0, 400)}`); };

cases.beginner = async () => {   // nobody's cards, a few clicks, a deck; everything still there after a reload and in a new window
  const t = await open(), { p } = t;
  await t.home();
  is('no card is called yours', await t.count('.dbk .o-yours, .dbk .o-deck'), 0);
  await p.click('[data-a=kind][data-v=lifegain]');
  await p.waitForFunction(() => /^[\d,]+ commanders fit/.test(document.querySelector('.rh h2')?.textContent) && !/^3,/.test(document.querySelector('.rh h2').textContent));
  await p.click('.dbk .ct >> nth=0'); await p.waitForSelector('.dir:not(.ghostd)');
  is('the wish is the first way to play', await t.text('.dir .tag'), 'You asked for it');
  await p.click('[data-a=src][data-v="0"]');
  is('only my cards without cards explains itself', await t.text('#dbdlg h2'), 'Add your cards first');
  await p.keyboard.press('Escape');
  await t.build();
  const s = await t.sum();
  is('100 cards', s.n, 100);
  is('nothing is called yours in the deck', await t.count('.dbk .o-yours, .dbk .o-deck'), 0);
  is('one gold button', await p.$$eval('.dbk .btn.primary', l => l.map(e => e.textContent.trim())), ['Play it']);
  await p.reload(); await p.waitForSelector('#cols .r', { timeout: 60000 });
  is('the deck is there after a reload', (await t.sum()).m, s.m);
  await p.goto('about:blank'); await p.goto(APP + '#/home'); await p.click('.nav [data-route=builder]'); await p.waitForSelector('#cols .r');
  is('and after coming back from another screen', (await t.sum()).m, s.m);
  is('no errors', t.errs, []); await t.end();
};
cases.pictures = async () => {   // Scryfall says "too many" first: the pictures come by themselves, nobody has to click; the faces of the types need no question
  const t = await open(), { p } = t, asked = [], H = { 'access-control-allow-origin': '*' };
  let refuse = 1, gone = '';
  await p.context().route(/api\.scryfall\.com/, r => { const b = r.request().postDataJSON(); asked.push(b);
    if (refuse-- > 0) return r.fulfill({ status: 429, json: {} });   // (without the headers a page may read, as it often comes)
    const c = i => { const n = i.name || 'No ' + i.collector_number, u = `https://cards.scryfall.io/test/${encodeURIComponent(n)}.jpg`; return { name: n, set: i.set, collector_number: i.collector_number, lang: 'en', image_uris: { normal: u, art_crop: u } }; };
    return r.fulfill({ headers: H, json: b ? { data: b.identifiers.map(c) } : c({ name: new URL(r.request().url()).searchParams.get('exact') }) }); });
  await p.context().route(/cards\.scryfall\.io/, r => gone && r.request().url().includes(gone) ? r.fulfill({ status: 404, body: '' }) : r.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" width="9" height="9"/>' }));
  const all = q => p.waitForFunction(q => { const l = [...document.querySelectorAll(q)]; return l.length > 5 && l.every(e => e.querySelector('img')?.naturalWidth); }, q, { timeout: 9000 }).then(() => true, () => false);
  await t.home();
  is('the commanders after a refusal, without a click', [await all('.dbk .ct:not(.ghostt) .cd'), asked.length <= 3], [true, true]);
  await sleep2(1500); const n = asked.length, face = await t.peek('async () => (await import("/app/common/faceart.js")).faceArt("Ghalta, Primal Hunger")');
  gone = 'front/' + (await t.peek('async () => { const f = await import("/app/common/faceart.js"), o = await (await fetch("/api/builder/options", { headers: { "X-Proliferate": "1" } })).json(); return f.faceArt(o.typeGroups[1].face); }')).split('front/')[1];
  is('a face has its address', /^https:\/\/cards\.scryfall\.io\/art_crop\/front\//.test(face), true);
  await p.click('.dbk [data-a=open][data-v=types]'); await p.click('.kg.tg >> nth=1');
  is('all types: every picture, the one whose address is dead too', await all('.allt [data-art]'), true);
  is('only that one was looked up', asked.slice(n).map(b => b ? b.identifiers.length : 1).reduce((a, b) => a + b, 0), 1);
  is('no errors', t.errs, []); await t.end();
};
cases.levels = async () => {   // how easy: five steps, said on the pictures and beside the chosen commander in the same words
  const t = await open(), { p } = t, shown = s => p.waitForFunction(w => { const l = [...document.querySelectorAll('.dbk .ct:not(.ghostt) .ease')]; return l.length > 3 && l.every(e => e.textContent.trim() === w); }, s);
  await t.home();
  is('any, and five steps', await p.$$eval('.lvls button', l => l.map(e => e.textContent)), ['Any', '1Very easy', '2Easy', '3Medium', '4Hard', '5Expert']);
  await p.click('[data-a=level][data-v="5"]'); await shown('Expert');
  await p.click('.dbk .ct:not(.ghostt) >> nth=0'); await p.waitForSelector('.easy1');
  is('the same word beside the commander, and why', /^Expert to play\. It .+\.$/.test(await t.text('.easy1')));
  await p.click('[data-a=step][data-v="1"]'); await p.click('[data-a=level][data-v="1"]'); await shown('Very easy');
  for (const c of 'WUB') await p.click('[data-a=col][data-v=' + c + ']');
  await p.waitForFunction(() => /One step easier or harder/.test(document.querySelector('.note')?.textContent)); is('too few: it says so', /One step easier or harder/.test(await t.text('.note')));
  await p.click('[data-a=clear]'); await p.waitForFunction(() => /^3,/.test(document.querySelector('.rh h2')?.textContent)); is('no errors', t.errs, []); await t.end();
};
cases.types = async () => {   // creature types in groups: every one there, the number is what a click gives, the search looks in all of them
  const t = await open(), { p } = t;
  await t.home(); await p.click('[data-a=col][data-v=B]'); await p.click('[data-a=open][data-v=types]'); await p.waitForSelector('.tls'); await p.waitForFunction(() => /^\d+$/.test(document.querySelector('.tb i')?.textContent));
  const ids = new Set();
  for (const g of await p.$$eval('.tg', l => l.map(e => e.dataset.v))) { await p.click('[data-a=tg][data-v=' + g + ']'); for (const x of await p.$$eval('#allt [data-a=kind]', l => l.map(e => e.dataset.v))) ids.add(x); is('no scrolling in ' + g, await p.$eval('.main', e => e.scrollHeight - e.clientHeight < 3)); }
  is('every type is in a group', ids.size, await p.evaluate(async () => (await (await fetch('/api/builder/options')).json()).types.length));
  await p.click('[data-a=tg][data-v=undead]'); const n = await p.$eval('#allt [data-v="t:Vampire"] i', e => +e.textContent);
  await p.click('#allt [data-v="t:Vampire"]'); await p.waitForFunction(n => document.querySelector('.rh h2')?.textContent.startsWith(n + ' commander'), n); is('the number kept its word', true);
  await p.click('[data-a=open][data-v=types]'); is('it opens where the chosen type is', await p.$eval('.tg[aria-selected=true]', e => e.dataset.v), 'undead');
  await p.fill('#tq', 'gob'); is('the search looks everywhere', await p.$$eval('#allt .tl', l => l.map(e => e.dataset.v)), ['t:Goblin']);
  await p.keyboard.press('Enter'); is('Enter takes the first', await t.peek('p => p.S.kinds'), ['t:Goblin']); is('no errors', t.errs, []); await t.end();
  const m = await open({ phone: true }); await m.home(); await m.p.click('[data-a=open][data-v=types]'); await m.p.waitForSelector('.tg'); is('phone: the groups first', [await m.count('.tg'), await m.count('.tl')], [13, 0]);
  await m.p.click('[data-a=tg][data-v=folk]'); await m.p.waitForSelector('.tl'); is('then one group', await m.p.$eval('.tg', e => e.offsetParent === null)); await m.p.click('.bk'); is('and back', await m.count('.tl'), 0); is('no errors', m.errs, []); await m.end();
};
cases.numbers = async () => {   // every number on the way tiles follows the choices and is the one the finished deck shows. Needs some cards in the test server's collection
  const t = await open({ cards: true }), { p } = t, tile = () => p.$eval('.dir[aria-pressed=true] .dn', e => e.textContent.replace(/\s+/g, ' ').trim()), settled = async () => { await p.waitForTimeout(200); await p.waitForFunction(() => document.querySelectorAll('.dn .mk').length > 2 && !document.querySelector('.dn .spinner')); };
  await t.home(); if (!(await p.evaluate(async () => (await (await fetch('/api/collection')).json()).owned))) { console.log('  (skipped: My Collection is empty here)'); await t.end(); return; }
  await t.pick('Krenko, Mob Boss'); await settled();
  const seen = { start: await tile() };
  for (const [k, q] of [['stronger', '[data-a=br][data-v="3"]'], ['high power', '[data-a=br][data-v="4"]'], ['own cards', '[data-a=src][data-v="0"]']]) { await p.click(q); is(k + ': the old number is gone at once', await t.count('.dn .mk'), 0); await settled(); seen[k] = await tile(); }
  is('every choice moved it', new Set(Object.values(seen)).size, 4);
  const [yours, buy, cash, basic] = [/^(\d+) of 100 yours/, /(\d+) to buy/, /about \$(\d+)/, /(\d+) basic/].map(r => +(r.exec(seen['own cards']) || [0, 0])[1]);
  is('all 100 are told', yours + buy + basic, 100); is('the line beside the button says the same', (await t.text('.gn')).startsWith(yours + ' yours'));
  await t.build(); is('and so does the deck', await p.$$eval('.ow [data-a=hi]', l => l.map(e => e.textContent.replace(/ \(\d+ ha(s|ve) no price\)/, '').replace(/\s+/g, ' ').trim())), [...(yours ? [yours + ' Yours'] : []), ...(basic ? [basic + ' Basic lands to add'] : []), buy ? buy + ' to buy' + (cash ? ', about $' + cash : '') : 'Nothing to buy']);
  await p.click('[data-a=step][data-v="2"]'); await settled(); await p.route('**/api/builder/counts', async r => { await new Promise(s => setTimeout(s, 600)); await r.continue().catch(() => {}); });
  const h = await p.$eval('.dir', e => e.offsetHeight); await p.click('[data-a=br][data-v="2"]'); await p.waitForTimeout(80);
  is('it says that it counts, and nothing jumps', [/Counting/.test(await t.text('.dn')) || (await t.count('.dn .mk')) > 0, await p.$eval('.dir', e => e.offsetHeight)], [true, h]);
  await p.focus('#amt'); for (let i = 0; i < 4; i++) await p.keyboard.press('ArrowLeft'); await settled(); is('the slider too, and it keeps the keyboard', [+/about \$(\d+)/.exec(await tile())?.[1] <= 30, await p.evaluate(() => document.activeElement.id), await t.peek('p => p.S.amt')], [true, 'amt', 20]);
  await p.click('[data-a=br][data-v="3"]'); await settled(); is('the last choice wins', await p.$$eval('.dn', l => l.every(e => /of 100 yours/.test(e.textContent)))); is('no errors', t.errs, []); await t.end();
};
cases.doors = async () => {   // three separate buttons
  const t = await open(), { p } = t; await t.home();
  const b = await p.$$eval('.doors [data-a=door]', l => l.map(e => { const r = e.getBoundingClientRect(), c = getComputedStyle(e); return { x: r.left, r: r.right, border: parseFloat(c.borderTopWidth) > 0, on: e.getAttribute('aria-selected'), bg: c.backgroundColor, o: c.opacity }; }));
  is('each with an edge and room between', b.length === 3 && b.every((x, i) => x.border && x.o === '1' && (!i || x.x - b[i - 1].r >= 8))); is('one is chosen and looks it', [b.map(x => x.on), b[0].bg !== b[1].bg], [['true', 'false', 'false'], true]); await t.end();
};
cases.kept = async () => {   // the app closed and opened again with an empty browser profile: the deck comes back from the server's copy of the settings
  let t = await open({ prefs: true }), { p } = t;
  await t.home(); if (await t.count('[data-a=restart]')) { await p.click('[data-a=restart]'); await p.waitForSelector('.s1g'); }
  await t.pick('Atraxa, Praetors\' Voice'); await t.build(); const m = (await t.sum()).m;
  is('small enough to be kept', await t.peek('p => new Promise(r => setTimeout(() => r(localStorage.getItem("stackwise.builder").length < 200000), 700))'));
  await p.goto('about:blank'); await p.waitForTimeout(700); await t.end();
  t = await open({ prefs: true }); p = t.p; await p.goto(APP + '#/builder'); await p.waitForSelector('#cols .r', { timeout: 30000 });
  is('the same deck', (await t.sum()).m, m); is('no errors', t.errs, []); await t.end();
};
cases.enter = async () => {   // Enter right after typing: never the first of the list before
  const t = await open(), { p } = t;
  await t.home(); await p.click('[data-a=door][data-v=know]');
  await p.route('**/api/builder/commanders', async r => { await new Promise(s => setTimeout(s, 500)); await r.continue().catch(() => {}); });
  await p.fill('#q', 'krenko, mob'); await p.waitForTimeout(250); await p.keyboard.press('Enter');
  await p.waitForSelector('.dir'); is('the one that was typed', await t.peek('p => p.S.cmd'), 'Krenko, Mob Boss'); is('no errors', t.errs, []); await t.end();
};
cases.hasty = async () => {   // Build pressed at once, before the ways to play are there: a deck, not "That was stopped"
  const t = await open(), { p } = t;
  await t.home(); await p.route('**/api/builder/ways', async r => { await new Promise(s => setTimeout(s, 700)); await r.continue().catch(() => {}); });
  await p.click('[data-a=door][data-v=know]'); await p.fill('#q', 'Atraxa, Praetors'); await p.waitForFunction(() => /^Atraxa/.test(document.querySelector('.dbk .ct:not(.ghostt)')?.dataset.c)); await p.click('.dbk .ct >> nth=0');
  await p.click('.how [data-a=build]'); await p.waitForSelector('#cols .r', { timeout: 20000 });
  const s = await t.sum(); is('a deck', [s.n, s.vers, /stopped/.test(s.say || '')], [100, 1, false]);
  const u = await open(); await u.home(); await u.pick('Krenko, Mob Boss'); await p.click('.steps [data-v="1"]'); await t.pick('Meren of Clan Nel Toth');
  await Promise.all([t.build(), u.build()]); is('two windows at once', [(await t.sum()).n, (await u.sum()).n], [100, 100]); await u.end();
  is('no errors', t.errs, []); await t.end();
};
cases.back = async () => {   // Back goes one step back and forward again; the menu leads to the start; nothing is lost
  const t = await open(), { p } = t, step = () => t.peek('p => p.S.step');
  await t.home(); await t.pick('Talrand, Sky Summoner'); await t.build();
  const m = (await t.sum()).m;
  await p.goBack(); await p.waitForSelector('.how'); is('Back: step 2', await step(), 2);
  await p.goBack(); await p.waitForSelector('.s1g'); is('Back: step 1', await step(), 1);
  is('the name is still typed', await p.inputValue('#q'), 'Talrand, Sky Summoner');
  await p.goForward(); await p.goForward(); await p.waitForSelector('#cols .r'); is('forward again', (await t.sum()).m, m);
  await p.keyboard.press('Alt+ArrowLeft'); await p.waitForSelector('.how'); is('Alt+Left: step 2', await step(), 2);
  await t.build(); is('Build with the same wishes shows the same deck', [(await t.sum()).m, (await t.sum()).vers], [m, 1]);
  await p.click('.nav [data-route=builder]'); await p.waitForSelector('.s1g'); is('the menu leads to the start', await step(), 1);
  await p.click('.steps [data-v="3"]'); await p.waitForSelector('#cols .r');
  await p.click('[data-a=restart]'); await p.waitForSelector('.s1g'); is('Start over clears', await t.peek('p => [p.S.cmd, p.S.vers.length]'), [null, 0]);
  await p.click('[data-a=bringback]'); await p.waitForSelector('#cols .r'); is('Bring it back', (await t.sum()).m, m);
  is('no errors', t.errs, []); await t.end();
};
cases.hundred = async () => {   // Advanced adds up to exactly 100, or nothing is built
  const t = await open(), { p } = t;
  await t.home(); await t.pick('Krenko, Mob Boss');
  await p.click('.ftb'); await p.waitForFunction(() => document.querySelector('#sum strong'));
  const all = async () => +(await t.text('#sum strong')).split(' ')[0];
  is('100 at the start', await all(), 100);
  await t.peek('p => { p.S.must = []; }');
  for (let i = 0; i < 70 && await all() === 100; i++) for (const id of ['ramp', 'draw', 'removal', 'protection', 'wipes', 'lands']) await p.evaluate(v => document.querySelector(`[data-a=plus][data-v=${v}]:not(:disabled)`)?.click(), id);
  is('more than 100 is possible', await all() > 100);
  is('and then nothing is built', await p.$eval('.how [data-a=build]', b => b.disabled));
  await p.click('#sum [data-a=balance]'); is('balanced to 100', await all(), 100);
  is('the fun part keeps a dozen', await t.peek('p => p.nums().fun >= 12'));
  const want = await t.peek('p => p.nums().n');
  await t.build(); is('100 cards', (await t.sum()).n, 100);
  const got = await t.peek(`p => { const s = {}, v = p.now(); for (const n in v.m) { const q = v.info[n].pile; s[q] = (s[q] || 0) + v.m[n]; } return Object.fromEntries(['lands', 'ramp', 'draw', 'removal', 'wipes', 'protection'].map(k => [k, s[k] || 0])); }`);
  is('the deck has those numbers, or says so', JSON.stringify(got) === JSON.stringify(want) || await t.peek('p => p.now().changed.some(x => /number/.test(x))'));
  is('no errors', t.errs, []); await t.end();
};
cases.swap = async () => {   // keep, swap, undo, add with something going out, a sent-away card stays away
  const t = await open(), { p } = t;
  await t.home(); await t.pick('Meren of Clan Nel Toth'); await t.build();
  const a = (await t.sum()).m;
  await p.click('#cols .sw >> nth=2');
  const out = await t.peek('p => p.S.pin');
  await p.click('#side [data-a=swap]'); await p.waitForSelector('#side [data-a=swapto]');
  is('up to three to choose from', await t.count('#side [data-a=swapto]') <= 3);
  const inn = await p.$eval('#side [data-a=swapto]', e => e.dataset.v);
  await p.click('#side [data-a=swapto] >> nth=0');
  let b = await t.sum(); is('one out, one in', [b.n, !!b.m[out], b.m[inn]], [100, false, 1]);
  is('it is said', b.say.startsWith(`Out: ${out}. In: ${inn.split(' // ')[0]}.`));
  await p.click('[data-a=undo]'); is('undo', (await t.sum()).m, a);
  await p.click('#cols .sw >> nth=2'); await p.click('#side [data-a=swap]'); await p.waitForSelector('#side [data-a=swapto]'); await p.click('#side [data-a=swapto] >> nth=0');
  await p.click('#cols .sw >> nth=5'); const kept = await t.peek('p => p.S.pin'); await p.click('#side [data-a=keep]');
  await p.click('[data-a=another]'); await p.waitForSelector('.pairs');
  await p.click('[data-a=cmpyes]'); b = await t.sum();
  is('another version: 100, the kept card stays, the swapped one stays away', [b.n, b.vers, b.m[kept], !!b.m[out]], [100, 2, 1, false]);
  await p.click('[data-a=ver][data-v="0"]'); is('version 1 is still there', (await t.sum()).cur, 0);
  const n = (await t.sum()).m, add = n['Vandalblast'] ? 'Shivan Dragon' : 'Craterhoof Behemoth';
  await p.fill('#find', add); await p.waitForSelector('#tal-find [data-pick]'); await p.keyboard.press('Enter');
  await p.waitForSelector('#side [data-a=addfor]');
  is('every suggestion says why', await p.$$eval('#side [data-a=addfor] small', l => l.every(e => e.textContent.length > 5)));
  await p.click('#side [data-a=addfor] >> nth=0'); b = await t.sum(); is('added', [b.n, b.m[add]], [100, 1]);
  is('no errors', t.errs, []); await t.end();
};
cases.changes = async () => {   // Advanced on a finished deck changes only what is needed; Keep version 1 leaves all as it was
  const t = await open(), { p } = t;
  await t.home(); await t.pick('Lathril, Blade of the Elves'); await t.build();
  const a = (await t.sum()).m;
  await p.click('.hd [data-v=adv]'); is('nothing changed yet: nothing to show', await p.$eval('[data-a=rebuild]', b => b.disabled));
  await p.click('[data-a=plus][data-v=draw]'); await p.click('[data-a=plus][data-v=draw]'); await p.click('[data-a=rebuild]'); await p.waitForSelector('.pairs');
  is('two more card draw: two cards change', await t.text('.ch0 h2'), 'Version 2: 2 cards changed');
  await p.goBack(); await p.waitForSelector('#cols .r'); is('Back leaves the comparison', [(await t.sum()).m, (await t.sum()).step], [a, 3]);
  await p.click('.hd [data-v=adv]'); await p.click('[data-a=rebuild]'); await p.waitForSelector('.pairs'); await p.click('[data-a=cmpno]'); is('Keep version 1', (await t.sum()).m, a);
  await p.click('[data-a=rebuild]'); await p.waitForSelector('.pairs'); await p.click('[data-a=cmpyes]'); is('Use version 2', [(await t.sum()).n, (await t.sum()).vers], [100, 2]);
  is('no errors', t.errs, []); await t.end();
};
cases.shop = async () => {   // the shopping list in the words of the stores; the store pages open in the player's own browser
  const t = await open(), { p } = t;
  await t.home(); await t.pick('Yuma, Proud Protector'); await t.build();
  await p.click('[data-a=dlg][data-v=shop]');
  const n = await t.count('#dbdlg [data-shop]:checked');
  await p.click('#dbdlg [data-a=store][data-v=tcg]'); await p.waitForFunction(() => /opens/.test(document.querySelector('#shsay').textContent));
  const l = decodeURIComponent(t.stores[0].url.split('&c=')[1]).split('||');
  is('every ticked card once', l.length, n);
  is("TCGplayer's own name for Yuma", l.includes('1 Yuma, Proud Protector (Borderless)'));
  await p.click('#dbdlg [data-a=store][data-v=ck]'); await p.waitForFunction(() => /Kingdom opens/.test(document.querySelector('#shsay').textContent));
  is('Card Kingdom gets the same cards', [t.stores[1].store, t.stores[1].c.split('||').length], ['cardkingdom', n]);
  await p.click('#dbdlg [data-a=shopall][data-v="0"]'); is('nothing ticked: no store', await p.$eval('#dbdlg [data-v=tcg]', b => b.disabled));
  await p.click('#dbdlg [data-shop] >> nth=0'); const [d] = await Promise.all([p.waitForEvent('download'), p.click('#dbdlg [data-a=saveshop]')]); is('a file', /shopping list\.txt$/.test(d.suggestedFilename()));
  await p.keyboard.press('Escape');
  const on = await p.$eval('#cols a.ln >> nth=1', e => e.dataset.row); await p.dblclick('#cols a.ln >> nth=1'); await p.waitForSelector('.pr-c');
  is('a click on a card opens its art, once, and no shop', [await p.locator('.pr-dlg').count(), await p.textContent('.pr-dlg h2 span'), t.stores.length], [1, on, 2]);
  await p.click('.pr-done'); await p.waitForSelector('.pr-dlg', { state: 'detached' }); await p.click('#cols .sw >> nth=1'); await p.click('#side .at a.lnk'); await p.waitForTimeout(300);
  is('the shop is one click away in the panel', /^https:\/\/www\.tcgplayer\.com\/product\/\d+$/.test(t.stores[2]?.url || ''));
  is('no errors', t.errs, []); await t.end();
};
cases.save = async () => {   // saved, read again: the same 100 cards, and the picture that was chosen
  const t = await open(), { p } = t;
  await t.home(); await t.pick('Heliod, Sun-Crowned'); await t.build();
  await p.fill('#dname', 'Browser check ' + Date.now().toString(36)); await p.keyboard.press('Enter');
  await p.click('#cols .sw >> nth=4'); const n = await t.peek('p => p.S.pin');
  await p.click('#side [data-a=print]'); await p.waitForSelector('dialog[open]'); await p.waitForTimeout(1500);
  await p.click('.pr-dlg .pr-c >> nth=1'); await p.click('.pr-done'); await p.waitForSelector('.pr-dlg', { state: 'detached' });
  const chosen = await t.peek('(p, n) => p.S.prints[n] || null', n);
  is('a version was chosen', !!chosen);
  await p.click('.hd [data-a=save]'); await p.waitForFunction(() => /Saved/.test(document.querySelector('.hd [data-a=save]').textContent));
  const file = await t.peek('p => p.S.file'), text = await p.evaluate(async f => (await (await fetch('/api/deckfile?name=' + encodeURIComponent(f))).json()).text, file);
  is('the file is what is shown', text.trim(), (await t.peek('p => p.theText()')).trim());
  if (chosen) is('with the chosen version', text.includes(`1 ${n} (${String(chosen.set).toUpperCase()}) ${chosen.number}`));
  const c = await p.evaluate(async x => (await fetch('/api/check', { method: 'POST', body: JSON.stringify({ text: x, format: 'commander', commanders: [], name: 'x' }) })).json(), text);
  is('legal, by the app itself', [c.ok, c.lines.filter(l => l.count).reduce((s, l) => s + l.count, 0)], [true, 100]);
  await p.click('.hd [data-a=play]'); await p.waitForFunction(() => location.hash.startsWith('#/play')); is('Play has the deck', await p.evaluate(() => JSON.parse(localStorage.getItem('stackwise.lobby')).file), file);
  is('no errors', t.errs, []); await t.end();
};
cases.art = async () => {   // "Choose art": the whole deck card by card, the commander first; undo; saved, opened again, taken to Play. PICS=<folder> saves pictures
  const t = await open({ w: 1366, h: 768 }), { p } = t, pic = async n => { if (process.env.PICS) { await p.waitForTimeout(1500); await p.screenshot({ path: path.join(process.env.PICS, n + '.png') }); } };
  const title = () => t.text('.pr-dlg h2 span'), pos = () => p.$eval('.pr-pos', e => e.firstChild.textContent), ready = n => p.waitForFunction(n => document.querySelector('.pr-dlg h2 span')?.textContent === n && document.querySelectorAll('.pr-c').length, n), chosen = n => t.peek('(p, n) => p.S.prints[n] || null', n);
  await t.home(); await t.pick('Heliod, Sun-Crowned'); await t.build(); await p.fill('#dname', 'Art check ' + Date.now().toString(36)); await p.keyboard.press('Enter');
  const kinds = Object.keys((await t.sum()).m).length + 1;
  is('one line of buttons', await p.$$eval('.hd .acts > *', l => new Set(l.map(e => Math.round(e.getBoundingClientRect().top))).size), 1); await pic('deck-1366');
  await p.click('.hd [data-a=art]'); await ready('Heliod, Sun-Crowned');
  is('every different card once, the commander first', [await pos(), await p.isDisabled('.pr-prev')], [`1 of ${kinds}`, true]);
  await p.waitForTimeout(1500); await p.click('.pr-dlg .pr-c >> nth=1'); await p.waitForTimeout(300); const cmd = await chosen('Heliod, Sun-Crowned'); is('the commander has new art, the window stays', [!!cmd, await title()], [true, 'Heliod, Sun-Crowned']); await pic('walk-1366');
  await p.keyboard.press('ArrowRight'); await p.waitForFunction(() => /^2 /.test(document.querySelector('.pr-pos').textContent)); const two = await title(); await ready(two); await p.waitForTimeout(1200); is('what the page shows is marked, and not called chosen', await p.$$eval('.pr-now', l => l.map(e => e.textContent)).then(l => l.filter(x => x !== 'Shown now')), []);
  await p.click('.pr-dlg .pr-c >> nth=1'); await p.waitForTimeout(300); is('the second card too', !!(await chosen(two)));
  for (let i = 0; i < kinds; i++) await p.keyboard.press('ArrowRight'); await p.waitForFunction(n => document.querySelector('.pr-pos').firstChild.textContent === `${n} of ${n}`, kinds); await ready('Plains');
  await p.waitForTimeout(1500); await p.click('.pr-dlg .pr-c >> nth=2'); await p.waitForTimeout(300); const land = await chosen('Plains'); is('the basic land at the end', [!!land, await p.isDisabled('.pr-next')], [true, true]);
  await p.click('.pr-done'); is('said', await t.peek('p => p.S.say'), '3 cards have the art you chose.');
  await p.click('[data-a=undo]'); is('Undo takes back the last pick only', [await chosen('Plains'), !!(await chosen(two))], [null, true]);
  await p.click('#cols .sw[data-a=print][data-v=Plains]'); await ready('Plains'); is('a basic land has its own button', await pos(), `${kinds} of ${kinds}`);
  await p.waitForTimeout(1500); await p.click('.pr-dlg .pr-c >> nth=2'); await p.keyboard.press('ArrowLeft'); await p.waitForFunction(() => document.querySelector('.pr-dlg h2 span').textContent !== 'Plains'); await p.keyboard.press('Escape'); await p.waitForSelector('.pr-dlg', { state: 'detached' });
  is('the page shows that card', await t.peek('p => p.S.pin'), 'Plains');
  await p.click('#cols .sw[data-a=card] >> nth=3'); await pic('panel-1366');
  is('the buttons of the card fit', await p.$$eval('#side .ks .btn', l => { const s = document.querySelector('#side').getBoundingClientRect(); return l.every(e => { const r = e.getBoundingClientRect(); return r.right <= s.right && r.bottom <= Math.min(innerHeight, s.bottom); }); }));
  await p.click('.hd [data-a=save]'); await p.waitForFunction(() => /Saved/.test(document.querySelector('.hd [data-a=save]').textContent));
  const file = await t.peek('p => p.S.file'), text = await p.evaluate(async f => (await (await fetch('/api/deckfile?name=' + encodeURIComponent(f))).json()).text, file), has = (n, x) => text.includes(` ${n} (${String(x.set).toUpperCase()}) ${x.number}`);
  is('the saved deck names all three', [has('Heliod, Sun-Crowned', cmd), has(two, await chosen(two)), has('Plains', await chosen('Plains'))], [true, true, true]);
  t.file = file; if (process.env.KEEP) console.log('  saved: ' + file);
  await p.setViewportSize({ width: 1920, height: 1080 }); await p.waitForTimeout(400); is('1920 wide: search beside the hint, one line', await p.$eval('.db1', e => e.getBoundingClientRect().height < 50)); await pic('deck-1920'); await p.click('.hd [data-a=art]'); await ready('Heliod, Sun-Crowned'); await pic('walk-1920'); await p.keyboard.press('Escape');
  is('no errors', t.errs, []); await t.end();
  const m = await open({ phone: true }), q = m.p, snap = async n => { if (process.env.PICS) { await q.waitForTimeout(1500); await q.screenshot({ path: path.join(process.env.PICS, n + '.png') }); } };
  await m.home(); await m.pick('Heliod, Sun-Crowned'); await m.build(); await snap('deck-390'); await q.tap('.hd [data-a=art]'); await q.waitForSelector('.pr-c'); await q.tap('.pr-next'); await q.waitForFunction(() => /^2 /.test(document.querySelector('.pr-pos').textContent)); await snap('walk-390');
  is('phone: the buttons are on the screen', await q.$$eval('.pr-prev, .pr-next, .pr-done', l => l.map(e => { const r = e.getBoundingClientRect(); return r.width > 40 && r.height >= 40 && r.left >= 0 && r.right <= innerWidth && r.bottom <= innerHeight; })), [true, true, true]);
  await q.tap('.pr-done'); await q.tap('#cols .sw >> nth=3'); await q.waitForSelector('#dbdlg'); await snap('panel-390'); is('no errors on the phone', m.errs, []); await m.end();
};
cases.two = async () => {   // two commanders, a Background
  const t = await open(), { p } = t;
  await t.home(); await t.pick('Tymna the Weaver'); await p.click('[data-a=open][data-v=pair]'); await p.fill('#pq', 'thrasios'); await p.click('.pairg .ct >> nth=0');
  await p.waitForSelector('.dir:not(.ghostd)'); await t.build();
  is('both lead, 100 cards', [await t.peek('p => p.now().cmd'), (await t.sum()).n], [['Tymna the Weaver', 'Thrasios, Triton Hero'], 100]);
  is('each price says whose it is', await p.evaluate(() => [...document.querySelectorAll('#side [data-k=cinf] .at')].map(e => e.textContent.split('.')[0])), ['Tymna', 'Thrasios']);
  is('the list names both', (await t.peek('p => p.theText()')).startsWith('// Commander\n1 Tymna the Weaver\n1 Thrasios, Triton Hero\n\n'));
  await p.click('.steps [data-v="1"]'); await t.pick('Wilson, Refined Grizzly'); await p.waitForSelector('[data-k=pairb]'); is('a Background', (await t.text('[data-k=pairb]')).trim(), 'Add a Background');
  await p.click('[data-a=open][data-v=pair]'); await p.click('.pairg .ct >> nth=1'); await p.waitForSelector('.dir:not(.ghostd)'); await t.build(); is('100 with a Background', [(await t.sum()).n, await t.peek('p => p.now().cmd.length')], [100, 2]);
  await p.click('.steps [data-v="1"]'); await t.pick('Krenko, Mob Boss'); is('Krenko leads alone', await t.count('[data-k=pairb]'), 0);
  is('no errors', t.errs, []); await t.end();
};
cases.owned = async () => {   // "Yours" only for what My Collection holds (the server's data must hold OWNED, see the self test)
  const t = await open({ cards: true }), { p } = t;
  await t.home();
  if (!await t.peek('p => p.isReady()') || !(await p.evaluate(async () => (await (await fetch('/api/collection')).json()).owned))) { console.log('  (skipped: My Collection is empty here)'); await t.end(); return; }
  await t.pick('Krenko, Mob Boss'); await t.build();
  const all = await p.evaluate(async () => { const o = []; for (let i = 0; ; i += 500) { const r = await (await fetch(`/api/collection/cards?offset=${i}&limit=500`)).json(); o.push(...r.cards.map(c => ({ n: c.name.split(' // ')[0], free: c.free, decks: (c.decks || []).map(d => d.name) }))); if (!r.cards.length || i + 500 >= r.names) return o; } }), names = new Set(all.map(c => c.n));
  const said = await t.peek(`p => Object.keys(p.now().m).filter(n => p.ownOf(p.card(n)).k === 'yours')`), got = await t.peek(`p => Object.keys(p.now().m).filter(n => p.ownOf(p.card(n)).k === 'get')`);
  is('every "Yours" is in My Collection', said.filter(n => !names.has(n.split(' // ')[0])), []);
  const tied = got.map(n => [n, all.find(c => c.n === n.split(' // ')[0])]).filter(x => x[1]);   // owned, and still to buy: only when every copy lies in a deck nobody ticked, and then the page says which
  is('nothing free is on the shopping list', tied.filter(([, c]) => c.free > 0 || !c.decks.length).map(x => x[0]), []);
  is('to buy although owned: it says in which deck yours is', await t.peek(`(p, l) => l.map(n => p.ownOf(p.card(n)).away)`, tied.map(x => x[0])), tied.map(([, c]) => `Yours is in ${[...c.decks].sort((a, b) => a.localeCompare(b)).map(d => `"${d}"`).join(' and ')}, which stays whole.`));
  is('some are', said.length > 0);
  await p.click('[data-v="own:yours"]'); is('a click shows only those', await p.$$eval('#cols .r', l => l.length), await t.peek(`p => Object.keys(p.now().m).filter(n => { const o = p.ownOf(p.card(n)); return o.k === 'yours' || o.k === 'basic' && o.free > 0; }).length`));
  is('no errors', t.errs, []); await t.end();
};
cases.loading = async () => {   // opened right after a start: "still loading" from My Collection is never "no cards" (it said 0 yours, everything to buy, for the whole visit)
  const t = await open({ cards: true }), { p } = t; let no = 0, empty = false;
  await p.context().route('**/api/collection', async r => no-- > 0 ? r.fulfill({ json: { ok: false, error: 'the card database is still loading; try again in a few seconds' } }) : empty ? r.fulfill({ json: { ok: true, owned: 0, names: 0 } }) : r.fallback());
  await t.home();
  if (!(await p.evaluate(async () => (await (await fetch('/api/collection')).json()).owned))) { console.log('  (skipped: My Collection is empty here)'); await t.end(); return; }
  const yours = () => p.waitForFunction(() => /[1-9]\d* (of 100 )?yours/i.test(document.querySelector('.dbk').innerText.replace(/\s+/g, ' ')), null, { timeout: 25000 }).then(() => true, () => false);
  const again = async n => { await p.waitForTimeout(700); await p.goto('about:blank'); no = n; await p.goto(APP + '#/builder'); await p.waitForSelector('.dbk .steps'); };
  await t.pick('Krenko, Mob Boss'); await p.click('[data-a=src][data-v="0"]'); is('step 2: yours are counted', await yours());
  await again(4); await p.waitForTimeout(2500);
  is('step 2, still loading: "Only my cards" stays', [await t.peek('p => p.S.src'), await p.getAttribute('[data-a=src][data-v="0"]', 'aria-pressed')], ['0', 'true']);
  await p.click('[data-a=src][data-v=any]'); await p.click('[data-a=src][data-v="0"]'); is('and can be chosen: nobody says "Add your cards first"', await t.count('#dbdlg[open] h2'), 0);
  is('then yours are counted, without leaving the page', [await yours(), await t.peek('p => p.S.src'), no < 0], [true, '0', true]);
  await t.build(); is('step 3: yours', await yours());
  await again(4); is('step 3, opened while loading: yours', [await yours(), await t.peek('p => Object.keys(p.now().m).some(n => p.ownOf(p.card(n)).k === "yours")')], [true, true]);
  await p.click('.steps [data-v="1"]'); await p.click('[data-a=door][data-v=mine]'); await again(4);
  is('step 1, From my cards, still loading: says so', [/Reading My Collection/.test(await t.text('[data-k=mine]')), /no cards in My Collection/.test(await t.text('[data-k=mine]'))], [true, false]);
  is('then the list from my cards', await p.waitForSelector('#own', { timeout: 25000 }).then(() => true, () => false));
  await p.click('#own ~ span').catch(() => {}); await p.goto(APP + '#/home'); await p.waitForTimeout(500);
  no = 3; await p.click('.nav [data-route=builder]'); await p.waitForTimeout(1200); await p.click('.nav [data-route=home]'); await p.waitForTimeout(1500); const left = no; await p.waitForTimeout(2500); is('nobody asks on after the page is left', no, left);
  empty = true; await p.evaluate(() => { const s = JSON.parse(localStorage.getItem('stackwise.builder')); s.s.step = 2; s.s.src = '0'; s.s.srcBy = 'me'; localStorage.setItem('stackwise.builder', JSON.stringify(s)); });
  await again(2); await p.waitForFunction(() => document.querySelector('[data-a=src][data-v=any]')?.getAttribute('aria-pressed') === 'true', null, { timeout: 25000 }).catch(() => {});
  is('somebody who really has no cards: any card', await t.peek('p => p.S.src'), 'any');
  is('no errors', t.errs, []); await t.end();
};
cases.cold = async () => {   // what a first visit stumbled on (Dec 25, 2026)
  const t = await open({ w: 1366, h: 768 }), { p } = t, first = async q => { await p.fill('#q', q); await p.waitForTimeout(700); return p.evaluate(() => document.querySelector('.dbk .ct:not(.ghostt)')?.dataset.c || document.querySelector('.rh h2').textContent); };
  await t.home();
  is('the first page comes with its pictures', await p.evaluate(() => [...document.querySelectorAll('#grid .ct .cd')].filter(e => !e.querySelector('img')?.naturalWidth).length), 0);
  await p.fill('#kq', 'krenko'); await p.press('#kq', 'Enter'); await p.waitForTimeout(700); is('a name typed as a wish is looked up as a name', await p.evaluate(() => [document.querySelector('#q')?.value, document.querySelector('.dbk .ct')?.dataset.c]), ['krenko', 'Krenko, Mob Boss']);
  is('the best known one first', [await first('edgar'), await first('atraxa'), await first('zur')], ['Edgar Markov', "Atraxa, Praetors' Voice", 'Zur the Enchanter']);
  is('hyphens, spaces and slips', [await first('ur dragon'), await first('niv mizzet'), await first('krenco')], ['The Ur-Dragon', 'Niv-Mizzet, Parun', 'Krenko, Mob Boss']);
  is('a nobody', await first('qqqqzz'), 'Nobody found');
  await t.pick('Krenko, Mob Boss'); const y = await p.evaluate(() => Math.round(document.querySelector('.two').getBoundingClientRect().top)); await p.waitForSelector('.dir:not(.ghostd)'); await p.waitForTimeout(500);
  is('nothing jumps when the ways to play arrive', Math.abs(await p.evaluate(() => Math.round(document.querySelector('.two').getBoundingClientRect().top)) - y) < 3);
  await p.click('[data-a=fine]'); await p.waitForSelector('#n-lands'); await p.fill('#n-lands', '33'); await p.keyboard.press('Enter'); is('a number can be typed', await t.peek('p => p.S.slots'), { lands: 33 });
  await p.click('#must'); await p.keyboard.type('Purphoros, God'); await p.keyboard.press('Enter'); await p.keyboard.type('Shared Anim'); await p.keyboard.press('Enter'); await p.waitForTimeout(900); is('Enter at once', [await t.peek('p => p.S.must'), await p.inputValue('#must')], [['Purphoros, God of the Forge', 'Shared Animosity'], '']);
  await t.build(); await p.waitForTimeout(600); is('the commander stays beside the new deck until the pointer moves', /cmdr/.test(await p.evaluate(() => document.querySelector('#side').className)));
  const r = await p.$eval('#cols .r', e => { const b = e.getBoundingClientRect(); return [b.x + 90, b.y + 9]; }); await p.mouse.move(...r, { steps: 3 }); await p.waitForTimeout(300); is('then the card', /one/.test(await p.evaluate(() => document.querySelector('#side').className)));
  is('Sol Ring stays in another version', await p.evaluate(async () => { const o = []; for (const version of [1, 2, 3, 4]) { const d = await (await fetch('/api/builder/build', { method: 'POST', body: JSON.stringify({ commander: 'Krenko, Mob Boss', bracket: 2, version }) })).json(); o.push(d.cards.some(c => c.name === 'Sol Ring')); } return o; }), [true, true, true, true]);
  is('like a precon is a good deal cheaper than high power, no card without a price', await p.evaluate(async () => { const m = []; for (const bracket of [2, 4]) { const d = await (await fetch('/api/builder/build', { method: 'POST', body: JSON.stringify({ commander: "Atraxa, Praetors' Voice", bracket }) })).json(); m.push(d.money); } return [m[0].cost < 0.5 * m[1].cost, m[0].noPrice]; }), [true, 0]);
  // (80 % is what DeckBuilder promises for a small budget; the prices are today's, so a line at 85 % failed for one deck of four: $20.80 of $25)
  is('the money is used', await p.evaluate(async () => { const o = []; for (const [commander, budget] of [['Sephiroth, Fabled SOLDIER', 50], ['Heliod, Sun-Crowned', 60], ['Syr Gwyn, Hero of Ashvale', 25], ['Krenko, Mob Boss', 30]]) { const d = await (await fetch('/api/builder/build', { method: 'POST', body: JSON.stringify({ commander, bracket: 2, budget }) })).json(); o.push(d.money.cost > budget * .8 && d.money.cost <= budget + .001 ? 'ok' : commander + ' ' + d.money.cost); } return o; }), ['ok', 'ok', 'ok', 'ok']);
  await p.click('.steps [data-v="1"]'); await t.pick('The Ur-Dragon'); await p.waitForSelector('.dir:not(.ghostd)'); await p.click('[data-a=src][data-v=few]'); await p.fill('#amtn', '30'); await p.waitForTimeout(500);
  is('a commander dearer than the budget is said before the build', /^The Ur-Dragon alone costs about \$\d+, more than you chose\./.test((await t.text('.gs')).trim()));
  is('no errors', t.errs, []); await t.end();
};
cases.keys = async () => {   // everything without a mouse
  const t = await open(), { p } = t;
  await t.home();
  await p.focus('#kq'); await p.keyboard.type('vampires'); await p.keyboard.press('Enter'); is('a word and Enter', await t.peek('p => p.S.kinds'), ['t:Vampire']);
  await p.click('[data-a=door][data-v=know]'); await p.keyboard.type('edgar mark'); await p.waitForFunction(() => /Edgar/.test(document.querySelector('.dbk .ct:not(.ghostt)')?.dataset.c || '')); await p.waitForTimeout(250); await p.keyboard.press('Enter');
  await p.waitForSelector('.dir:not(.ghostd)'); is('Enter takes the first', await t.peek('p => p.S.cmd'), 'Edgar Markov');
  await p.focus('.how [data-a=build]'); await p.keyboard.press('Enter'); await p.waitForSelector('#cols .r');
  await p.focus('#cols [data-row][tabindex="0"]'); const a = await p.evaluate(() => document.activeElement.dataset.row); await p.keyboard.press('ArrowDown'); const b = await p.evaluate(() => document.activeElement.dataset.row); is('arrows walk the list', a !== b && !!b);
  await p.keyboard.press('Tab'); is('Tab: its own button', await p.evaluate(() => [document.activeElement.className, document.activeElement.dataset.v]), ['sw', b]);
  await p.keyboard.press('Enter'); is('held at the side', await t.peek('p => p.S.pin'), b);
  await p.keyboard.press('Escape'); is('Esc lets go', await t.peek('p => p.S.pin'), null);
  await p.click('[data-a=more]'); await p.keyboard.press('ArrowDown'); is('the menu', await p.evaluate(() => /Copy list/.test(document.activeElement.textContent))); await p.keyboard.press('Escape'); is('closed', await t.count('.menu'), 0);
  is('no errors', t.errs, []); await t.end();
};
cases.trouble = async () => {   // a server that fails: plain words, nothing lost, and it goes on
  const t = await open(), { p } = t; let off = false;
  await p.context().route('**/api/builder/{build,adjust,swap,cuts,compare}', r => off ? r.abort() : r.fallback());
  await t.home(); await t.pick('Prosper, Tome-Bound'); await p.waitForTimeout(1500); await p.click('[data-a=br][data-v="3"]'); off = true; await p.waitForTimeout(400);
  await p.click('.how [data-a=build]'); await p.waitForSelector('.go .sayb'); is('it says something', (await t.text('.go .sayb')).length > 15);
  is('the button is back', await p.$eval('.how [data-a=build]', b => !b.disabled));
  off = false; await t.build(); is('then it works', (await t.sum()).n, 100);
  off = true; await p.click('[data-a=another]'); await p.waitForFunction(() => document.querySelector('.say').textContent.length > 20 && !/Ready/.test(document.querySelector('.say').textContent)); is('the deck stays', (await t.sum()).n, 100);
  await t.end();
};
cases.phone = async () => {
  const t = await open({ phone: true }), { p } = t, side = () => p.evaluate(() => document.getElementById('main').scrollWidth - document.getElementById('main').clientWidth);
  await t.home(); is('no sideways scrolling', await side(), 0);
  await p.click('#dbdock [data-a=toresults]'); await p.waitForTimeout(700); await p.click('.dbk .ct >> nth=1'); await p.waitForSelector('.dir:not(.ghostd)'); is('step 2 fits', await side(), 0);
  await t.build(); is('the deck fits', [await side(), (await t.sum()).n], [0, 100]);
  await p.click('#cols .sw >> nth=3'); await p.click('#dbdlg [data-a=swap]'); await p.waitForSelector('#dbdlg [data-a=swapto]'); await p.click('#dbdlg [data-a=swapto] >> nth=0'); await p.waitForSelector('#dbdlg', { state: 'detached' }); is('swapped', [await t.count('#dbdlg'), (await t.sum()).n], [0, 100]);
  await p.goBack(); await p.waitForSelector('.how'); is('Back', await t.peek('p => p.S.step'), 2);
  is('no errors', t.errs, []); await t.end();
};
cases.one = async () => {   // picture, price and link of a line are the same printing
  const t = await open(), { p } = t;
  await t.home(); await t.pick('Atraxa, Praetors\' Voice'); await t.build(); await p.waitForTimeout(2500);
  const l = await t.peek(`async p => { const o = []; for (const n in p.now().m) { const c = p.card(n), e = document.querySelector('#cols [data-row="' + CSS.escape(n) + '"]'); o.push([n, c.ps, c.pn, c.pid, e ? e.href : '']); } return o; }`);
  if (!l.some(x => x[1])) { console.log('  (skipped: this copy of the prices is from before 0.3.6)'); await t.end(); return; }
  is('every line links to the priced printing', l.filter(x => x[3] && x[4] !== 'https://www.tcgplayer.com/product/' + x[3]).map(x => x[0]), []);
  await p.click('[data-a=show][data-v=pics]'); await p.waitForTimeout(2500);
  is('and the picture asked for is that one', await p.$$eval('#cols .cd', e => e.filter(x => !/\|\w+\|/.test(x.dataset.p)).length), 0);
  await t.end();
};
cases.limits = async () => {   // Advanced: every button of "Most for one card" is whole and can be pressed, in every window and with large letters
  for (const size of ['', '130']) for (const [w, h] of [[1366, 700], [1600, 900], [1920, 1080]]) {
    const t = await open({ w, h }), { p } = t, what = `${w} wide${size && ', 130 %'}`;
    if (size) await p.addInitScript(() => localStorage.setItem('app.settings', '{"textSize":"130"}'));
    await t.home(); await t.pick('Krenko, Mob Boss'); await t.build(); await p.click('.btn.adv'); await p.waitForSelector('[data-a=cap]'); await p.locator('[data-a=cap] >> nth=0').scrollIntoViewIfNeeded();
    is('every price button, ' + what, await p.$$eval('[data-a=cap]', l => l.map(b => { const q = b.getBoundingClientRect(), at = x => b.contains(document.elementFromPoint(x, q.top + q.height / 2)); return at(q.left + 4) && at(q.right - 4) && q.right <= b.closest('.f3').getBoundingClientRect().right + 1 ? '' : b.textContent; }).filter(Boolean)), []);
    await p.click('[data-a=cap][data-v="50"]'); is('pressed', await t.peek('p => p.S.cap'), 50); await t.end();
  }
};
cases.honest = async () => {   // before prices: one sentence and the way to them, no "$0"; the way only asks; and two decks side by side outlive the page's own reload
  const t = await open({ w: 1366, h: 700 }), { p } = t;
  await p.route('**/api/builder/options', async r => { const o = await (await r.fetch()).json(); o.prices = false; delete o.pricesFrom; delete o.pricesComing; await r.fulfill({ json: o }); });
  for (const x of ['commanders', 'build', 'ways', 'counts', 'adjust', 'compare']) await p.route('**/api/builder/' + x, async r => { const bare = v => { if (Array.isArray(v)) v.forEach(bare); else if (v && typeof v === 'object') { delete v.price; delete v.worth; Object.values(v).forEach(bare); } return v; }; await r.fulfill({ json: bare(await (await r.fetch()).json()) }); });
  await t.home(); await t.pick('Krenko, Mob Boss'); await p.click('.dbpr [data-v="0"]'); await t.build(); await p.waitForTimeout(500);
  const strip = await t.text('.strp'); is('the strip', [/prices are off/.test(strip), /without a price|\$/.test(strip)], [true, false]);
  await p.click('.shopb'); await p.waitForSelector('#dbdlg[open]'); const shop = await t.text('#dbdlg'); is('the shopping list', [/cards? to buy, prices are off/.test(shop), /without a price|\$0/.test(shop)], [true, false]);
  await p.click('#dbdlg [data-a=askprices]'); await p.waitForSelector('.dbpr'); is('"Switch on" asks, and switches nothing on', await p.evaluate(() => JSON.parse(localStorage.getItem('app.settings') || '{}').onlineInsights === true), false);
  await p.click('[data-a=another]'); await p.waitForSelector('[data-a=cmpno]'); const both = await t.peek('p => [p.S.cmp.a.m, p.S.cmp.b.m]');
  await p.waitForTimeout(600); await p.reload(); await p.waitForSelector('[data-a=cmpno]', { timeout: 60000 }); is('the same two decks after a reload', await t.peek('p => [p.S.cmp.a.m, p.S.cmp.b.m]'), both);
  await p.click('[data-a=cmpyes]'); await p.waitForFunction(() => !document.querySelector('[data-a=cmpno]')); is('and the new one can be taken', (await t.sum()).vers, 2); await p.unrouteAll({ behavior: 'ignoreErrors' });
  is('no errors', t.errs, []); await t.end();
};
cases.prices = async () => {   // somebody who never had a price list: asked once, "no" is kept, a failed try says so and can be repeated, then they appear by themselves
  const t = await open(), { p } = t, bar = () => p.$eval('.dbpr', e => e.textContent.replace(/\s+/g, ' ').trim()).catch(() => '');
  let mode = 'none', asks = [];
  await p.route('**/api/builder/options', async r => {
    if (r.request().method() === 'POST') asks.push(r.request().postDataJSON?.() || {});
    const o = await (await r.fetch({ method: 'GET', postData: '' })).json();   // (the real server is not asked for prices: it would fetch them)
    delete o.pricesComing; delete o.pricesFailed;
    if (mode !== 'there') { o.prices = false; delete o.pricesFrom; }
    if (mode === 'coming') o.pricesComing = true; if (mode === 'failed') o.pricesFailed = true;
    await r.fulfill({ json: o });
  });
  await t.home(); is('asks', /^Show card prices\?/.test(await bar())); is('and fetches nothing before the yes', asks, []);
  await p.click('.dbpr [data-v="0"]'); is('no: the line is gone', await bar(), ''); is('and nothing was fetched', asks, []);
  await p.reload(); await p.waitForSelector('.dbk .ct:not(.ghostt)', { timeout: 60000 }); is('not asked again', await bar(), '');
  await p.evaluate(() => { const s = JSON.parse(localStorage.getItem('app.settings') || '{}'); delete s.onlineInsights; localStorage.setItem('app.settings', JSON.stringify(s)); });
  await p.reload(); await p.waitForSelector('.dbpr'); mode = 'failed'; await p.click('.dbpr [data-v="1"]');
  await p.waitForFunction(() => /No card prices right now/.test(document.querySelector('.dbpr')?.textContent)); is('asked the server once', asks.length, 1); is('online', asks[0].online);
  mode = 'coming'; await p.click('.dbpr [data-v="1"]'); await p.waitForFunction(() => /Getting today/.test(document.querySelector('.dbpr')?.textContent)); for (let i = 0; i < 40 && asks.length < 2; i++) await sleep2(50);   // (the line changes at the click, before the request is out)
  is('the button says it was asked for', asks[1]?.asked);
  mode = 'there'; await p.waitForFunction(() => !document.querySelector('.dbpr')); is('the first page is there again, now in the order of the new list', await p.waitForFunction(() => document.querySelectorAll('.dbk .ct:not(.ghostt)').length > 5, null, { timeout: 5000 }).then(() => true, () => false));
  is('no errors', t.errs, []); await t.end();
};

cases.small = async () => {   // 0.3.6 leftovers: the picture beside the list, a deck without Game Changers, the shopping list on a phone
  const WHERE = process.env.SHOTS;
  { const t = await open({ w: 1366, h: 700 }), { p } = t; await t.home(); await t.pick('Krenko, Mob Boss'); await t.build();   // "Show me a hand": seven cards in one row, the buttons under them
    await p.locator('.dbk [data-a=hand]').first().click(); await p.waitForSelector('#dbdlg .h7 span'); await p.waitForTimeout(500);
    is('an opening hand: seven readable cards, buttons under them', await p.evaluate(() => { const c = [...document.querySelectorAll('#dbdlg .h7 > span')].map(e => e.getBoundingClientRect()), b = [...document.querySelectorAll('#dbdlg .m-foot button')].map(e => e.getBoundingClientRect()); return [c.length, c.every(r => r.width > 90 && r.top === c[0].top), b.every(r => r.height < 60 && r.top >= c[0].bottom)]; }), [7, true, true]);
    await t.end(); }
  for (const [w, h] of [[1920, 950], [1366, 700]]) {   // "Help me choose": going along the commanders, the picture never lies on the others
    const t = await open({ w, h }), { p } = t; await t.home(); await p.waitForTimeout(600);
    for (const i of [0, 1, 4]) { await p.mouse.move(w - 30, 20); await p.hover(`.dbk #grid .ct:not(.ghostt) >> nth=${i}`); await p.waitForSelector('#dbprev:not([hidden])'); await p.waitForTimeout(250);
      is(`${w}: commander ${i}: none is covered`, await p.evaluate(() => { const q = document.getElementById('dbprev').getBoundingClientRect(); return [...document.querySelectorAll('.dbk #grid .ct')].filter(e => { const b = e.getBoundingClientRect(); return b.width && b.right > q.left + 1 && b.left < q.right - 1 && b.bottom > q.top && b.top < q.bottom; }).length; }), 0); }
    await t.end();
  }
  for (const [w, h] of [[1920, 950], [1366, 700]]) {
    const t = await open({ w, h, cards: true }), { p } = t;
    await p.route('**/api/collection', r => r.fulfill({ json: { ok: true, owned: 500, names: 400 } }));
    await p.route('**/api/builder/commanders', async r => { const a = await r.fetch(), j = await a.json(); (j.items || j.list || j.commanders || []).forEach((c, i) => { c.yours = { have: 90 - i, exact: true }; }); r.fulfill({ json: j }); });
    await t.home(); await p.click('[data-a=door][data-v=mine]'); await p.waitForSelector('.dbk .ct .l2 .n'); await p.waitForTimeout(400);
    const n = await t.count('.dbk .grid .ct:not(.ghostt)');
    for (const i of [0, 2, n - 1]) {
      await p.mouse.move(w - 30, h / 2); await p.mouse.move(w - 60, h / 2 + 20); await p.hover(`.dbk .grid .ct:not(.ghostt) >> nth=${i}`); await p.waitForSelector('#dbprev:not([hidden])');
      is(`${w}: card ${i}: no "of 100" is covered`, await p.evaluate(() => { const q = document.getElementById('dbprev').getBoundingClientRect(); return [...document.querySelectorAll('.dbk .ct .l2 .n')].filter(e => { const b = e.getBoundingClientRect(); return b.width && b.right > q.left && b.left < q.right && b.bottom > q.top && b.top < q.bottom; }).length; }), 0);
      is(`${w}: and it is on the screen`, await p.evaluate(() => { const q = document.getElementById('dbprev').getBoundingClientRect(); return q.left >= 0 && q.top >= 0 && q.bottom <= innerHeight && q.width > 240; }));
    }
    if (WHERE) await p.screenshot({ path: `${WHERE}/builder-mine-${w}.png` });
    is('no errors', t.errs, []); await t.end();
  }
  const g = await open({ w: 1366, h: 700 });
  await g.home(); await g.pick('Yuma, Proud Protector'); await g.p.click('[data-a=br][data-v="3"]'); await g.p.click('[data-a=fine], [data-a=open][data-v=fine]'); await g.p.click('[data-a=gc][data-v="0"]');
  is('without Game Changers: what that means', /mostly counts as Bracket 2/.test(await g.text('.lims')));
  if (WHERE) { await g.p.waitForTimeout(700); await g.p.evaluate(() => document.querySelector('.lims').scrollIntoView({ block: 'center' })); await g.p.screenshot({ path: `${WHERE}/builder-gc-1366.png` }); }
  await g.p.click('[data-a=gc][data-v="1"]'); is('with them: what they are', /official list/.test(await g.text('.lims'))); is('no errors', g.errs, []); await g.end();
  const m = await open({ phone: true }), { p } = m;
  await m.home(); await m.pick('Yuma, Proud Protector'); await m.build(); await p.evaluate(() => 0);
  if (!await p.isVisible('[data-a=dlg][data-v=shop]')) await p.click('[data-a=open][data-v=more]');
  await p.click('[data-a=dlg][data-v=shop]'); await p.click('#dbdlg .nmb >> nth=0'); await p.waitForSelector('#dbdlg .shc .cd');
  is('phone: a tap shows the card, no shop opens', [m.stores.length, await m.count('#dbdlg .shc')], [0, 1]);
  await p.waitForTimeout(1500); if (WHERE) await p.screenshot({ path: `${WHERE}/builder-shop-phone.png` });
  await p.click('#dbdlg .nmb >> nth=1'); is('phone: one card at a time', await m.count('#dbdlg .shc'), 1);
  await p.click('#dbdlg .shc a'); await p.waitForTimeout(300); is('phone: the button opens the shop', m.stores.length, 1);
  await p.click('#dbdlg .nmb >> nth=1'); is('phone: a second tap closes it', await m.count('#dbdlg .shc'), 0);
  is('no errors', m.errs, []); await m.end();
};

for (const [n, f] of Object.entries(cases)) {
  if (only.length && !only.includes(n)) continue;
  const g = good, b = bad, t0 = Date.now();
  try { await f(); } catch (e) { bad++; console.log(`  FAIL ${n} stopped: ${String(e && e.stack || e).slice(0, 600)}`); }
  console.log(`${n.padEnd(10)} ${good - g} passed, ${bad - b} failed (${((Date.now() - t0) / 1000).toFixed(1)} s)`);
}
await chrome.close();
console.log(bad ? `${bad} FAILED` : `ALL ${good} PASSED`);
process.exitCode = bad ? 1 : 0;
