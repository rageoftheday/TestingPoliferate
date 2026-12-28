// fb-0390 (issue 40): "Always give this answer" kept a loop going 1,000 times and no question ever showed: the window that ends it
// has its own buttons, a number of rounds, Concede, and no key that makes the game a draw.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { withDialogs } from './dialogstand.mjs';
export default async ({ eq, page }) => {
  const { createDialogs } = await page('table/dialogs.js');
  await withDialogs(page, async ({ seat }) => {
    const open = (how, labels) => {
      const ctx = seat(), said = []; ctx.askConcede = () => said.push('concede'); ctx.choose = ids => said.push(ids); ctx.decide = { reply: b => said.push(b) };
      createDialogs(ctx).open({ kind: 'confirm', seq: 1, min: 1, max: 1, important: true, prompt: 'It came 10 times.\nWhat now?', loopStop: { source: 'Sleeper', count: 10, how, go: labels.length, most: 1000 },
        options: [...labels, 'Let it go on 25 more times', 'Let it go on 200 more times'].map((label, id) => ({ id, label })) });
      const m = ctx.root.at['.tw-modal'], row = m.at['.tw-dlg-body'].kids.find(k => k.cls.has('tw-loopask-go'));
      return { said, title: /<h2[^>]*>([^<]*)</.exec(m.innerHTML)[1], right: m.at['.tw-dlg-right'].kids, left: m.at['.tw-dlg-left'].kids, go: row.kids[0], n: row.kids[1] };
    };
    const a = open('optional', ['Stop this loop']);
    eq('the window', [a.title, a.right.map(b => b.textContent), a.left.map(b => b.textContent)], ['This keeps repeating', ['Stop this loop'], ['Concede']]);
    a.right[0].onclick(); a.n.value = '70'; a.go.onclick(); a.n.value = '5000'; a.go.onclick(); a.left[0].onclick();
    eq('what the buttons say to the server', a.said, [[0], { choose: [1], rounds: 70 }, { choose: [1], rounds: 1000 }, 'concede']);
    const b = open('mandatory', ['End the game as a draw', 'I want to answer it']);
    eq('nothing in it can be refused', b.right.map(x => [x.textContent, 'nodefault' in x.dataset]), [['I want to answer it', false], ['End the game as a draw', true]]);
  });
};
