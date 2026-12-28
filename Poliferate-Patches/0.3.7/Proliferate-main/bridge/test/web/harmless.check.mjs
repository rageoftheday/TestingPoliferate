// 0.3.6: a host's messages in a friend's page: nothing in them becomes HTML (common/packed.js harmless), and real messages stay as they are.
import fs from 'node:fs'; import path from 'node:path';
export default async ({ eq, page, root, here }) => {
  const { harmless } = await page('common/packed.js'), BAD = `9"'><img src=x onerror="fetch('/api/x')">`;
  eq('there is one', typeof harmless, 'function'); if (!harmless) return;
  const all = JSON.stringify(harmless({ type: 'decision', state: { players: [{ name: BAD, life: BAD, battlefield: [{ id: 1, damage: BAD, loyalty: BAD, counters: { [BAD]: BAD } }] }] }, log: [BAD, [BAD]], x: '" onmouseover = "a()', n: 3, z: null, b: true }));
  eq('no tag, no handler: in texts, numbers, names of fields, lists', [/</.test(all), /\bon\w+\s*=/i.test(all), JSON.parse(all).n, JSON.parse(all).z, JSON.parse(all).b], [false, false, 3, null, true]);
  eq('words stay', harmless({ a: 'Turn: 5 = five on the way > 3', c: 'I <3 this' }), { a: 'Turn: 5 = five on the way > 3', c: 'I \u20393 this' });
  // real messages: every recorded table and the packed ones, unchanged
  const dir = path.join(root, 'bridge/web/app/table/fixtures'), changed = []; let n = 0;
  for (const f of fs.readdirSync(dir).filter(f => f.endsWith('.json'))) { const t = JSON.stringify(JSON.parse(fs.readFileSync(path.join(dir, f), 'utf8'))); n++; if (JSON.stringify(harmless(JSON.parse(t))) !== t) changed.push(f); }
  for (const m of JSON.parse(fs.readFileSync(path.join(here, 'packed.json'), 'utf8')).messages) { let j; try { j = JSON.parse(m); } catch { continue; } n++; const t = JSON.stringify(j); if (JSON.stringify(harmless(j)) !== t) changed.push(m.slice(0, 60)); }
  eq('real messages are unchanged', [n > 200, changed], [true, []]);
  // and both places that read a host's messages use it
  const src = f => fs.readFileSync(path.join(root, 'bridge/web/app', f), 'utf8');
  eq('the room and the table read them so', [/harmless\(JSON\.parse\(text\)\)/.test(src('common/lobby.js')), /if \(isRemote\) harmless\(m\)/.test(src('table/table.js'))], [true, true]);
};
