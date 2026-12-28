// Proliferate: writes bridge/web/app/common/faceart.js, the addresses of the pictures that stand for the Deck Builder's kinds, types and groups. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   curl -H "X-Proliferate: 1" http://127.0.0.1:<port>/api/builder/options > options.json      (a running app whose Deck Builder is ready: it names the types' faces)
//   node tools/face-art.mjs options.json
// Only addresses on cards.scryfall.io, no picture files. Asks Scryfall's /cards/collection about five times, 75 names each, under two a second:
// the same question the page asks, so the same art. A face that isn't in the list is looked up by the page as before; run this again when faces change.
import fs from 'node:fs'; import path from 'node:path'; import { fileURLToPath } from 'node:url';
const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..'), app = path.join(root, 'bridge/web/app');
const o = JSON.parse(fs.readFileSync(process.argv[2], 'utf8')), src = fs.readFileSync(path.join(app, 'views/builder.js'), 'utf8');
const FACE = new Function('return ' + /const FACE = (\{[\s\S]*?\});/.exec(src)[1])();
const names = [...new Set([...Object.values(FACE), ...o.typeGroups.map(g => g.face), ...o.types.map(t => t.face)].filter(Boolean))].sort();
const out = {}, HOST = 'https://cards.scryfall.io/art_crop/front/';
for (let i = 0; i < names.length; i += 75) {
  if (i) await new Promise(r => setTimeout(r, 700));
  const part = names.slice(i, i + 75);
  const r = await fetch('https://api.scryfall.com/cards/collection', { method: 'POST', headers: { Accept: 'application/json', 'Content-Type': 'application/json', 'User-Agent': 'face-art-list/1.0' }, body: JSON.stringify({ identifiers: part.map(name => ({ name })) }) });
  if (!r.ok) throw new Error(`Scryfall said ${r.status}; nothing written, try again later`);
  const data = (await r.json()).data || [];
  for (const n of part) {
    const d = data.find(d => d.name === n || (d.card_faces || []).some(f => f.name === n) || d.name.split(' // ')[0] === n.split(' // ')[0]);
    const f = d && !d.image_uris ? (d.card_faces || []).find(f => f.name === n && f.image_uris) || (d.card_faces || []).find(f => f.image_uris) : d, u = f && f.image_uris && f.image_uris.art_crop;
    const m = u && u.startsWith(HOST) && /^(.)\/(.)\/([0-9a-f-]{36})\.jpg(?:\?(\d+))?$/.exec(u.slice(HOST.length));
    if (m && m[3][0] === m[1] && m[3][1] === m[2]) out[n] = m[3] + (m[4] ? '?' + m[4] : ''); else console.log('left out:', n, u || 'no picture');
  }
}
const text = `// Proliferate: the pictures that stand for the Deck Builder's kinds, types and groups: their addresses at Scryfall (artwork (c) Wizards of the Coast), so that\n// nobody has to look them up. Written by tools/face-art.mjs; don't edit. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.\nconst AT = {\n${Object.entries(out).map(([n, v]) => `  ${JSON.stringify(n)}: '${v}',`).join('\n')}\n};\n/** Scryfall's art crop of this card, or null: then it is looked up. */\nexport const faceArt = n => Object.hasOwn(AT, n) ? \`https://cards.scryfall.io/art_crop/front/\${AT[n][0]}/\${AT[n][1]}/\${AT[n].replace(/^[^?]+/, '$&.jpg')}\` : null;\n`;
fs.writeFileSync(path.join(app, 'common/faceart.js'), text.replace(/\n/g, '\r\n'));
console.log(`${Object.keys(out).length} of ${names.length} faces written`);
