# Market criers and exports
<!-- codemap-id: rw-plugin-oz-marketplace/criers -->

## Responsibility

Manage market zones and criers, player UI and export endpoints. Criers inherit the market at their position unless assigned a code or the dynamic Wallet default.

## Source and tests

- [CrierMapProvider](../../src/de/omegazirkel/risingworld/marketplace/CrierMapProvider.java) supplies live NPC locations and owner-only balances through Tools MapLayers.
- [`MarketCrierService`](../../src/de/omegazirkel/risingworld/marketplace/MarketCrierService.java) — crier management.
- [`MarketplaceOverlay`](../../src/de/omegazirkel/risingworld/marketplace/ui/MarketplaceOverlay.java) — player UI. Faction crier management visibility uses the same faction membership and role check as edits.
- [`MarketplaceExportService`](../../src/de/omegazirkel/risingworld/marketplace/exports/MarketplaceExportService.java) — market exports and one batched active-listing query for crier destinations.
- [`MarketplaceExportRoute`](../../src/de/omegazirkel/risingworld/marketplace/web/MarketplaceExportRoute.java) — export route.
- [Export tests](../../src-test/de/omegazirkel/risingworld/marketplace/exports/MarketplaceExportServiceTest.java) cover ordering, empty criers, response JSON and bounded SQL reads.
- [Repository index](../README.md) and [settings defaults](../../src/settings.default.json).
- Crier management opens the shared Tools NPC position editor. Save checks the selected endpoint and writes the transform to SQLite. The direct position command remains available outside editing sessions.
