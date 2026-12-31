# History

## Unreleased

## [0.12.0] - 2026-12-31

Move and rotate market criers in Management. Reset returns the crier to its original position while you keep editing. Only Save commits the change. Requires OZ Tools 0.47.0 and Rising World 0.9.4.5.

## [0.11.0] - 2026-12-31

The balance bar shows the currency of the current market or crier and currencies used by visible offers and wanted orders. Global listing creation outside a market supports all selectable currencies.

Install OZ Tools 0.46.0 and OZ Wallet 0.14.0 first. Listing currencies, fees and settlement stay unchanged.

## [0.10.0] - 2026-12-26

Market and crier currencies, immutable listing currencies and transactional legacy migration. Requires OZ Tools 0.45.0 and OZ Wallet 0.13.0.

## [0.9.0] - 2026-12-22

Find market criers on OZ Map. Only personal owners can see their crier balance.

Requires Rising World 0.9.4.5 and OZ Tools 0.42.0 or later. OZ Map is optional.

## [0.8.5] - 2026-12-11 | UI theme support

- Marketplace cards, inputs and balance displays adopt OZ Tools UI themes.
- Theme colors are provided by OZ Tools 0.34.0 or later. Older versions retain the existing appearance.

## [0.8.4] - 2026-12-01 | Rising World 0.9.4 compatibility

- Update compatibility for Rising World 0.9.4.
- Show technical water drops and smoke using the selected game language.


## [0.8.3] - 2026-11-29 | Faction crier settings and clothing labels

- Show the Management tab to authorized faction officers and leaders when they open their faction crier.
- Show localized clothing names consistently on the inventory cards and the listing form in the Sell tab.

## [0.8.2] - 2026-11-27 | OZ Marketplace settlement recovery

- Wanted fulfillment reserves the listing and records settlement before moving stock or money. Uncertain orders stay pending for review. Insufficient-funds messages are available in German and English.
- Crier exports use fewer reads while preserving the Manager data format and listing order.
- Retain unresolved listings, custody journals and correlated Wallet and Mail records when reviewing rollback.

## [0.8.0] - 2026-10-15 | Market crier clothing controls

- Market crier management now offers random clothing from the world-local crier-outfits catalog and a copy of the player's worn clothing. Existing appearance persistence restores both.

## [0.7.0] - 2026-10-14 | Faction market criers

- feat: add public faction market criers with persisted faction ownership, role and license checks, and fees to faction accounts.
- fix: keep wanted payouts on requester accounts and preserve active-listing removal safety for faction criers.
- build: use OZ Tools 0.28.0 for the Factions bridge.
- ui: give faction crier gender choices their own icons in the radial menu.
- ui: use native confirmations for market crier creation, zone conversion and dissolution, including the NPC-retention choice.
- build: compile with Java 25 and Rising World PluginAPI 0.9.3.2.

## [0.6.0] - 2026-09-23 | JSON-only settings runtime

- change: use world-scoped JSON settings only; transfer legacy Properties values manually.

## [0.5.2] - 2026-09-18 | Release pipeline compatibility

- fix: install PluginAPI 0.9.3.2 in release validation and publishing workflows.

## [0.5.1] - 2026-09-18 | Wallet transaction feedback

- fix: show Marketplace Wallet transaction failures in a native error dialog with the safe operation reason.

## [0.5.0] - 2026-09-11 | Marketplace lifecycle and global Manager market

- feat: add configurable listing expiry with safe returns and delivery retry handling.
- feat: export active global offers for compatible authenticated Manager views.
- fix: show global and local listings in their correct views and settle wanted listings in their configured Wallet currency.

## [0.4.3] - 2026-09-10 | Personal listing overview and Crier access

- feat: add a player-facing overview for active offers and wanted listings, including their market location and a direct withdrawal action for unavailable zone or Crier endpoints.
- feat: show the active-listing count and personal limit in the Marketplace footer.
- fix: make the global market tab available at Global Marktschreier when their global-trade setting is enabled.
- feat: export persisted Market Criers for compatible map integrations.

## [0.4.2] - 2026-09-07 | Marktschreier removal safeguards

- fix: keep local offers visible at their own global Marktschreier endpoint and promote them to global listings when that Crier is removed.
- fix: return foreign item listings through idempotent OZ Mail before removing a personal Marktschreier, while blocking removal when delivery or settlement cannot complete.

