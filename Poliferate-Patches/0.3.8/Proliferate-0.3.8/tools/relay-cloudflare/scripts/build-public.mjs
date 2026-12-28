// Puts together public/: what a friend's browser needs from bridge/web/app, and nothing else (the same list as OnlineHost.staticAllowed,
// so a friend gets the same files from the relay as from a host's PC). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { cpSync, mkdirSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(dirname(fileURLToPath(import.meta.url))), app = join(here, '../../bridge/web/app'), out = join(here, 'public');
rmSync(out, { recursive: true, force: true });
mkdirSync(join(out, 'app'), { recursive: true });
const skip = [join(app, 'table', 'fixtures'), join(app, 'table', 'standalone.html'), join(app, 'table', 'commander-fx-preview.html')];
for (const n of ['join.html', 'seek.html', 'app.css', 'online.css', 'version.json', 'table', 'common', 'assets']) cpSync(join(app, n), join(out, 'app', n), { recursive: true, filter: f => !skip.includes(f) });
// The files ask for each other with this version behind their names (?v=...), all of them, so that no page has one twice. A page that was opened before an
// update keeps the files it has, and loads the table when the game starts: with the old names it got today's table.js together with its own older lobby.js,
// and the table didn't open.
const js = readdirSync(join(out, 'app'), { recursive: true, withFileTypes: true }).filter(f => f.isFile() && /\.(js|html)$/.test(f.name)).map(f => join(f.parentPath, f.name)).sort(), sum = createHash('sha256');
for (const f of js) sum.update(readFileSync(f));
const version = sum.digest('hex').slice(0, 10), ASKS = /(\bfrom\s*|\bimport\s*\(\s*|\bimport\s+)(['"])((?:\.{1,2}\/|\/app\/)[^'"?\n]+\.js)\2/g;
for (const f of js) { const t = readFileSync(f, 'utf8'), n = t.replace(ASKS, (_, how, q, name) => `${how}${q}${name}?v=${version}${q}`); if (n !== t) writeFileSync(f, n); }
writeFileSync(join(out, 'pic'), 'none\n');   // the table asks for pictures here first and goes to Scryfall when it is none; as a file it costs no request
// no-transform on the pages: without it Cloudflare writes its own visitor counter into every page, and that one sends the address with the room code
// along. Only on the pages: it also switches off compression, which the big scripts need.
const asIs = '\n  Cache-Control: public, max-age=0, must-revalidate, no-transform\n';
writeFileSync(join(out, '_headers'), `/*
  X-Content-Type-Options: nosniff
  Referrer-Policy: no-referrer
  X-Robots-Tag: noindex
${['join.html', 'seek.html', 'assets/brand/preview.html'].map(f => '/app/' + f + asIs).join('')}`);
let files = 0, size = 0;
for (const f of readdirSync(out, { recursive: true, withFileTypes: true })) if (f.isFile()) { files++; size += statSync(join(f.parentPath, f.name)).size; }
console.log(`public/: ${files} files, ${(size / 1048576).toFixed(1)} MB, the pages of Proliferate ${JSON.parse(readFileSync(join(app, 'version.json'), 'utf8')).version}`);
