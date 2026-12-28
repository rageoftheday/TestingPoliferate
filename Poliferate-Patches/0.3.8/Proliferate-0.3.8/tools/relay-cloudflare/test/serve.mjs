// The relay on this computer, as Cloudflare runs it (Miniflare: the same workerd program), for the tests.
//   node test/serve.mjs --port 7874 [--state <folder>] [--room-mb 1] [--rooms-per-ip 2] [--trust-proxy true] ...   (the options of Relay.java)
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { existsSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { Miniflare, convertV4MiniflareOptions } from 'miniflare';

const root = dirname(dirname(fileURLToPath(import.meta.url)));

// for our own tests: which object answers (a new one after sleep), and a way to throw it out as Cloudflare does when it moves an object
const PROBE = `import front from './worker.js'; import { Relay as Real } from './relay.js';
export class Relay extends Real {
  born = crypto.randomUUID();
  puts = 0;
  constructor(ctx, env) { super(ctx, env); const kv = this.kv, count = f => (...a) => { this.puts++; return f.apply(kv, a); }; this.kv = this.counts.kv = this.seeking.kv = { get: k => kv.get(k), list: o => kv.list(o), put: count(kv.put), delete: count(kv.delete) }; }
  fetch(q) {
    const p = new URL(q.url).pathname;
    if (p === '/test/state') return Response.json({ born: this.born, puts: this.puts, conns: this.conns.size, people: this.people.by.size, leaving: this.leaving.size, behind: this.behind, rooms: [...this.rooms.values()].map(r => ({ code: r.code, host: !!r.host, guests: [...r.guests.keys()], bytes: r.bytes })) });
    if (p === '/test/full') { this.full = !this.full; return new Response('ok'); }   // as when the free plan's requests of the day are used up
    if (this.full) throw new Error('Exceeded allowed volume of requests in Durable Objects free tier.');
    if (p === '/test/storage') return Response.json([...this.ctx.storage.kv.list()]);
    if (p === '/test/put') { this.ctx.storage.kv.put(...JSON.parse(decodeURIComponent(new URL(q.url).search.slice(1)))); return new Response('ok'); }
    if (p === '/test/broken') { this.counts.kv = null; this.counts.plus = null; return new Response('ok'); }   // whatever goes wrong while counting
    if (p === '/test/alarm') return this.alarm().then(() => new Response('ok'));
    if (p === '/test/age') {   // as if this room's host had been gone (or silent) for so many ms more
      const u = new URL(q.url).searchParams, r = this.rooms.get(u.get('code')), ms = Number(u.get('ms'));
      if (r.host) { const c = r.host, at = c.seen - ms; this.ctx.getWebSocketAutoResponseTimestamp = () => new Date(at); c.seen = at; } else { r.gone -= ms; if (r.since) r.since -= ms; this.store(r); }
      return new Response('ok');
    }
    if (p === '/test/abort') this.ctx.abort('moved');
    return super.fetch(q);
  }
}
export default { fetch: (q, env) => new URL(q.url).pathname.startsWith('/test/') ? env.RELAY.getByName('relay').fetch(q) : front.fetch(q, env) };`;

export function start({ port, state, roomMb, ipMbDay, roomsPerIp, header, probe, talk, talkRest, more }) {
  const pages = existsSync(join(root, 'public'));
  return new Miniflare(convertV4MiniflareOptions({
    host: '127.0.0.1', port, telemetry: { enabled: false },
    modules: [...(probe ? [{ type: 'ESModule', path: join(root, 'src', 'probe.js'), contents: PROBE }] : []), ...['worker.js', 'relay.js', 'address.js', 'friends.js', 'names.js', 'seek.js', 'count.js'].map(f => ({ type: 'ESModule', path: join(root, 'src', f) }))], modulesRoot: join(root, 'src'),
    compatibilityDate: '2026-12-01',
    durableObjects: { RELAY: { className: 'Relay', useSQLite: true } },
    ...(state ? { resourcePersistencePath: state } : {}),   // ("durableObjectsPersist" is silently ignored by this Miniflare: a relay started again had forgotten everything)
    ...(pages ? { assets: { directory: join(root, 'public'), binding: 'ASSETS', routerConfig: { has_user_worker: true }, assetConfig: { html_handling: 'none', not_found_handling: 'none' } } } : {}),
    bindings: { ROOM_MB: roomMb || '3072', IP_MB_DAY: ipMbDay || '6144', ROOMS_PER_IP: roomsPerIp || '3', CLIENT_IP_HEADER: header || '', TALK_LINKS: talk || '', TALK_REST_MS: talkRest || '', COUNT_DAYS: process.env.COUNT_DAYS || '', HOST_SWITCH: 'on', ...more },
  }));
}

/** Up, and reachable: on a busy Windows PC a new port sometimes answers nobody for the first seconds. */
export async function ready(mf, port) {
  await mf.ready;
  for (let good = 0, i = 0; good < 5 && i < 60; i++) {
    const ok = await fetch('http://127.0.0.1:' + port + '/health', { signal: AbortSignal.timeout(1000) }).then(r => r.ok, () => false);
    good = ok ? good + 1 : 0;
    if (!ok) await new Promise(r => setTimeout(r, 250));
  }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const o = {};
  for (let i = 2; i + 1 < process.argv.length; i += 2) o[process.argv[i].replace(/^--/, '')] = process.argv[i + 1];
  const mf = start({ port: Number(o.port || 7874), state: o.state, roomMb: o['room-mb'], ipMbDay: o['ip-mb-day'], roomsPerIp: o['rooms-per-ip'], header: o['trust-proxy'] === 'true' ? 'X-Forwarded-For' : '', probe: o.probe === 'true', talk: o.talk,
    more: { ...(o['host-switch'] ? { HOST_SWITCH: o['host-switch'] } : {}), ...(o['heir-wait'] ? { HEIR_WAIT_MS: o['heir-wait'] } : {}), ...(o.discord ? { DISCORD_TABLES_WEBHOOK: o.discord } : {}), ...(o['seek-minute'] ? { SEEK_MINUTE_MS: o['seek-minute'] } : {}), ...(o['seek-rest'] ? { SEEK_REST_MS: o['seek-rest'] } : {}), ...(o['seek-away'] ? { SEEK_AWAY_MS: o['seek-away'] } : {}) } });
  await ready(mf, Number(o.port || 7874));
  console.log('Proliferate relay (Cloudflare version) on 127.0.0.1:' + (o.port || 7874));
}
