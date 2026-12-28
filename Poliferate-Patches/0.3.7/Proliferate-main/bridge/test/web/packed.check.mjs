// packed messages from the host over the relay (common/packed.js), read with the page's own code; packed.json: FriendPackTests.main wrote it
import fs from 'node:fs'; import path from 'node:path'; import zlib from 'node:zlib';
export default async ({ eq, page, here }) => {
  let m = {}; try { m = await page('common/packed.js'); } catch { /* an older page */ }
  const { createUnpacker, readPacked, apply, canUnpack, MAX } = m, x = JSON.parse(fs.readFileSync(path.join(here, 'packed.json'), 'utf8'));
  const raw = b64 => { const b = Buffer.from(b64, 'base64'); return b.buffer.slice(b.byteOffset, b.byteOffset + b.length); };
  const settle = async f => { for (let i = 0; i < 400 && !f(); i++) await new Promise(r => setTimeout(r, 5)); };
  eq('this Node can unpack', canUnpack(), true);
  { const got = []; let bad = 0; const u = createUnpacker(t => got.push(t), () => bad++);
    for (const f of x.frames) u.push(raw(f));
    let after = -1; u.after(() => { after = got.length; });
    await settle(() => after >= 0);
    eq('every message as the host wrote it, in order', [got.length, got.every((t, i) => t === x.messages[i]), bad], [x.messages.length, true, 0]);
    eq('"after" waits for the last of them', after, x.messages.length);
    u.push(raw(x.three)); await settle(() => got.length > x.messages.length);
    eq('three million zeros', [got.at(-1).length, raw(x.three).byteLength < 5000], [3e6, true]); }
  // one that lies about its size, or isn't one of ours
  const one = (text, say) => { const d = zlib.deflateRawSync(Buffer.from(text), { finishFlush: zlib.constants.Z_SYNC_FLUSH }), b = Buffer.alloc(4 + d.length); b.writeUInt32BE(say ?? Buffer.byteLength(text), 0); d.copy(b, 4); return b.buffer.slice(b.byteOffset, b.byteOffset + b.length); };
  const read = async (...frames) => { const got = []; let bad = 0; const u = createUnpacker(t => got.push(t), () => bad++); for (const f of frames) u.push(f); await settle(() => bad || got.length === frames.length); return [got, bad]; };
  eq('small ones are fine', await read(one('={"type":"x"}')), [['{"type":"x"}'], 0]);
  eq('more comes out than it said: dropped, once', await read(one('=' + '0'.repeat(5e6), 100), one('=x')), [[], 1]);
  eq('too big from the start', await read(one('=x', MAX + 1)), [[], 1]);
  eq('not packed at all', await read(new Uint8Array([0, 0, 0, 9, 1, 2, 3, 4, 5]).buffer), [[], 1]);
  eq('empty', await read(new ArrayBuffer(2)), [[], 1]);
  const throws = (...a) => { try { apply(...a); return false; } catch { return true; } };
  eq('changes: put together, or refused', [apply('abcdefgh', '~2,1,3;XY1;Z'), apply('', '~0;'), throws('abc', '~0,0,9;0;'), throws('abc', '~5;ab'), throws('abc', '~1;ab'), throws('abc', '?x'), throws('abc', '~-1,0,1;0;'), throws('a'.repeat(1e6), '~' + '0,0,1000000;'.repeat(20) + '0;')], ['XYbcdZ', '', true, true, true, true, true, true]);
  { // a line: a close that comes while the last messages are still being unpacked is heard after them; text passes as it is
    const log = [], ws = {}; readPacked(ws, { onText: t => log.push(t.slice(0, 20)), onClose: e => log.push(e.code), onBad: () => log.push('bad') });
    ws.onmessage({ data: 'text' }); ws.onmessage({ data: one('={"type":"ended"}') }); ws.onclose({ code: 4001 }); await settle(() => log.length > 2);
    eq('close comes last', [ws.binaryType, log], ['arraybuffer', ['text', '{"type":"ended"}', 4001]]);
    const plain = {}, l2 = []; readPacked(plain, { onText: t => l2.push(t), onClose: e => l2.push(e.code) }); plain.onmessage({ data: 'a' }); plain.onclose({ code: 1 }); eq('an older host: plain text, at once', l2, ['a', 1]); }
};
