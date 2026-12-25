#!/usr/bin/env python3
"""Exclude one problematic combo from AI catalog and Commander pair planning, not gameplay."""
from pathlib import Path
import sys

root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(".")
path = root / "forge-ai/src/main/java/forge/ai/simulation/ComboCatalog.java"
source = path.read_text(encoding="utf-8")
anchor = '    static List<Entry> parse(final List<String> lines, final List<String> problemList) {'
helper = '''    // Temporary AI planning exclusion only; both cards and all legal interactions remain playable.
    private static boolean excludedAiCombo(final String... specs) {
        boolean revolt = false;
        boolean steed = false;
        for (final String spec : specs) {
            for (final String alternative : spec.split(" / ")) {
                final String name = AiCardLists.normalize(alternative.trim());
                revolt |= name.equals(AiCardLists.normalize("Nature's Revolt"));
                steed |= name.equals(AiCardLists.normalize("Phantom Steed"));
            }
        }
        return revolt && steed;
    }

'''
old = '            result.add(new Entry(++number, kind.equals("win") ? Type.WIN : Type.LOCK, parts[1].trim(), slots));'
new = '''            if (excludedAiCombo(slots)) {
                continue; // Do not recommend, reward, tutor toward, or assemble this pair as an AI combo.
            }
''' + old
oldpair = '''                list.add(new Entry(number++, Type.WIN, true, p.toString(), p.first, p.second));'''
newpair = '''                if (excludedAiCombo(p.first, p.second)) {
                    continue;
                }
''' + oldpair
for before, after in [(anchor,helper+anchor),(old,new),(oldpair,newpair)]:
    if source.count(before) != 1:
        raise SystemExit(f"Expected exactly one insertion anchor: {before[:75]!r}")
    source = source.replace(before,after,1)
if source.count('private static boolean excludedAiCombo(') != 1:
    raise SystemExit("Unexpected duplicate policy")
path.write_text(source,encoding="utf-8")
print("Excluded Nature's Revolt + Phantom Steed from AI combo catalog and Commander pair planning:",path)
