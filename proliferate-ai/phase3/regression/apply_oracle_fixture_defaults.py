#!/usr/bin/env python3
"""Add explicit empty Oracle metadata to synthetic GUI fixtures; keep actual database warnings intact."""
import argparse
from pathlib import Path

PATCHES = (
    (Path("forge-gui/src/test/java/forge/player/HumanControlledGame.java"),
     '''        final List<String> script = Lists.newArrayList("Name:" + name, "ManaCost:1");''', '''        // Inline test cards are not database cards. Their default Oracle metadata is
        // intentionally empty; an explicit Oracle line below still overrides it.
        final List<String> script = Lists.newArrayList("Name:" + name, "ManaCost:1", "Oracle:");'''),
    (Path("forge-gui/src/test/java/forge/player/PlayerControllerHumanShould.java"),
     '''    // --- assignCombatDamage: when the player is asked ---''', '''    @Test
    public void inlineFixtureOracleMetadataDefaultsToEmptyAndAllowsOverride() {
        HumanControlledGame g = new HumanControlledGame();
        Card placeholder = g.card(g.human, "Fixture Placeholder", "Types:Instant");
        Card explicit = g.card(g.human, "Fixture Explicit", "Types:Instant", "Oracle:Fixture text.");
        assertThat(placeholder.getOracleText()).isEmpty();
        assertThat(explicit.getOracleText()).isEqualTo("Fixture text.");
    }

    // --- assignCombatDamage: when the player is asked ---'''),
)

def patch(root: Path, check=False):
    pending = []
    for relative, before, after in PATCHES:
        file = root / relative
        data = file.read_text(encoding="utf-8")
        if data.count(after) == 1:
            continue
        if check or after in data or data.count(before) != 1:
            raise RuntimeError(f"Unexpected fixture source {relative}; refusing to patch")
        pending.append((file, data.replace(before, after, 1)))
    for file, data in pending:
        file.write_text(data, encoding="utf-8")
    return "applied" if pending else "already applied"

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    print(patch(args.forge_root, args.check))
