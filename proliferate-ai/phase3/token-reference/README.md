# Card and token provenance reference (Phase 3)

This directory preserves a reproducible method for combining the user's Cockatrice `cards.xml` and `tokens.xml` exports. These exports include mana costs, mana values, rules text, token characteristics and `reverse-related` producer links. **Not yet wired into the live AI.**

## Build
```bash
python3 build_card_token_index.py cards.xml tokens.xml --output combined_card_token_index.json
```
The source XML files are **not committed**: the cards export is approximately 64 MB and contains third-party card content and artwork URLs. Keep the files locally or re-export them. Generated JSON also includes copyrighted card text and is not committed. The script preserves reproducibility without redistributing the full databases.

## Initial local reference results (December 26, 2026)
The user's previous local index generation matched 5,180 token-producing card names and reported 29 unmatched producer names. Those counts are dataset-specific and not proof of Forge card support. The earlier local builder passed four tests; this repository copy must be separately validated in CI before acceptance.

## Intended AI integration
1. Match printed card names to token templates as a **hint**, not as executable rules.
2. Use Forge's live Card/SpellAbility/Game state to determine the actual ability source, creator, owner, current controller, token modifiers and triggers.
3. Value token abilities (e.g. deathtouch, flying, attack triggers), ongoing token engines, and sacrifice/ETB synergies in multiplayer.
4. Add tests for copied tokens, stolen producers, replacement effects, blink, free casts, and missing activators.
5. Never treat `reverse-related` as a guaranteed token-generation rule; entries can include exclusions, count hints and attachment links.

## Other work
Investigate `SpellAbilityCondition.areMet` missing activator diagnostics separately. The XML does not fix missing activating players.
