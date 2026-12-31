# OZ - Marketplace

Wallet sockets show the endpoint currency and visible offer and wanted-order currencies. Outside zones the global listing selector supports all Wallet currencies.

Install OZ Tools 0.47.0 and OZ Wallet 0.14.0 before updating Marketplace. Back up the world settings and both databases together before starting the updated plugins. Restore them together offline if migration fails.

Administrators can use the Management tab to select a market or crier currency. Unassigned criers inherit the market at their position. Selecting Wallet's default follows future changes. Each offer and wanted order stores its concrete currency for trade, fees, refunds and history. Global listings outside a market can still select a currency individually.

Startup binds legacy blank listing, sale and wanted settlement currencies to Wallet's migration-time default in one transaction. Earlier default changes cannot be inferred. Trading waits for the migration code and fails for unavailable listing currencies.

Marketplace cards, inputs and balance displays adopt OZ Tools UI themes. Theme colors require OZ Tools 0.34.0 or later. Older Tools versions retain the existing appearance.

**Build baseline:** JDK 25 (`--release 25`) and the bundled Rising World PluginAPI 0.9.4.5 JAR (64-bit NPC coordinates).

Player-to-player marketplace plugin for Rising World.

## Responsibilities

- market-zone setup and fee overrides
- local and global player listings
- listing creation from player inventory
- Wallet-backed purchases and seller payouts
- sale history for sellers
- player-owned markets, partial trades, and wanted listings

`rw-plugin-oz-tools` is a hard runtime dependency. `rw-plugin-oz-wallet` is required for functional listings and purchases. If Wallet is missing, Marketplace loads but trading is disabled and admins receive a warning on spawn.

## Settings

The plugin creates `settings.<world>.json` from `settings.default.json` on first
run. An existing `settings.properties` is migrated atomically and retained as a
timestamped backup. `logLevel` and `reloadOnChange` are global OZ Tools
controls and no longer Marketplace settings.

```json
{
  "marketCommand": "mp",
  "sendPluginWelcome": false,
  "localMarketplaceEnabled": true,
  "globalMarketplaceEnabled": true,
  "marketZoneOnlyMode": false,
  "defaultLocalFeePercent": 5,
  "defaultGlobalFeePercent": 5,
  "minimumLocalFee": 0,
  "minimumGlobalFee": 0,
  "maxListingsPerPlayer": 20,
  "maxPlayerMarketplaces": 0,
  "showMarketplaceZoneIndicator": true,
  "exposeMarketplaceZones": true,
  "exposeMarketplaceOffers": true
}
```

Marketplace fees are charged on top of the listing price. Positive percentage
fees are rounded up to a whole unit; a zero-percent fee remains zero. Tax from
player-owned markets is paid to that market's owner, while tax from admin zones
and global/non-player markets is transferred into Wallet's current world
account when the system-account API is available. Older Wallet versions retain
the compatible sink behavior. Failed purchases reverse routed fees
idempotently before refunding the remaining buyer charge. Sellers receive the
traded price.
`maxPlayerMarketplaces=0` disables player-created markets, a negative value is
unlimited, and a positive value limits each player's owned markets.
`marketZoneOnlyMode=true` requires players to stand in a market zone for both local and global trading. When it is `false`, global trading works outside market zones while local trading still requires a market zone.
`showMarketplaceZoneIndicator=true` shows the Marketplace icon in the shared Tools indicator bar while players are inside an active market zone.

## Player Commands

- `/mp`: open the Marketplace radial menu
- `/mp list`: list listings visible at the current market zone, or global listings when outside a zone unless zone-only mode is enabled
- `/mp buy <listing-id> [amount]`: buy all or part of a visible listing through Wallet
- `/mp wanted <item> <variant> <amount> <price> <local|global> [currency]`: command fallback for creating a wanted listing
- `/mp cancel <listing-id>`: cancel your own listing and return the item
- `/mp sales`: show your latest visible sale payouts
- `/mp crier position`: move the currently interacted, authorized market crier
  to your position
- `/mp crier appearance`: copy your appearance to the currently interacted,
  authorized market crier
- `/mp status` or `/mp info`: open the shared Tools Info/Status panel

An empty or omitted `currency` uses the effective market currency or the Wallet default outside a market.

## Player Marketplace UI

