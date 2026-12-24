# Proliferate 0.3.3 engine-port audit

**Status: audit only; not installable.**

Inputs: uploaded 0.3.3 source and Windows distribution, 0.3.2 creator handoff revision 2, and V3 installer.

- Uploaded source pins Forge at `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
- Prior upgrade targets `f8a2b4f710559fc52e64bd5a300bb4e3e8768930`.
- All 18 paths in `01-engine-and-bridge.patch` exist in the uploaded source.
- `git apply --check` reports four conflicts: `ChainPay.java`, `AiController.java`, `ComputerUtilMana.java`, `Player.java`. Other paths reported no patch conflicts; this is not a build or runtime test.
- The old handoff warns of a known `chainAiCasts` AI mana regression. Do not ship that migration unchanged.
- The old preview disabled application auto-updates while leaving card updates on. **Do not carry over this release-setting change.**

## Release gates
1. Verify uploaded source against the official v0.3.3 tag.
2. Merge all four conflicts while preserving 0.3.3 changes.
3. Repair chained-filter AI mana payment and retest `chainAiCasts`.
4. Build engine/bridge; validate all 106 card scripts and run targeted/full suites.
5. Verify card and app updates independently, including signature checks.
6. Package with backup and rollback. Do not overwrite the user's `D:\Proliferate` install without passing gates.

No gameplay fix has been installed or proven by this audit.
