// One set of words for the brackets on every screen (common/bracket.js), the same names as the server's. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import fs from 'node:fs'; import path from 'node:path';
export default async ({ eq, page, root }) => {
  const { bracketFull, bracketWord, bracketShort, bracketName } = await page('common/bracket.js');
  eq('long', [1, 2, 3].map(n => bracketFull(n)), ['Bracket 1 · Exhibition, just for fun', 'Bracket 2 · Battlecruiser, like a precon', 'Bracket 3 · Clash, stronger than a precon']);
  eq('the plain word is left out where it only says the name again', [bracketFull(4), bracketFull(5)], ['Bracket 4 · High-Power', 'Bracket 5 · Unlimited']);
  eq('a name of the server that is newer than ours', bracketWord(2, 'Core'), '2 · Core, like a precon');
  eq('short, none', [bracketShort(3), bracketShort(0), bracketFull(null), bracketWord(0)], ['B3', '', '', '']);
  const { STRENGTH, strengthName } = await page('common/builder.js');
  eq('the Deck Builder says the same', [STRENGTH[2][0], STRENGTH[3][0], STRENGTH[4][0], strengthName(1), strengthName(5)], ['Like a precon', 'Stronger than a precon', 'High power', 'Just for fun', 'No limits']);
  const java = fs.readFileSync(path.join(root, 'bridge/src/mtgar/bridge/BracketAnalyzer.java'), 'utf8');
  eq('the names of BracketAnalyzer', [1, 2, 3, 4].every(n => java.includes(`case ${n} -> "${bracketName(n)}"`)) && java.includes(`default -> "${bracketName(5)}"`), true);
};
