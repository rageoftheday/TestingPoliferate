// Proliferate: play with friends over the relay: the host's messages come packed (FriendPack.java says how). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// A page that can't unpack (an old browser) doesn't offer it ("pack" in hello / join) and gets plain text, as from an older host.

/** Bigger than this is never unpacked: a small packed message must not fill the memory. */
export const MAX = 8 << 20, BIG = 2000;
const STEP = 4096;   // packed bytes given to the browser at once: at most a thousand times that comes out before it is counted

export function canUnpack() {
  try { return !!new DecompressionStream('deflate-raw'); } catch { return false; }
}

/** One message out of what changed since the last big one. */
export function apply(last, step) {
  if (step[0] === '=') return step.slice(1);
  if (step[0] !== '~') throw new Error('not packed like this');
  let at = 1, out = '';
  for (;;) {
    const end = step.indexOf(';', at);
    if (end < 0 || end - at > 40) throw new Error('broken');
    const n = step.slice(at, end).split(',').map(Number), text = end + 1;
    if (n.some(x => !Number.isInteger(x) || x < 0) || (n.length !== 1 && n.length !== 3) || text + n[0] > step.length) throw new Error('broken');
    out += step.slice(text, text + n[0]);
    if (n.length === 1) { if (text + n[0] !== step.length) throw new Error('broken'); return out; }
    if (n[1] + n[2] > last.length || out.length + n[2] > MAX) throw new Error('too big');
    out += last.slice(n[1], n[1] + n[2]);
    at = text + n[0];
  }
}

/** One per connection. onText(text) for every message, in order; onBad() once, when one can't be read: drop the line and connect again. */
export function createUnpacker(onText, onBad) {
  const stream = new DecompressionStream('deflate-raw'), writer = stream.writable.getWriter(), reader = stream.readable.getReader();
  const due = [];          // the lengths of the messages under way
  let have = [], size = 0, last = '', bad = false, idle = null, feed = Promise.resolve();
  const fail = () => { if (bad) return; bad = true; due.length = 0; have = []; reader.cancel().catch(() => {}); writer.abort().catch(() => {}); onBad(); done(); };
  const done = () => { if (!due.length && idle) { const f = idle; idle = null; f(); } };
  const promised = () => due.reduce((a, b) => a + b, 0);
  function take(n) {
    const b = new Uint8Array(n);
    let at = 0;
    while (at < n) {
      const c = have[0], k = Math.min(c.length, n - at);
      b.set(c.subarray(0, k), at); at += k;
      if (k === c.length) have.shift(); else have[0] = c.subarray(k);
    }
    size -= n;
    return new TextDecoder().decode(b);
  }
  (async () => {
    while (!bad) {
      const { value, done: end } = await reader.read();
      if (bad) return;
      if (end) return fail();
      have.push(value); size += value.length;
      if (size > promised()) return fail();
      while (due.length && size >= due[0]) {
        const text = apply(last, take(due[0]));
        if (text.length > BIG) last = text;
        due.shift();
        try { onText(text); } catch (e) { queueMicrotask(() => { throw e; }); }   // (the page's own mistake: said in the console, the next message comes)
        if (bad) return;
      }
      done();
    }
  })().catch(fail);
  return {
    push(buffer) {
      if (bad) return;
      const n = buffer.byteLength > 4 ? new DataView(buffer).getUint32(0) : 0;
      if (!n || n > MAX) return fail();
      due.push(n);
      feed = feed.then(async () => { for (let i = 4; i < buffer.byteLength && !bad; i += STEP) { await writer.ready; await writer.write(new Uint8Array(buffer, i, Math.min(STEP, buffer.byteLength - i))); } }).catch(fail);
    },
    /** Runs f when everything that came before is through (at once, if nothing is under way). */
    after(f) { if (!due.length || bad) f(); else idle = f; },
    end() { bad = true; reader.cancel().catch(() => {}); writer.abort().catch(() => {}); },
  };
}

/** Reads a connection, packed or not: onText for every message in order, onClose after the last of them. Set before anything comes. */
export function readPacked(ws, { onText, onClose, onBad }) {
  let un = null;
  ws.binaryType = 'arraybuffer';
  ws.onmessage = e => {
    if (typeof e.data === 'string') { onText(e.data); return; }
    if (!un) try { un = createUnpacker(onText, onBad); } catch { onBad(); return; }
    un.push(e.data);
  };
  ws.onclose = ev => { if (un) un.after(() => { un.end(); onClose(ev); }); else onClose(ev); };
}

/**
 * 0.3.6: what a host sends comes from somebody else's PC (at an open table: a stranger's), and this page may ask this PC's own app for anything.
 * So nothing in it can become HTML: "<" is shown as "‹", and no text can add an "on...=" to a tag. Cards, names and the log have neither.
 * Every text and every key, also where a number belongs (a "damage" that is a piece of HTML). In place; returns it.
 */
export function harmless(v) {
  if (typeof v === 'string') return /<|\bon\w+\s*=/i.test(v) ? v.replace(/</g, '\u2039').replace(/(\bon\w+\s*)=/gi, '$1\u207c') : v;
  if (Array.isArray(v)) { for (let i = 0; i < v.length; i++) if (typeof v[i] === 'string' || v[i] && typeof v[i] === 'object') v[i] = harmless(v[i]); return v; }
  if (v && typeof v === 'object') for (const k of Object.keys(v)) {
    const x = v[k], y = typeof x === 'string' || x && typeof x === 'object' ? harmless(x) : x, n = harmless(k);
    if (n !== k) delete v[k];
    if (n !== k || y !== x) v[n] = y;
  }
  return v;
}