Players can open the Marketplace radial menu through `/mp` or the Marketplace entry in `/ozt`. The radial menu opens the Marketplace overlay and includes an `Info / Status` action using the shared Tools status panel.

The overlay footer shows the player's Wallet default-currency balance for quick pricing context.

The `Sell` tab scans the player's inventory, groups sellable items by concrete item name, variant, and mutable custody state, and presents them as icon cards with amount and variant context. Construction and clothing inventory entries use their concrete `ConstructionItem`/`ClothingItem` definition names instead of the generic `constructionitem`/`clothingitem` carrier definitions, so listing labels, custody, icons, and buyer delivery retain the actual shape or clothing type. Custom construction colors are kept separate while listed and restored unchanged on cancellation, rollback, or buyer delivery. Selecting a card fills a listing form for amount, price, Wallet currency, and local/global mode. The form displays the effective market currency or offers a choice outside a market. Local listings require the current market zone. Global listings can be created outside market zones when zone-only mode is disabled. Listing currency identifiers are validated against the Wallet currency registry before any inventory is removed. Items are only removed from inventory after the player confirms and the existing listing service accepts the listing.

The `Local` and `Global` tabs show visible sale listings for the current access context. Both tabs default to a card layout and include a card/table toggle that persists per player, plus a name search that filters visible offers by their displayed item label. The `Local` tab is hidden outside market zones, and disabled marketplace modes are hidden from the overlay. Listings use derived display names with variant suffixes when needed, show the listing price plus the buyer fee amount and percent where a fee applies, and the purchase dialog offers cancel, a selected partial amount, or the complete remaining stack. Partial trades reduce both the remaining amount and remaining total price. Sellers can cancel their own active listings from these tabs; cancellation returns only the remaining item amount.

The `My listings` tab shows a player's active offers and wanted listings together with their original market location. It keeps withdrawal available even when the original market zone or Market Crier is no longer present, and the Marketplace footer shows the current active-listing count against the player's personal limit. A Global Marktschreier exposes the Global tab whenever its global-trade setting is enabled.

The `Wanted` tab uses Rising World's item selector to create local or global
requests. Other players may fulfill any positive partial amount. The requester
pays the proportional offer amount per fulfillment and the complete tax only
when the final unit is delivered. Delivered items are placed in the requester's
OZ Mail mailbox. Marketplace checks mailbox capacity before removing seller
inventory. After the first fulfilled unit, the requester can no longer withdraw
the wanted listing. If Wallet rejects a payment for insufficient funds, Marketplace displays the message in the player’s language.

Existing listings that already persisted only `constructionitem` or
`clothingitem` cannot be migrated automatically because the concrete definition
ID was not stored. Recreate those listings after updating, and do not downgrade
while listings with concrete construction or clothing names are active.

The `Sales` tab shows the seller's latest visible completed sales with item, amount, condition, buyer, payout, fee, and market zone. Legacy or unavailable buyer records display `Unknown`. The `Remove` action hides a completed sale from that seller's history after confirmation. Removed sale rows no longer appear in the tab or `/mp sales`, but the raw sale record remains in the database with `seller_hidden_at` set for audit/history retention.

Online sellers receive a localized notification after a sale is durably completed. Failed or rolled-back purchases do not send a sale notification.

Admins and eligible player-market owners see a `Management` tab for the current
Rising World Area. At a Marktschreier, its authorized owner (or an admin for a
global crier) instead gets server-authorized controls to preview and save its
position and rotation or copy their visible appearance. Players may create a market only where their effective Area
permission grants `area_addplayer`, and may manage only their own markets.
Inside an owned market the UI syncs its Area name, cycles global-trade mode,
sets its fee, and dissolves it after confirmation. A market cannot be dissolved
while any listing remains active or reserved.

Faction leaders and officers may create a faction market crier from the Marketplace
menu or with `/mp crier create faction male|female` while their faction has a
crier license. Those roles can open Management from their own faction crier.
Anyone may post offers and wanted listings there. The crier has
distinct male and female faction icons in the menu and native confirmation
dialogs for creation and dissolution. Its dissolution dialog lets the owner
remove only the market link or both the link and NPC. It has no separate
Wallet account: fees credit the faction account, while wanted
fulfillments debit the requesting player's account. A faction crier cannot be
removed while unsettled listings or returns remain. Existing private and
global criers keep their original account and access rules. Factions is an
optional runtime dependency; faction crier actions fail closed when it or
Wallet account data is unavailable. OZ Tools 0.28.0 or newer is required.

