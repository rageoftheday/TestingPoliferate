// fb-0244 "my creatures were not allowed to attack a player, but nothing in play was blocking them": the attack question names the
// card (table/decide.js barredBy, elsewhereNote), also when a creature goes to another player than the one you aimed at
import fs from 'node:fs';
import path from 'node:path';
export default async ({ eq, root }) => {
  const src = fs.readFileSync(path.join(root, 'bridge/web/app/table/decide.js'), 'utf8').replace(/\r/g, '');
  const why = /\n  function barredBy\([\s\S]*?\n  \}\n/.exec(src)?.[0], note = /\n  function elsewhereNote\([\s\S]*?\n  \}\n/.exec(src)?.[0], say = /\n    const say = [^\n]*/.exec(src)?.[0];
  if (!why || !note || !say) { eq('barredBy, elsewhereNote and say are there', false, true); return; }
  const d = { cantAttack: [{ id: 1, name: 'Hill Giant', defender: 'Bob', by: 'Chronomantic Escape' }],
    options: [{ id: 0, defender: 'Cas', card: { id: 1, name: 'Hill Giant' } }, { id: 1, defender: 'Bob', card: { id: 2, name: 'Slug', goadedBy: ['Bob'] } }, { id: 2, defender: 'Cas', card: { id: 2, name: 'Slug', goadedBy: ['Bob'] } }] };
  const said = [], f = new Function('d', 'defender', 'ctx', `${why}${note}${say}; return { barredBy, elsewhereNote, say }`)(d, 'Bob', { toast: t => said.push(t) });
  f.say(1, d.options[0]);
  eq('aimed at Bob, it goes to Cas: said, with the card', said, ["Hill Giant can't attack Bob (Chronomantic Escape), so it attacks Cas"]);
  f.say(2, d.options[1]);
  eq('it attacks the one you aimed at: nothing is said', said.length, 1);
  eq('goaded: the old words', f.elsewhereNote(d, 2, 'Bob', 'Cas'), 'Slug is goaded by Bob, so it attacks Cas');
  eq('without a player: any reason', [f.barredBy(d, 1), f.barredBy(d, 1, 'Cas'), f.barredBy({}, 1)], ['Chronomantic Escape', '', '']);
};
