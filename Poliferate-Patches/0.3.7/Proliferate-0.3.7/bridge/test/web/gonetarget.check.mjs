// fb-0276: a spell whose target was sacrificed says so on the stack, and is drawn again when that changes (table.js renderStack)
import fs from 'node:fs'; import path from 'node:path';
export default async ({ eq, root }) => {
  const t = fs.readFileSync(path.join(root, 'bridge/web/app/table/table.js'), 'utf8');
  eq('the stack item says it', /it\.noTargetLeft \? [^\n]*No target left/.test(t), true);
  eq('it is part of what makes the item new', /const sig = \[it\.text[^\n]*!!it\.noTargetLeft/.test(t), true);
};