## [0.4.1] - 2026-09-06 | Item editor and localization fixes

- Show the localized object name instead of the generic object-kit label in inventory selections.
- build: ship JSON settings and translations only; retain existing-server migration and backups.

## [0.4.0] - 2026-09-05 | Native routes and global wanted listings

- feat: expose opt-in native market-zone and area-offer routes for Manager integration.
- fix: register global Marktschreier wanted listings in the global market instead of a local Crier market.
- feat: add administrator management for Market Criers, including persistent Crier markets and player wanted listings.
- change: migrate Marketplace settings and translations to JSON while retaining existing market data.

## [0.3.4] - 2026-08-09 | Default-currency fee settlement

- fix: resolve default-currency listings to Wallet's concrete currency identifier before transferring buyer fees to the world account

## [0.3.3] - 2026-08-06 | System-account audit language

- fix: use the Wallet-selected audit language for Marketplace fees routed to the world account and their refunds

## [0.3.2] - 2026-08-05 | World-account fee settlement

- feat: route global and other non-player-market fees into the Wallet world account with idempotent refunds

## [0.3.1] - 2026-07-31 | Marketplace capacity and private-market controls

- feat: offer Marketplace listing-capacity increases through OZ Shop; each purchase adds one base listing limit
- feat: configure the capacity base price and per-purchase price increase
- fix: disable unavailable private-market and global-mode controls with a distinct visual state
- fix: prevent player-owned markets from changing their global-trade mode in the UI and service layer
- fix: localize capacity offer, purchase, and result messages in German and English

## [0.3.0] - 2026-07-27 | Player markets, partial trades, and wanted listings

- feat: let administrators enable limited or unlimited player-owned market Areas
- feat: route player-market tax revenue to the market owner and repair lost Area links at startup
- feat: support partial stack purchases with proportional remaining totals and ceiling-rounded tax
- feat: add partially fulfillable wanted listings with OZ Mail attachment delivery
- fix: prevent markets with active listings from being dissolved
- fix: add consistent left spacing to wanted-listing controls and dialogs
- fix: localize Marketplace result and command chat messages for each player
- fix: separate purchase quantity controls from product details and resolve the fee-percent placeholder
- feat: update the calculated unit-price preview while the purchase quantity changes
- db: add backward-compatible market ownership and listing fulfillment fields in schema v6

## [0.2.12] - 2026-07-26 | Concrete item listings

- fix: persist, label, deliver, and render concrete clothing definitions instead of `clothingitem`
- fix: persist, label, deliver, and render concrete construction definitions instead of `constructionitem`
- fix: preserve custom construction colors across listing, cancellation, rollback, purchase, and sale history
- db: add backward-compatible construction color columns to Marketplace schema v4

## [0.2.11] - 2026-07-24 | Shared runtime bridges

- refactor: use the central OZ Tools Wallet bridge
- refactor: keep the plugin entry point limited to lifecycle wiring and event delegation
- change: update the shared OZ Tools dependency to version 0.23.8

## [0.2.10] - 2026-07-20 | Stable listing selection

- fix: keep inventory selection and the sell form stable without redrawing the complete Marketplace overlay
- fix: prevent inventory-card hover artifacts while preserving compact card spacing

## [0.2.9] - 2026-07-20 | Advanced button controls

- change: use the stable shared OZ button controls in Marketplace overlays

## [0.2.8] - 2026-07-20 | Settings translations

- fix: localize all registered Marketplace admin settings

## [0.2.7] - 2026-07-20 | Sales table alignment

- fix: align Sales-table row widths with their column headers

## [0.2.6] - 2026-07-20 | Sale-history detail

- feat: show the sold item's condition and buyer in the seller Sales tab
- fix: keep existing sale-history rows readable with an Unknown buyer fallback
- db: preserve item durability, status and modifier in completed sale records

## [0.2.5] - 2026-07-17 | Item-state custody and listing clarity

- fix: preserve item durability, status and modifier for listing creation, purchase, cancellation and rollback
- feat: show durable-item condition in listing cards, tables and confirmation dialogs
- fix: keep withdrawal actions clear of listing prices in cards

## [0.2.4] - 2026-07-17 | Wallet bridge compatibility

- feat: support the current Wallet bridge contract and localize unavailable purchase states

