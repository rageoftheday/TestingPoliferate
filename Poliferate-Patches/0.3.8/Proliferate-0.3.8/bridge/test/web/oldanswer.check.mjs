// A tab brought back by the browser after a restart is answered from the browser's disk (Firefox): the answer of a test long gone must not
// be shown (Thor, fb-0415: "2 of 100 games, 5:21 elapsed" even after a PC restart). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import fs from 'node:fs'; import path from 'node:path';
export default async ({ eq, root }) => {
  const src = fs.readFileSync(path.join(root, 'bridge/web/app/common/api.js'), 'utf8').replace(/\r/g, '').replace(/^export /gm, '');
  const now = { status: 'idle', done: 0, total: 0 }, asked = [];
  // what the last version left on the disk; this browser looks there first, whatever the page says about its cache
  const disk = { '/api/status': { status: 'running', done: 2, total: 100, ms: 321000 }, '/api/tournament/status': { status: 'running' }, '/api/game/status': { running: true } };
  const fetch = async (u, o = {}) => { asked.push([u, o.cache, o.method]); const j = !o.method && disk[u] || now; return { ok: true, status: 200, headers: { get: () => 'application/json' }, json: async () => j }; };
  const { api, get } = new Function('fetch', 'location', 'localStorage', `${src}\nreturn { api, get };`)(fetch, { search: '' }, {});
  eq('the test of before the restart is not shown', (await api.status()).status, 'idle');
  eq('nor a game or a tournament', [(await api.gameStatus()).running, (await get('/api/tournament/status')).status], [undefined, 'idle']);
  await api.status(5); await api.cancelRun(5); await api.decks();
  const urls = asked.map(a => a[0]);
  eq('every look at a status has an address of its own', new Set(urls).size, urls.length);
  eq('nothing is read from or kept in the browser', asked.every(a => a[1] === 'no-store'), true);
  eq('other addresses stay as they are', urls.slice(-2), ['/api/run/cancel', '/api/decks']);
};
