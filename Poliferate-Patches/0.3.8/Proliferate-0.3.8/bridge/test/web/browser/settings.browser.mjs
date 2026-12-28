// Settings in tabs, in the app and at the table: switching moves nothing, every setting is there once and is saved, links and keys work.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   CHANNEL=chrome node bridge/test/web/browser/settings.browser.mjs [case]      WEB=<another copy's bridge/web> runs it on that copy
// "moves" and "all" also run on 0.3.6's page (one long page with links on the left): "moves" fails there, "all" passes, so its list is that page's.
import path from 'node:path';
import { browser, fakeServer, sleep, go, read, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), only = process.argv.slice(2);
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const TABS = ['stops', 'playing', 'display', 'updates', 'data'];
/** The app's server; job = how the last card update went. */
function server({ job, link = 'here' } = {}) {
  const s = fakeServer(), base = s.answer; s.auto = [];
  s.answer = r => {
    const at = new URL(r.request().url()).pathname, body = r.request().postData();
    if (at === '/api/update/settings') s.auto.push(JSON.parse(body).autoInstallCards);
    const j = { '/api/online/link': { ok: true, state: link }, '/api/update/settings': { ok: true }, '/api/cards/status': { ok: true, ...(job ? { job } : {}) } }[at];
    return j ? r.fulfill({ json: j }).catch(() => {}) : base(r);
  };
  return s;
}
const open = async (b, { w = 1366, h = 700, hash = '#/settings', phone = false, state = {}, srv = server() } = {}) => {
  const x = await b.open(srv, { web: WEB, phone, state: { 'online.insights.asked': '1', ...state } });
  await x.page.setViewportSize({ width: w, height: h }); await go(x.page, hash, 900); return { ...x, p: x.page };
};
const tab = async (p, id) => { const t = p.locator('#tab-' + id); if (await t.count()) { await t.click(); await sleep(60); } };
const openTab = p => p.evaluate(() => [...document.querySelectorAll('.set-tabs [aria-selected="true"]')].map(t => t.dataset.tab).join() + '/' + [...document.querySelectorAll('.set-group')].filter(g => g.offsetParent).map(g => g.dataset.group).join());

