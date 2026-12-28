// Many rooms at once with the traffic of real games: delays, lost and swapped messages, memory. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node test/load.mjs --rooms 4 --friends 4 --seconds 60 [--relay cloudflare|java] [--stalled 0] [--speed 1] [--record <folder with *.gz>] [--file <another Relay.java>]
// A recording is one friend's table: lines "<ms>\t<|>\t<message>" ("<" = from the host). Without one the measured mix is made up: per friend 3.6
// messages a second from the host, a third of them whole tables of 14-29 KB (52 KB at most), and 0.2 a second back.
import { execFile, spawn } from 'node:child_process';
import { readFileSync, readdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';
import { constants, gunzipSync } from 'node:zlib';
import { host, open, sleep } from './client.mjs';
import { ready, start } from './serve.mjs';

const o = { rooms: 4, friends: 4, seconds: 60, relay: 'cloudflare', stalled: 0, speed: 1, port: 27950 };
for (let i = 2; i + 1 < process.argv.length; i += 2) o[process.argv[i].slice(2)] = process.argv[i + 1];
for (const k of ['rooms', 'friends', 'seconds', 'stalled', 'speed', 'port']) o[k] = Number(o[k]);
const here = dirname(fileURLToPath(import.meta.url)), base = 'ws://127.0.0.1:' + o.port;

function madeUp() {
  const out = [];
  for (let t = 0; t < 300_000; t += -Math.log(Math.random()) * 1000 / 3.8) {
    const up = Math.random() < 0.05, size = up ? 350 : Math.random() < 0.34 ? 14_000 + Math.random() ** 3 * 38_000 : 300;
    out.push({ t, up, text: 'x'.repeat(size) });
  }
  return out;
}
function recorded(file) {
  const rows = gunzipSync(readFileSync(file), { finishFlush: constants.Z_SYNC_FLUSH }).toString().split('\n').map(l => l.split('\t')).filter(a => a.length > 2 && /^\d+$/.test(a[0]));
  return rows.map(a => ({ t: a[0] - rows[0][0], up: a[1] === '>', text: a.slice(2).join('\t') }));
}
const tapes = o.record ? readdirSync(o.record).filter(f => f.endsWith('.gz') && !f.includes('host')).map(f => recorded(join(o.record, f))).filter(t => t.length > 200) : Array.from({ length: 8 }, madeUp);

let stop, pid;
if (o.relay === 'java') {
  const p = spawn('java', ['-Xmx128m', '-Xss512k', '-XX:+UseSerialGC', o.file || join(here, '../../relay/Relay.java'), '--port', o.port, '--bind', '127.0.0.1', '--trust-proxy', 'true'], { stdio: 'ignore' });
  stop = () => p.kill(); pid = p.pid; await sleep(4000);
} else {
  const mf = start({ port: o.port, header: 'X-Forwarded-For', probe: true });
  await ready(mf, o.port); stop = () => mf.dispose();
}
const memory = async () => { try { return (await promisify(execFile)('powershell.exe', ['-NoProfile', '-Command', pid ? `(Get-Process -Id ${pid}).WorkingSet64/1MB` : `(Get-CimInstance Win32_Process -Filter "Name='workerd.exe' and ParentProcessId=${process.pid}" | % { (Get-Process -Id $_.ProcessId).WorkingSet64 } | Measure-Object -Sum).Sum/1MB`])).stdout.trim().replace(',', '.') | 0; } catch { return -1; } };

const down = { sent: 0, got: 0, bytes: 0, swapped: 0, ms: [] }, up = { sent: 0, got: 0, bytes: 0, swapped: 0, ms: [] };
const now = () => performance.now();
function arrived(s, seen, text) {
  const m = /^@(\d+)@([\d.]+)@/.exec(text.toString('latin1', 0, 60));
  if (!m) return;
  s.got++; s.bytes += text.length; s.ms.push(now() - m[2]);
  if (Number(m[1]) !== seen.n + 1) s.swapped++;
  seen.n = Number(m[1]);
}
const rooms = [];
for (let i = 0; i < o.rooms; i++) {
  const code = 'L' + String(i).padStart(5, '0'), r = { h: await host(base, code, '10.8.' + (i >> 8) + '.' + (i & 255)), gs: [] };
  for (let f = 0; f < o.friends; f++) {
    const g = await open(base, '/g/' + code, '10.9.' + i + '.' + f), id = (await r.h.next()).slice(1);
    const seen = { n: 0 };
    g.onmessage = d => arrived(down, seen, d);
    r.gs.push({ g, id, upSeen: { n: 0 }, nDown: 0, nUp: 0 });
  }
  r.h.onmessage = d => { const c = d.indexOf(58), g = r.gs.find(x => x.id === d.toString('latin1', 1, c)); if (g) arrived(up, g.upSeen, d.subarray(c + 1)); };
  rooms.push(r);
}
const before = await memory(), stuck = new Set();
for (let i = 0; i < o.stalled; i++) { const g = rooms[i % o.rooms].gs[i / o.rooms | 0]; g.g.stall(); stuck.add(g); }
// every friend plays its own tape from somewhere in the middle
const jobs = rooms.flatMap(r => r.gs.map(g => {
  const tape = tapes[Math.random() * tapes.length | 0], long = tape[tape.length - 1].t, from = Math.random() * Math.max(0, long - o.seconds * 1000 * o.speed);
  return { r, g, tape, from, i: tape.findIndex(e => e.t >= from) };
}));
const t0 = now(), end = t0 + o.seconds * 1000;
let top = before, late = 0;
const sample = setInterval(async () => { top = Math.max(top, await memory()); }, 15_000);
while (now() < end) {
  const at = (now() - t0) * o.speed;
  late = Math.max(late, now() - (globalThis.last || now())); globalThis.last = now();
  for (const j of jobs) for (; j.i < j.tape.length && j.tape[j.i].t - j.from <= at; j.i++) {
    const e = j.tape[j.i];
    if (e.up) { if (!stuck.has(j.g)) { up.sent++; j.g.g.send(`@${++j.g.nUp}@${now()}@${e.text}`); } } else { if (!stuck.has(j.g)) down.sent++; j.r.h.send(`M${j.g.id}:@${++j.g.nDown}@${now()}@${e.text}`); }
  }
  await sleep(5);
}
clearInterval(sample);
await sleep(2000);
const sum = s => { s.ms.sort((a, b) => a - b); const q = p => +(s.ms[Math.min(s.ms.length - 1, s.ms.length * p | 0)] || 0).toFixed(1); return { sent: s.sent, lost: s.sent - s.got, swapped: s.swapped, perSecond: +(s.sent / o.seconds).toFixed(1), MB: +(s.bytes / 1e6).toFixed(1), ms: { middle: q(0.5), p95: q(0.95), p99: q(0.99), worst: q(1) } }; };
console.log(JSON.stringify({ relay: o.relay, rooms: o.rooms, people: o.rooms * (o.friends + 1), seconds: o.seconds, stalled: o.stalled, speed: o.speed, hostToFriends: sum(down), friendsToHost: sum(up),
  hostsLost: rooms.filter(r => r.h.code).length, friendsLost: rooms.flatMap(r => r.gs).filter(g => g.g.code && !stuck.has(g)).length, slowOnesCut: o.relay === 'java' ? undefined : o.stalled - (await (await fetch('http://127.0.0.1:' + o.port + '/test/state')).json()).rooms.flatMap(r => r.guests).length + o.rooms * o.friends - o.stalled,
  relayMemoryMB: { before, top }, scriptLateMs: Math.round(late) }));
await stop();
process.exit();