## [0.2.3] - 2026-07-14 | Icon set and export polish

- change: rename Marketplace icon keys to their final semantic names
- feat: add route-ready Marketplace zone and area-offer export DTOs/services with `lastChange` filtering
- feat: add future native route exposure flags for Marketplace zones and offers

## [0.2.1] - 2026-06-13 | Item labels and seller notification

- fix: align item and object-kit labels with Shop default/named variant behavior
- feat: notify online sellers after a Marketplace sale is durably completed

## [0.2.0] - 2026-06-08 | Search and persistence hardening

- feat: add name search controls to Marketplace Local and Global listing tabs
- change: remove background and border from compact Marketplace Wallet balance chips
- fix: move Marketplace Wallet balances above the full overlay panel
- feat: show compact Wallet currency balance chips above the Marketplace overlay body
- feat: add Marketplace shortcut visibility player setting
- fix: widen seller withdraw actions and preserve object item names when listing object items
- feat: simplify the Marketplace management tab with outside-zone create-only state, inside-zone controls, and numeric fee updates
- feat: display Marketplace listings and sales with derived item names and variant suffixes
- fix: prevent confirmation dialog action buttons from overlapping

## [0.1.0] - 2026-05-26 | Initial marketplace release

- fix: keep the Marketplace PlayerSettings card within the shared Tools settings width
- fix: replace `PH_PLUGIN_NAME` in the Marketplace PlayerSettings empty state
- change: use the dedicated market-zone shared-indicator icon for market-zone signals
- feat: add a default Marketplace PlayerSettings page
- feat: validate listing currencies against Wallet before removing seller inventory
- feat: replace Marketplace sell-currency text entry with a Wallet-backed currency dropdown
- feat: show default Wallet balance in the Marketplace overlay footer
- feat: show buyer fee amount, fee percent, and total in listing rows/cards and purchase confirmation
- feat: add card-first Local/Global listing views with persisted card/table layout preference
- feat: show sellable inventory candidates as icon cards in the Sell tab
- feat: add Marketplace radial Info/Status menu action with the shared Tools info icon
- feat: allow sellers to cancel their own listings from Local/Global listing views
- feat: add shared Tools Info/Status panel content for Marketplace and route info/status commands to it
- feat: group and localize Marketplace admin settings metadata
- refactor: route Marketplace settings logging through the main `OZ.Marketplace` logger
- feat: open `/mp` and `/ozt` Marketplace directly into the Marketplace overlay
- feat: replace local Marketplace zone HUD overlay with the shared Tools indicator provider
- feat: add Marketplace overlay management tab for Area-based market-zone administration with delete confirmation
- feat: support tri-state zone global trade mode and area-bound market zones with v3 schema migration
- fix: allow global listings and purchases outside market zones when zone-only mode is disabled
- fix: show Wallet default currency in Marketplace sell and confirmation flows
- fix: reuse the Marketplace i18n instance so the zone indicator does not reload language files on every refresh
- feat: add optional market-zone HUD indicator below the LandClaim and Shop area indicators
- feat: add seller Sales overlay tab with seller-side removal for completed-sale rows
- db: migrate Marketplace schema to v2 with seller-hidden sale-history rows
- feat: add Marketplace Local and Global listing tabs with confirmed UI purchase flow
- feat: add player Marketplace overlay with Sell tab, inventory grouping, form validation, and explicit listing confirmation
- refactor: move Marketplace overlay framing and tab styling onto the shared Tools BasePluginOverlayWithTabs
- fix: reserve marketplace listings during purchase and cancellation flows to prevent duplicate completion
- fix: return seller inventory when listing creation fails after item removal
- feat: add local/global marketplace availability, zone-only discovery, split local/global fee settings, and minimum fees
- feat: add admin radial menu for creating, naming, toggling global trade, setting fee presets, and deleting market zones
- fix: charge marketplace fees to buyers on top of listing price so sellers receive the listed price
- docs: start runtime-hardening roadmap task before richer UI work

- feat: create OZ Marketplace from the Maven template
- feat: add market zones with fee overrides and global-trade flags
- feat: add player listings backed by inventory removal
- feat: add Wallet-backed purchases, seller payouts, and economy fees
- feat: add seller sale history commands
- docs: document install scope, settings, commands, and persistence
