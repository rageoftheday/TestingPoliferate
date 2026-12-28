// fb-0224: an extra turn, and one that waits, are named on the top bar (table/util.js extraTurnWords, table.js renderTop)
import fs from 'node:fs'; import path from 'node:path';
export default async ({ eq, page, root }) => {
  const { extraTurnWords: w } = await page('table/util.js');
  if (!w) { eq('extraTurnWords', false, true); return; }
  eq('an ordinary turn: nothing', w({ turn: 3 }, 'Me'), { now: '', next: '', said: '' });
  eq('this is one', w({ extraTurn: true }, 'Me').now, 'extra turn');
  eq('yours waits', w({ nextExtraTurn: { player: 'Me', count: 1 } }, 'Me'), { now: '', next: 'next: your extra turn', said: 'You take an extra turn after this one' });
  eq('somebody else\'s', w({ nextExtraTurn: { player: 'Ashling', count: 1 } }, 'Me'), { now: '', next: 'next: Ashling\'s extra turn', said: 'Ashling takes an extra turn after this one' });
  eq('two', w({ extraTurn: true, nextExtraTurn: { player: 'Me', count: 2 } }, 'Me'), { now: 'extra turn', next: 'next: your 2 extra turns', said: 'You take 2 extra turns after this one' });
  eq('watching: by name', w({ nextExtraTurn: { player: 'Me', count: 1 } }, null).next, 'next: Me\'s extra turn');
  eq('no state yet', w(null, 'Me').next, '');
  eq('the top bar shows it', /tw-turn-num'\)\.innerHTML[^\n]*xt\.now[^\n]*xt\.next/.test(fs.readFileSync(path.join(root, 'bridge/web/app/table/table.js'), 'utf8')), true);
};
