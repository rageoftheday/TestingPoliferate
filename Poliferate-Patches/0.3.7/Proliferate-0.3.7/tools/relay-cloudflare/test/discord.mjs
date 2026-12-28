// A small Discord on this computer for the tests: one channel's webhook, with its messages. Nothing leaves the PC. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { createServer } from 'node:http';

export async function discord(port = 0) {
  const d = { messages: new Map(), log: [], next: [], delay: 0, id: 1000n };
  const server = createServer((q, a) => {
    let text = '';
    q.on('data', t => { text += t; });
    q.on('end', async () => {
      const body = text ? JSON.parse(text) : null, id = (/\/messages\/(\d+)$/.exec(q.url) || [])[1];
      d.log.push({ at: Date.now(), what: q.method, url: q.url, id, body });
      const say = (status, j, head = {}) => { a.writeHead(status, { 'Content-Type': 'application/json', ...head }); a.end(j ? JSON.stringify(j) : undefined); };
      const odd = d.next.shift();                          // the next answer, if it is not the usual one: {status, json, head}
      if (odd?.delay || d.delay) await new Promise(r => setTimeout(r, odd?.delay || d.delay));
      if (odd?.status) return say(odd.status, odd.json, odd.head);
      if (!q.url.startsWith('/api/webhooks/1/secret-token')) return say(404, { code: 10015, message: 'Unknown Webhook' });
      if (q.method === 'POST') { const n = String(d.id++); d.messages.set(n, body); return say(200, { id: n, ...body }); }
      if (!d.messages.has(id)) return say(404, { code: 10008, message: 'Unknown Message' });
      if (q.method === 'PATCH') { d.messages.set(id, { ...d.messages.get(id), ...body }); return say(200, { id }); }
      d.messages.delete(id); say(204);
    });
  });
  const listen = p => new Promise(r => server.listen(p, '127.0.0.1', r));
  await listen(port);
  d.port = server.address().port;
  d.hook = `http://127.0.0.1:${d.port}/api/webhooks/1/secret-token`;
  /** Nobody answers (the connection is refused); and back. */
  d.down = () => new Promise(r => { server.close(r); server.closeAllConnections(); });
  d.up = () => listen(d.port);
  Object.defineProperty(d, 'texts', { get: () => [...d.messages.values()].map(m => m.embeds[0].description) });
  return d;
}
