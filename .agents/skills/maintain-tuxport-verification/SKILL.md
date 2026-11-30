---
name: maintain-tuxport-verification
description: >-
  Keep Tuxport's Android verification skill and user-facing feature map aligned with source and
  live behavior; use after app, navigation, permission or test-harness changes.
---

# Maintain Tuxport verification

## Outcome

Report one outcome: `clean` (all mapped features source-checked and live-driven, no useful change),
`changed` (proven skill/map/harness corrections), or `blocked` (state the exact unavailable target or
prerequisite). Never disguise an unreachable feature as a pass.

## Scope

Only change `.agents/skills/verify-tuxport/` and this maintenance skill. Do not edit product code to
make a verification journey pass. A broken product path is a product finding; send it to a separate
bug-fix task. Use the project root `AGENTS.md` conventions when working in other tasks.

## Pass

1. Read `verify-tuxport/features/README.md` and list every indexed feature page. Remove stale,
   duplicate or missing index entries only when source confirms the correction.
2. Read the source entry points named by every feature page, plus the affected module maps and
   decisions. For large changes, assign one read-only source investigator per feature; each returns
   the user-visible behavior, source paths, likely documentation drift and one live recipe.
3. Reconcile recipes into a minimal set of app states. Sweep recent product changes for a user-facing
   feature missing from the map; cite its actual entry point before adding it.
4. Run the feature skill's read-only doctor before driving. Exercise every mapped feature serially
   through the real app. Re-run doctor after surprising or failed behavior; reset only the isolated
   AVD to a known state. Preserve captured evidence across every cleanup.
5. Triage only under the skill directory: fix inaccurate user-facing descriptions, missing safe
   drive steps or evidence handling. A product regression stays out of this docs-only pass and must
   not be hidden by weakening the expected state. Re-drive any corrected journey.
6. Run the skill's cleanup after the last journey and confirm evidence remains at its named location.
   Stop every local server/process this pass started by its recorded PID.

Keep run notes in the temp evidence directory, not in the repository. A changed result is ready for
review only after all changed instructions have passed on the isolated AVD. Do not create a PR when
the outcome is clean or blocked.