const cases = {
  /** The complaint itself: a click on a group's name, wherever you were in the last one. */
  async moves(b) {
    for (const [w, h, text] of [[1366, 700, '100'], [1366, 700, '130'], [1920, 1080, '100'], [1000, 700, '100']]) {
      const { p, close } = await open(b, { w, h, state: { 'app.settings': JSON.stringify({ textSize: text }) } });
      const names = p.locator('.settings [role=tab]:visible, .settings nav a:visible'), n = await names.count();
      const places = () => p.evaluate(() => [...document.querySelectorAll('.page-head h1, .page-head [data-tour-replay], .settings [role=tab], .settings nav a')].map(e => { const r = e.getBoundingClientRect(); return [r.x, r.y, r.width].map(Math.round).join(' '); }).concat('page ' + Math.round(document.querySelector('.main').scrollTop)));
      const was = await places(), moved = [];
      for (let i = 0; i < 2 * n; i++) {
        // read to the end of this group first, then the next one
        await p.evaluate(() => { const s = document.querySelector('.set-body'); if (s) s.scrollTop = 9999; });
        await names.nth(i % n).click(); await sleep(500);
        if (JSON.stringify(await places()) !== JSON.stringify(was)) moved.push(await names.nth(i % n).innerText());
      }
      eq(`${w}x${h}, text ${text} %: more than one group, and nothing moved at`, [n > 1, moved], [true, []]);
      const shown = [];
      for (const t of TABS) { await tab(p, t); shown.push(await p.evaluate(() => { const g = [...document.querySelectorAll('.set-group')].filter(g => g.offsetParent), s = document.querySelector('.set-body'); return [g.map(x => x.dataset.group).join(), Math.round(s.scrollTop), s.scrollWidth > s.clientWidth, document.querySelector('.main').scrollHeight > document.querySelector('.main').clientHeight + 1].join(' '); })); }
      eq(`${w}x${h}, text ${text} %: one group, from its start, nothing sideways, the page itself never scrolls`, shown, TABS.map(t => `${t} 0 false false`));
      await close();
    }
  },
  /** Every setting of the 0.3.6 page: there once, under one tab, and it saves what it saved. */
  async all(b) {
    const srv = server(), { p, close } = await open(b, { srv, state: { 'play.settings': JSON.stringify({ remembered: { a: 'Yes' } }) } });
    const boxes = {   // id: [saved under, the key in it]
      stopsEnabled: ['play.settings', 'stops.enabled'], autoPay: ['play.settings', 'autoPay'], commanderHome: ['play.settings', 'commanderHome'],
      highContrast: ['app.settings', 'highContrast'], palette: ['app.settings', 'palette'], onlineInsights: ['app.settings', 'onlineInsights'], showSupportBanner: ['app.settings', 'showSupportBanner'] };
    for (const k of ['stopWhenTargeted', 'stopWhenAttacked', 'stopOnMassEffects', 'stopBeforeMyTurn', 'stopOnEveryOpponentSpell', 'stopToPlay', 'endTurnInterrupts']) boxes[k] = ['play.settings', 'stops.' + k];
    const segs = { animSpeed: 4, cmdEntrance: 3, cardSize: 3, textSize: 3, reducedMotion: 3 };
    const all = [...Object.keys(boxes).map(k => '#' + k), '#beginnerTips', '#autoCards', '#joinLinksOn', '#oppPace', ...Object.keys(segs).map(k => `[data-seg="${k}"]`), '#cuCheck', '#cuInstall', '#cuUndo', '#forget', '#bugReport', '#resetAll', '#auCheck',
      ...['master', 'music', 'effects', 'ui'].map(k => `[data-vol="${k}"]`), '[data-mute]', '[data-heart]', '[data-bgmute]', '[data-track]', '[data-test]', '[data-reset]', '[data-tour-replay]'];
    await p.waitForSelector('#joinLinksOn', { state: 'attached' }); await p.waitForSelector('#auCheck', { state: 'attached' });
    eq('each once', await p.evaluate(l => l.filter(s => document.querySelectorAll('.view ' + s).length !== 1), all), []);
    eq('20 steps', await p.locator('[data-step]').count(), 20);
    eq('nothing else on the page', await p.evaluate(l => [...document.querySelectorAll('.settings :is(input, select, button)')].filter(e => !e.closest('[role="tablist"], [data-seg], #oppPace') && !e.matches(l.join()) && !e.matches('[data-step], .m-adv-btn')).map(e => e.outerHTML.slice(0, 80)), all), []);
    const at = (o, k) => k.split('.').reduce((x, y) => x?.[y], o), where = {};
    const show = async sel => { for (const t of TABS) { await tab(p, t); if (await p.locator('.view ' + sel).evaluate(e => !!e.closest('.set-row, .panel').offsetParent)) return t; } return 'nowhere'; };
    const wrong = [];
    for (const [id, [key, k]] of Object.entries(boxes)) {
      where[id] = await show('#' + id);
      const on = await p.locator('#' + id).isChecked(), val = v => id === 'palette' ? (v ? 'cb' : 'default') : v;
      for (const want of [!on, on]) { await p.locator(`.switch:has(#${id})`).click(); const got = at(await read(p, key), k); if (got !== val(want)) wrong.push([id, got]); }
    }
    for (const [id, n] of Object.entries(segs)) {
      where[id] = await show(`[data-seg="${id}"]`);
      const l = p.locator(`[data-seg="${id}"] button`); if (await l.count() !== n) wrong.push([id, 'choices']);
      for (let i = n - 1; i >= 0; i--) { await l.nth(i).click(); const v = await l.nth(i).getAttribute('data-v'), got = (await read(p, 'app.settings'))[id]; if (String(got) !== v || await l.nth(i).getAttribute('aria-pressed') !== 'true') wrong.push([id, v, got]); }
    }
    where.oppPace = await show('#oppPace');
    for (const v of ['relaxed', 'fast', 'normal', 'smart']) { await p.locator(`#oppPace [data-v="${v}"]`).click(); const got = (await read(p, 'play.settings')).stops.oppPace; if (got !== v) wrong.push(['oppPace', v, got]); }
    where.steps = await show('#stepGrid');
    for (const which of ['myStops', 'theirStops']) { const c = p.locator(`[data-which="${which}"][data-step="UPKEEP"]`), on = await c.isChecked(); await c.click(); if ((await read(p, 'play.settings')).stops[which].includes('UPKEEP') === on) wrong.push([which]); }
    where.autoCards = await show('#autoCards'); await p.locator('.switch:has(#autoCards)').click(); await sleep(150); eq('Install new cards automatically: told to the server', srv.auto, [true]);
    where.beginnerTips = await show('#beginnerTips'); { const was = await p.locator('#beginnerTips').isChecked(); await p.locator('.switch:has(#beginnerTips)').click(); await go(p, '#/about'); await go(p, '#/settings'); eq('beginner tips: kept', await p.locator('#beginnerTips').isChecked(), !was); }
    where.sound = await show('[data-heart]'); { const c = p.locator('[data-heart]'), was = await c.isChecked(); await c.click(); await sleep(100); await go(p, '#/about'); await go(p, '#/settings'); eq('sound: kept', await p.locator('[data-heart]').isChecked(), !was); }
    where.forget = await show('#forget'); await p.click('#forget'); await p.locator('dialog[open]').getByRole('button', { name: 'Forget all' }).click(); await sleep(300);
    eq('remembered answers forgotten', [(await read(p, 'play.settings')).remembered, await p.locator('#remCount').innerText()], [{}, '0 remembered.']);
    for (const id of ['cuCheck', 'cuUndo', 'auCheck', 'joinLinksOn', 'bugReport', 'resetAll']) where[id] = await show('#' + id);
    eq('each saves what it says', wrong, []);
    if (await p.locator('.set-tabs').count()) {
      const by = {}; for (const [k, t] of Object.entries(where)) (by[t] ||= []).push(k);
      eq('where each is', by, { stops: ['stopsEnabled', 'stopWhenTargeted', 'stopWhenAttacked', 'stopOnMassEffects', 'stopBeforeMyTurn', 'stopOnEveryOpponentSpell', 'stopToPlay', 'endTurnInterrupts', 'steps'],
        playing: ['autoPay', 'commanderHome', 'oppPace', 'beginnerTips', 'forget'], display: ['highContrast', 'palette', 'animSpeed', 'cmdEntrance', 'cardSize', 'textSize', 'reducedMotion', 'sound'],
        data: ['onlineInsights', 'showSupportBanner', 'joinLinksOn', 'bugReport', 'resetAll'], updates: ['autoCards', 'cuCheck', 'cuUndo', 'auCheck'] });
    }
    await show('#resetAll'); await p.click('#resetAll'); await p.locator('dialog[open]').getByRole('button', { name: 'Reset', exact: true }).click(); await sleep(500);
    eq('reset: the defaults again, the same tab', [(await read(p, 'play.settings')).stops.oppPace, (await openTab(p)).split('/')[0]], [(await p.evaluate(() => import('/app/common/store.js').then(m => m.PLAY_DEFAULTS.stops.oppPace))), await p.locator('.set-tabs').count() ? 'data' : '']);
    await close();
  },
  async keys(b) {
    const { p, close } = await open(b); await p.locator('#tab-stops').focus(); const went = [];
    for (const k of ['ArrowRight', 'ArrowRight', 'End', 'ArrowRight', 'ArrowLeft', 'Home']) { await p.keyboard.press(k); went.push(await openTab(p) + ' ' + await p.evaluate(() => document.activeElement.dataset.tab)); }
    eq('arrows, End, Home; round at the ends; the focus goes along', went, ['playing', 'display', 'data', 'stops', 'data', 'stops'].map(x => `${x}/${x} ${x}`));
    eq('for a screen reader', await p.evaluate(() => [...document.querySelectorAll('.set-tabs [role="tab"]')].every(t => { const g = document.getElementById(t.getAttribute('aria-controls')); return g?.getAttribute('role') === 'tabpanel' && g.getAttribute('aria-labelledby') === t.id && t.tabIndex === (t.getAttribute('aria-selected') === 'true' ? 0 : -1); }) && document.querySelector('.set-tabs').getAttribute('role') === 'tablist'), true);
    await p.keyboard.press('Tab'); eq('Tab goes into the group', await p.evaluate(() => document.activeElement.closest('.set-group')?.dataset.group || document.activeElement.className), 'stops');
    await close();
  },
  async links(b) {
    const { p, close } = await open(b); eq('first time: Stops', await openTab(p), 'stops/stops');
    await tab(p, 'display'); await go(p, '#/home'); await go(p, '#/settings'); eq('the last tab, back from Home', await openTab(p), 'display/display');
    await p.reload(); await sleep(900); eq('and after a reload', await openTab(p), 'display/display');
    for (const [h, t] of [['updates', 'updates'], ['cards', 'updates'], ['sound', 'display'], ['stops', 'stops'], ['nonsense', 'stops'], ['"]x', 'stops'], ['insights', 'data']]) { await go(p, '#/home', 300); await go(p, '#/settings?show=' + encodeURIComponent(h), 700); eq(`show=${h}`, await openTab(p), `${t}/${t}`); }
    await tab(p, 'playing'); await go(p, '#/home', 300); await p.goBack(); await sleep(600); eq('Back: the tab last open, not the link\'s', await openTab(p), 'playing/playing');
    await go(p, '#/about'); await p.locator('a[href^="#/settings?show=updates"]').first().click(); await sleep(700); eq('About, the version line: Updates', await openTab(p), 'updates/updates');
    await go(p, '#/settings?owner=1'); await tab(p, 'data'); eq('owner=1: the two fields', await p.locator('#donateUrl:visible, #sponsorsUrl:visible').count(), 2);
    await p.fill('#donateUrl', 'https://ko-fi.com/test'); await p.locator('#donateUrl').blur(); eq('and they save', (await read(p, 'app.settings')).donateUrl, 'https://ko-fi.com/test');
    await go(p, '#/home', 300); await go(p, '#/settings?owner=0'); eq('owner=0: gone', await p.locator('#donateUrl').count(), 0); await close();
    const job = { kind: 'update', running: false, startedAt: 7, error: 'No connection' };
    for (const phone of [false, true]) {
      const x = await open(b, { srv: server({ job }), hash: '#/settings?show=cards', phone, w: phone ? 360 : 1366, h: phone ? 640 : 700 }); await sleep(600);
      eq(`${phone ? 'phone' : 'PC'}: a failed card update: the reason is on the screen`, await x.p.evaluate(() => { const r = document.querySelector('#cuResult .notice')?.getBoundingClientRect(); return !!r && r.height > 0 && r.top >= 0 && r.bottom <= innerHeight; }), true); await x.close();
    }
    const t = await open(b); await t.p.click('[data-tour-replay]'); await sleep(500); eq('the tour starts from here', await t.p.evaluate(() => document.documentElement.hasAttribute('data-tour')), true); await t.close();
  },
  /** Phones: no tabs, every section folds as before. */
  async phone(b) {
    for (const lite of [false, true]) {
      const { p, close } = await open(b, { phone: true, w: 360, h: 640 }); if (lite) { await p.goto(ORIGIN + '/app/?lite=1#/settings'); await sleep(1200); }
      const folds = p.locator('.settings [data-m-fold]:visible > h2');
      eq(`${lite ? 'light' : 'phone'}: the sections, no tabs`, [await folds.allInnerTexts(), await p.locator('.set-tabs').isVisible()], [['Stops', 'At the table', 'Tips and remembered answers', 'Display', 'Accessibility', 'Sound', ...(lite ? ['Data'] : ['Card updates', 'App updates', 'Data', 'Online deck insights', 'Support'])], false]);
      const bad = []; for (let i = 0; i < await folds.count(); i++) { const f = folds.nth(i); await f.click(); await sleep(120); if (await f.getAttribute('aria-expanded') !== 'true' || !await f.evaluate(h => h.nextElementSibling.offsetHeight > 0)) bad.push(i); }
      eq('each opens; nothing sideways', [bad, await p.evaluate(() => [...document.querySelectorAll('.main, .main *')].filter(e => { const r = e.getBoundingClientRect(); return r.width && r.right > innerWidth + 1 && !e.matches('option'); }).map(e => `${e.tagName}#${e.id}.${e.className} ${Math.round(e.getBoundingClientRect().right)}`))], [[], []]);
      await p.locator('.m-adv-btn').click(); await p.locator('[data-which="myStops"][data-step="DRAW"]').click(); eq('Advanced: a step is saved', (await read(p, 'play.settings')).stops.myStops.includes('DRAW'), true);
      await close();
    }
    const a = await open(b); await a.p.evaluate(() => document.documentElement.classList.add('android')); await go(a.p, '#/home', 300); await go(a.p, '#/settings');
    eq('a tablet with the phone app: no Updates tab', await a.p.locator('.set-tabs [role=tab]:visible').allInnerTexts(), ['Stops', 'Playing', 'Display & sound', 'Data & support']); await a.close();
  },
  /** The settings window at the table (S). */
  async table(b) {
    for (const [w, h, phone] of [[1366, 700, false], [1920, 1080, false], [360, 640, true]]) {
      const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone }); void ctx; const at = `table ${w}x${h}`;
      await p.setViewportSize({ width: w, height: h }); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=priority`); await p.waitForSelector('.tw-b-settings', { state: 'attached' }); await sleep(1200);
      const key = () => phone ? p.evaluate(() => document.querySelector('.tw-b-settings').click()) : p.keyboard.press('s');
      await key(); await sleep(400);
      const keys = ['autoEndTurn', 'autoOrderMine', 'autoOrderTriggers', 'autoPayPreview', 'autoPickSingle', 'commanderHome', 'endTurnInterrupts', 'landsApart', 'midCaptions', 'pauseOnReveals', 'stopBeforeMyTurn', 'stopOnEveryOpponentSpell', 'stopOnMassEffects', 'stopToPlay', 'stopWhenAttacked', 'stopWhenTargeted'];
      eq(`${at}: every setting once`, [await p.locator('.tw-settings [data-key]').evaluateAll(l => l.map(x => x.dataset.key).sort()), await p.locator('.tw-settings [data-step]').count(),
        await p.evaluate(() => ['.tw-pace', '.tw-paymode', '.tw-instant', '.tw-cfxsel', '.tw-oppview', '.tw-forget', '.tw-bugreport', '.tw-rtlist', '.sw-audio', '[data-vol="master"]', '[data-track]'].filter(s => document.querySelectorAll('.tw-settings ' + s).length !== 1))], [keys, 20, []]);
      const tabs = p.locator('.tw-settabs [role=tab]'); if (!await tabs.count()) { eq(`${at}: tabs`, 0, 4); await close(); continue; }
      const places = () => p.evaluate(() => [...document.querySelectorAll('.tw-settings, .tw-settings h3, .tw-settabs button')].map(e => { const r = e.getBoundingClientRect(); return [r.x, r.y, r.width, r.height].map(Math.round).join(' '); }));
      const was = await places(), moved = [], shown = [];
      for (const t of ['playing', 'display', 'help', 'stops']) { await p.evaluate(() => { for (const x of document.querySelectorAll('.tw-settings [data-tabp]')) x.scrollTop = 9999; }); await p.locator('#tw-tab-' + t).click(); await sleep(120); if (JSON.stringify(await places()) !== JSON.stringify(was)) moved.push(t); shown.push(await p.evaluate(() => [...document.querySelectorAll('.tw-settings [data-tabp]')].filter(x => x.offsetParent).map(x => `${x.dataset.tabp} ${x.scrollTop} ${x.scrollWidth > x.clientWidth}`).join())); }
      eq(`${at}: nothing moves, one group from its start`, [moved, shown], [[], ['playing 0 false', 'display 0 false', 'help 0 false', 'stops 0 false']]);
      const wrong = [];
      for (const k of keys) { const t = await p.locator(`.tw-settings [data-key="${k}"]`).evaluate(e => e.closest('[data-tabp]').dataset.tabp); await p.locator('#tw-tab-' + t).click(); const c = p.locator(`.tw-settings [data-key="${k}"]`), on = await c.isChecked(); await c.click(); await sleep(30); const s = await read(p, 'play.settings'); if ((k in s.stops ? s.stops[k] : s[k]) !== !on) wrong.push(k); }
      eq(`${at}: each is saved`, wrong, []);
      await p.locator('#tw-tab-stops').click(); const y = await p.evaluate(() => { const x = document.querySelector('#tw-set-stops'); x.scrollTop = 120; return Math.round(x.scrollTop); }); await p.locator('.tw-settings [data-step="UPKEEP"][data-which="myStops"]').evaluate(e => e.click()); await sleep(100);
      eq(`${at}: a step ticked: the list stays where it was`, [y > 0, await p.evaluate(() => Math.round(document.querySelector('#tw-set-stops').scrollTop))], [true, y]);
      if (!phone) {
        await p.locator('#tw-tab-stops').focus(); const n = await p.evaluate(() => window.__sock.sent.length); const went = []; for (const k of ['ArrowRight', 'End', 'ArrowRight']) { await p.keyboard.press(k); went.push(await p.evaluate(() => document.activeElement.dataset.tab + ' ' + [...document.querySelectorAll('.tw-settings [data-tabp]')].filter(x => x.offsetParent).map(x => x.dataset.tabp))); }
        eq(`${at}: arrow keys, and the game hears nothing`, [went, await p.evaluate(() => window.__sock.sent.length) - n], [['playing playing', 'help help', 'stops stops'], 0]);
        await p.locator('#tw-tab-display').click(); await sleep(50); await key(); await sleep(150); eq(`${at}: S closes it`, await p.locator('.tw-settings').isVisible(), false);
        await key(); await sleep(200); eq(`${at}: S again: the same tab`, await p.locator('#tw-set-display').isVisible(), true);
      } else { await p.locator('#tw-tab-help').click(); await p.locator('.tw-howto').click(); await sleep(300); eq(`${at}: Help: how to play opens`, [await p.locator('.tw-help').isVisible(), await p.locator('.tw-settings').isVisible()], [true, false]); }
      await close();
    }
  },
};
const b = await browser();
for (const [name, run] of Object.entries(cases)) if (!only.length || only.includes(name)) try { await run(b); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${String(e.message || e).slice(0, 500)}`); }
eq('no page error', b.errors, []);
await b.close();
console.log(`${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
