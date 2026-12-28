// The table's styles stay cheap to recompute: what made a phone stutter with every message of the game.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// A rule with :has() that ends in "div", "span", "*" or a bare ":not(...)" makes the browser recompute the style of every element
// of the table each time anything any :has() asks about may have changed: 19 times for one question in 0.3.5.
import fs from 'node:fs'; import path from 'node:path';
const split = (s, sep) => { const out = []; let depth = 0, cur = ''; for (const x of s) { if (x === '(' || x === '[') depth++; if (x === ')' || x === ']') depth--; if (!depth && x === sep) { out.push(cur.trim()); cur = ''; } else cur += x; } return [...out, cur.trim()].filter(Boolean); };
export default async ({ eq, root }) => {
  const dir = path.join(root, 'bridge/web/app/table'), bad = []; let seen = 0;
  for (const f of fs.readdirSync(dir).filter(x => x.endsWith('.css'))) {
    const css = fs.readFileSync(path.join(dir, f), 'utf8').replace(/\/\*[\s\S]*?\*\//g, m => m.replace(/[^\n]/g, ' '));
    for (const m of css.matchAll(/([^{};]+)\{/g)) {
      if (!m[1].includes(':has(') || /^\s*@/.test(m[1])) continue;
      for (const sel of split(m[1].replace(/\s+/g, ' '), ',')) {
        const parts = split(sel, ' ').filter(x => !/^[>~+]$/.test(x)), has = parts.findIndex(p => p.includes(':has('));
        if (has < 0) continue; seen++;
        const last = parts.at(-1); if (has < parts.length - 1 && /^(\*|div|span|:not\()/.test(last) && !/^(div|span)[.#[]/.test(last)) bad.push(`${f}:${css.slice(0, m.index + m[1].search(/\S/)).split('\n').length}  ${sel}`);
      }
    }
  }
  eq('enough :has() rules read to mean something', seen > 100, true);
  eq('no :has() rule of the table ends in every element', bad, []);
};
