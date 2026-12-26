# Untap priority rules isolation candidate

The three existing Forge rules tests are still excluded from the documented broader regression; this separate workflow attempts to certify **all three**, with the exact production overlay including the temporary AI-only casting guards. Neither the engine nor the card rules are changed in these test-only overrides.

The pinned test relies on default AI trigger targeting despite several legal animated land targets. The scripted controller now selects a one-shot explicit target for the intended Phantom Steed trigger, asserts rules legality and target count, and uses the usual trigger path. It refreshes real static effects after direct test setup and follows the stable Steam Vents card ID after control and zone changes. It also verifies that the exiled animated land is no longer a creature. The active-player, non-active-player and pending-trigger untap scenarios retain their original exact priority, stack and resolution assertions.

The AI-only restriction stays enabled for normal AI decisions. This fixture scripts a legal player choice, not an AI recommendation. If a target is illegal under the actual Forge rules or any priority assertion fails, CI fails rather than removing the test or forcing an illegal move.

Run `.github/workflows/phase3-untap-rules-isolation.yml`. The post-test check requires all three named cases with no excluded, failed, errored or skipped test. Only after verified success should the fixture overrides be reviewed for reintegration into the full regression. The separate historical bridge/Firesong gate remains open.
