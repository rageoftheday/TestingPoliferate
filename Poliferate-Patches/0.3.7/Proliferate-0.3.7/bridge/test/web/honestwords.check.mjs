// 0.3.6: words that promised too much or said too little: a kept No for turning a card over, "Most played" for most copies, "1 rounds".
import fs from 'node:fs';
import path from 'node:path';
export default async ({ eq, page, root }) => {
  const { noRemember } = await page('table/decide.js'), read = f => fs.readFileSync(path.join(root, 'bridge/web/app', f), 'utf8').replace(/\r\n/g, '\n');
  const ask = (prompt, abilityText, more) => noRemember({ kind: 'confirm', prompt, abilityText, ...more });
  eq('Ajani: no "Always give this answer" for turning him over', ask('Do you want to use this ability?', 'Whenever one or more other Cats you control die, you may exile Ajani, then return him to the battlefield transformed under his owner\'s control.'), true);
  eq('nor by the word in the question', ask('Transform Delver of Secrets?', ''), true);
  eq('a plain "you may" is still kept', ask('Do you want to use this ability?', 'Whenever another creature enters, you may tap target creature.'), false);
  eq('the badge says what is counted', [/Most copies/.test(read('common/decktile.js')), /Most played/.test(read('common/decktile.js'))], [true, false]);
  const line = read('views/tournament.js').split('\n').find(l => /o\.rounds\} round/.test(l)), say = new Function('n', `const o = { rounds: n }; return \`${/\$\{o\.rounds\} round[^×]*×/.exec(line)[0]}\`;`);
  eq('one round, two rounds', [say(1), say('1'), say(2)], ['1 round ×', '1 round ×', '2 rounds ×']);
};