On startup, lost player-market Area links are repaired to the nearest unused
Area with the owner's stored owner permission. Without an eligible owner Area,
listings move to the nearest remaining market, or become global when no market
remains. Every repair is written to the server log.

New listings are created through the Marketplace UI.

## Market Zone Indicator

Players see the Marketplace icon in the shared Tools indicator bar while standing inside a configured market zone. Disabling `showMarketplaceZoneIndicator` hides this HUD signal without changing marketplace access, listing discovery, or purchases. The indicator stays hidden when both local and global trading are disabled unless the current zone explicitly allows global trade.

## Admin Commands

- `/mp zone set <id> <radiusChunks> <feePercent> <globalMode> [label]`: create or update a legacy chunk-range market zone centered on the admin's current chunk. `globalMode` accepts `deny`, `default`, or `allow`.
- `/mp zone list`: list market zones
- `/mp zone delete [current-id]`: remove only the market zone the admin is currently standing in. The optional id is a guard and must match the current zone.

New UI-managed market zones apply to whole existing Rising World Areas. Area-zone creation is blocked unless the admin is standing inside an Area. The legacy `/mp zone set` command remains for admin recovery and explicit chunk-range maintenance.

Local listings can only be bought in their source market zone. Global listings are visible and purchasable outside zones when `marketZoneOnlyMode=false`; inside zones they follow the zone's global mode: explicit `deny`, global setting `default`, or explicit `allow`.

## Persistence

Marketplace data is stored in the plugin world SQLite database through `rw-plugin-oz-tools` connection helpers:

- `marketplace_zones`
- `marketplace_listings`
- `marketplace_sales`

The v6 schema is additive and can be left in place when disabling the plugin.
It adds player-market ownership plus listing kind, original totals, and
fulfillment progress. Existing rows migrate as regular offers with their
current amount and price as original totals. Do not downgrade while wanted or
partially fulfilled listings remain active.

## Native export routes

Marketplace exposes read-only native plugin routes for market zones and active
offers for a Rising World area id. Both exports support `lastChange` cursor
filtering over the persisted `created_at` values and match the transitional
bridge contract.
`exposeMarketplaceZones=true` and `exposeMarketplaceOffers=true` control whether
the routes are exposed at `/plugins/oz---marketplace/zones` and
`/plugins/oz---marketplace/offers?areaId=<id>` respectively.

The authenticated `/plugins/oz---marketplace/criers` route uses
`exposeMarketplaceCriers` and returns located criers, their Wallet balances,
and their active offers. It reads offers once for the exported endpoints.

## Validation

- `scripts/verify-plugin-api.sh --summary`
- `mvn -B -DskipTests package`
- `mvn -B test`

## JSON-only distribution

Settings defaults (`settings.default.json`) and translations (`i18n/*.json`)
are shipped only as JSON. Legacy default and translation `.properties` files
are no longer included. Runtime settings remain world-scoped as
`settings.<world>.json`; migration of an existing `settings.properties` and
its backup remains supported. Updating the package does not delete old files
already present on the server. Use `mvn clean package` for a fresh local
package; ZIP assembly also excludes stale legacy settings and translations.

Object-kit inventory selections use the localized object name. Inventory candidates and published listings use the same object-definition naming.

## Backlog update (2026-10-15)

Market crier management now offers random clothing from the world-local crier-outfits catalog and a copy of the player's worn clothing. Existing appearance persistence restores both.

## Maintenance

Wanted fulfillment reserves the listing and saves its settlement record in one SQLite transaction before taking stock or charging. Uncertain outcomes keep their listing pending for review.

## Optional OZ Map integration

With the OZ Tools MapLayers bridge, enable Market criers (marketplace:criers) to see live NPC locations. The layer also covers unexplored areas unless restricted by the map administrator. Hover for the name and owner. Only the personal owner sees the crier account balance when Wallet supplies it. Trading still requires visiting the market. Marketplace works without OZ Map.

## NPC positioning

Crier management uses the shared OZ Tools positioning overlay. Save writes position and rotation to the existing endpoint. Cancel restores both. Install together with the Tools build providing NpcPositioningOverlay.
