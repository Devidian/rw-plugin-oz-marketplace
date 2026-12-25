# AGENTS.md

## Repository Purpose
This repository owns the OZ Marketplace Rising World plugin.

The plugin provides player-to-player item trading through market zones, local/global listings, Wallet-backed purchases, marketplace fees, and seller sale history.

## Ownership
Owns:
- market zones and fee overrides
- marketplace listing persistence
- listing creation from player inventory
- Wallet-backed buyer payments and seller payouts
- seller sale history
- marketplace command workflow

Does not own:
- wallet balances, currencies, or transaction history
- shared UI, settings, logging, SQLite, or i18n infrastructure
- system shop or plugin-registered purchase actions

## Dependencies
- `rw-plugin-oz-tools` is a hard runtime dependency.
- `rw-plugin-oz-wallet` is required for functional listings and purchases.

If Wallet is missing, the plugin may load but trading must stay disabled and admins must receive a warning.

## Mandatory Workflow Rules
- Keep Marketplace business logic in this repository.
- Use `rw-plugin-oz-tools` for shared infrastructure instead of duplicating helpers.
- Use Wallet through the public API/reflection bridge; do not copy wallet state logic.
- Keep prices and fees as whole-number values.
- Marketplace fees leave the economy.
- Keep listing expiration out of scope for v1 unless explicitly requested.
- Local listings are limited to their market zone.
- Global listings are only usable in zones that allow global trade.
- Follow `.codex/agents/*.toml` and `docs/policies/repository-policy.md`.
- Keep `README.md`, `HISTORY.md`, and `PLANS.md` aligned with behavior changes.
- Keep the `plugin.yml` entry class as the sole Rising World `Listener` and sole
  `registerEventListener(...)` target. It may only wire lifecycle, delegate
  events/settings, and expose thin compatibility facades; feature workflows,
  persistence, UI, integrations, and timers belong in thematic classes.

## Validation
- Run `scripts/verify-plugin-api.sh --summary` for API-impacting work.
- Run `mvn -B -DskipTests package` for build-impacting changes.
- Run `mvn -B test` when tests exist.

## CodeMap

For unfamiliar modules and cross-repository impact, start at [the local CodeMap](.codemap/README.md) and use the [CodeMap skill](.agents/skills/codemap/SKILL.md). Verify relevant source and update and validate affected entries when indexed information changes.

## Temporary resources — definition of done

- Every agent owns its scratch files, processes and delegated work. Pass these
  rules to every delegate. Use a private `mktemp -d` run under an absolute
  `RW_TEMP_ROOT` (default `${XDG_CACHE_HOME:-$HOME/.cache}/risingworld/runs`)
  outside Git or explicitly ignored. Record task, owner and state in RUN,
  assign unique subdirectories and track shared users until the last exits.
- Reuse safe persistent Maven, Yarn and npm caches. Serialize conflicting
  installs or isolate divergent artifacts, SNAPSHOTs and clean verification.
  Never routinely copy whole caches. Remove temporary stores after use.
- At last use, including failure or cancellation, stop owned services and
  remove disposable outputs. Use teardown where safe. Automate deletion only
  inside verified owned scratch areas. Never sweep TMPDIR, shared caches,
  active or foreign runs, or delete by age. Before removing clones or worktrees
  verify delivery, dirty files, local-only history and other users. Preserve
  needed work and branches. Use `git worktree remove`, never recursive deletion
  of registered trees. Review stale registrations before pruning.
- Verify delegates finished, cleanup and Git registrations before closing.
  Report cleanup even if empty. List each required recovery item or blocker
  with absolute path, task, owner, reason, approximate size and cleanup date
  or trigger. Recheck at that point. Unresolved cleanup stays open.
