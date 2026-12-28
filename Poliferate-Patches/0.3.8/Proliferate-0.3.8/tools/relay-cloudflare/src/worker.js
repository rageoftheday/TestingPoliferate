// Proliferate relay for Cloudflare Workers. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
//
// "Play with friends" (docs/MULTIPLAYER.md): the same relay as tools/relay/Relay.java, on Cloudflare. This file is the front door:
// it sorts out what is no relay traffic, and hands the WebSockets to the one Durable Object that holds all rooms (relay.js).
//
//   GET /host        WebSocket of a host          GET /health   "ok"
//   GET /g/<CODE>    WebSocket of a friend        GET /<CODE>   the join page for a friend's browser (a static file, see scripts/)
//   GET /friends     WebSocket of an app: friends and open tables (friends.js); without a WebSocket 400 (an older relay: 404)
//   GET /talk/<CODE>  "Talk on Discord": on to the voice room this table has (TALK_LINKS: one Discord invite for each voice room)
//   GET /t/<LINK>    the link of a message on Discord (seek.js): a static page; /t/<LINK>/info what it shows, /t/<LINK>/talk its voice room
//   GET /numbers     the totals of each day (count.js), for whoever has NUMBERS_KEY; for anybody else, and without that secret, a page that isn't there
import { address } from './address.js';
export { Relay } from './relay.js';

const text = (status, t) => new Response(t + '\n', { status, headers: { 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'no-store' } });

/** A plain page for a person (the button opens a new tab). */
const page = (status, head, t) => new Response(`<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>${head}</title>
<body style="margin:0;min-height:100vh;display:grid;place-content:center;padding:24px;background:#0b1020;color:#e8ecf6;font:18px/1.5 system-ui,sans-serif;text-align:center"><h1 style="font-size:26px;margin:0 0 8px">${head}</h1><p style="margin:0">${t}</p></body></html>`,
  { status, headers: { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store, no-transform', 'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'" } });

/** The rooms don't answer: the free plan's requests of the day are used up (until 00:00 UTC), or Cloudflare has a fault. */
const BUSY = 'The online rooms are too busy right now';

export default {
  async fetch(request, env) {
    try { return await answer(request, env); } catch {
      const asks = (request.headers.get('Upgrade') || '').toLowerCase() === 'websocket' || /^\/(health|t\/\w+\/info)$/.test(new URL(request.url).pathname);
      const r = asks ? text(503, BUSY) : page(503, BUSY, 'Try again later. Games on your home network and against the AI go on as always.');
      r.headers.set('Access-Control-Allow-Origin', '*');
      return r;
    }
  },
};

/** "Authorization: Bearer <NUMBERS_KEY>"? Never without the secret, nor with a short one. */
async function mayRead(request, env) {
  const key = String(env.NUMBERS_KEY || '').trim();
  if (key.length < 32) return false;
  const [a, b] = await Promise.all([request.headers.get('Authorization') || '', 'Bearer ' + key].map(t => crypto.subtle.digest('SHA-256', new TextEncoder().encode(t))));
  return crypto.subtle.timingSafeEqual(a, b);
}

async function answer(request, env) {
  if (request.method !== 'GET') return text(405, 'method not allowed');
  const path = new URL(request.url).pathname;
  if (path === '/health') {   // ?rooms: do the rooms themselves answer? (lobby.js whyNoRoom; any page may read it)
    if (new URL(request.url).searchParams.has('rooms')) await env.RELAY.getByName('relay', { locationHint: env.LOCATION || undefined }).fetch(new Request(new URL('/health', request.url)));
    const r = text(200, 'ok');
    r.headers.set('Access-Control-Allow-Origin', '*');
    return r;
  }
  if (path === '/numbers' && await mayRead(request, env)) return env.RELAY.getByName('relay', { locationHint: env.LOCATION || undefined }).fetch(new Request(new URL('/numbers', request.url)));
  if (path === '/') return page(200, 'Proliferate: play with friends', 'To join a game, open the whole link your host sent you. It ends in six letters, like /K7QP4M.');
  if (path === '/host' || path === '/friends' || /^\/g\/[A-Za-z0-9]{6}$/.test(path)) {
    if ((request.headers.get('Upgrade') || '').toLowerCase() !== 'websocket') return text(400, 'WebSocket only');   // (refused here: costs no Durable Object request)
    const to = new Request(request);
    to.headers.set('x-relay-ip', address(request.headers, env.CLIENT_IP_HEADER));   // (always written here: a client can't choose it)
    return env.RELAY.getByName('relay', { locationHint: env.LOCATION || undefined }).fetch(to);
  }
  const table = /^\/t\/[A-Za-z0-9]{16}(\/info|\/talk)?\/?$/.exec(path);
  if (table && !table[1]) return env.ASSETS.fetch(new Request(new URL('/app/seek.html', request.url)));
  if (table && table[1] === '/info') {
    const to = new Request(request);
    to.headers.set('x-relay-ip', address(request.headers, env.CLIENT_IP_HEADER));
    return env.RELAY.getByName('relay', { locationHint: env.LOCATION || undefined }).fetch(to);
  }
  if (table || /^\/talk\/[A-Za-z0-9]{6}$/.test(path)) {
    const links = (env.TALK_LINKS || '').split(',').map(s => s.trim()).filter(s => /^[A-Za-z0-9-]{2,40}$/.test(s));
    if (!links.length) return page(503, 'No voice rooms yet', 'The voice rooms on Discord are not open yet. Your game goes on as before.');
    const to = new Request(request);
    to.headers.set('x-relay-ip', address(request.headers, env.CLIENT_IP_HEADER));
    to.headers.set('x-relay-tables', String(links.length));
    const r = await env.RELAY.getByName('relay', { locationHint: env.LOCATION || undefined }).fetch(to);
    if (r.status === 404 && table) return page(404, 'This table is not looking for players any more', 'Look in the channel on Discord for another one.');
    if (r.status === 404) return page(404, 'This game room is closed', 'Ask your host for a new link.');
    if (r.status === 503) return page(503, 'Every voice room is taken', 'Try again in a few minutes, or start a call of your own. Your game goes on as before.');
    if (!r.ok) return page(r.status, 'Too many tries', 'Wait a few minutes, then press the button again.');
    return new Response(null, { status: 302, headers: { Location: 'https://discord.gg/' + links[Number(await r.text()) - 1], 'Cache-Control': 'no-store', 'Referrer-Policy': 'no-referrer' } });
  }
  if (/^\/[A-Za-z0-9]{6}\/?$/.test(path)) return env.ASSETS.fetch(new Request(new URL('/app/join.html', request.url)));
  if (/^\/[^/]{1,40}\/?$/.test(path)) return page(404, 'This link is not complete', 'A game link ends in six letters or numbers, like /K7QP4M. Copy the whole link your host sent you, or ask for it again.');
  return text(404, 'not found');
}
