// Puts together public/: what a friend's browser needs from bridge/web/app, and nothing else (the same list as OnlineHost.staticAllowed,
// so a friend gets the same files from the relay as from a host's PC). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { cpSync, mkdirSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(dirname(fileURLToPath(import.meta.url))), app = join(here, '../../bridge/web/app'), out = join(here, 'public');
rmSync(out, { recursive: true, force: true });
mkdirSync(join(out, 'app'), { recursive: true });
const skip = [join(app, 'table', 'fixtures'), join(app, 'table', 'standalone.html'), join(app, 'table', 'commander-fx-preview.html')];
for (const n of ['join.html', 'seek.html', 'app.css', 'online.css', 'version.json', 'table', 'common', 'assets']) cpSync(join(app, n), join(out, 'app', n), { recursive: true, filter: f => !skip.includes(f) });
writeFileSync(join(out, 'pic'), 'none\n');   // the table asks for pictures here first and goes to Scryfall when it is none; as a file it costs no request
writeFileSync(join(out, '_headers'), `/*
  X-Content-Type-Options: nosniff
  Referrer-Policy: no-referrer
  X-Robots-Tag: noindex
`);
let files = 0, size = 0;
for (const f of readdirSync(out, { recursive: true, withFileTypes: true })) if (f.isFile()) { files++; size += statSync(join(f.parentPath, f.name)).size; }
console.log(`public/: ${files} files, ${(size / 1048576).toFixed(1)} MB, the pages of Proliferate ${JSON.parse(readFileSync(join(app, 'version.json'), 'utf8')).version}`);
