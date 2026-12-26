package de.omegazirkel.risingworld.marketplace;

import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;

import de.omegazirkel.risingworld.Marketplace;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.bridge.MailBridge;
import de.omegazirkel.risingworld.tools.bridge.FactionBridge;
import net.risingworld.api.Server;
import net.risingworld.api.World;
import net.risingworld.api.objects.Npc;
import net.risingworld.api.utils.Utils.ChunkUtils;
import net.risingworld.api.objects.Area;
import net.risingworld.api.objects.Player;
import net.risingworld.api.utils.Vector3i;

public class MarketplaceService {
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_PENDING_PURCHASE = "PENDING_PURCHASE";
    private static final String STATUS_PENDING_CANCEL = "PENDING_CANCEL";
    private static final String STATUS_SOLD = "SOLD";
    private static final String STATUS_CANCELLED = "CANCELLED";
    private static final String STATUS_PENDING_EXPIRE = "PENDING_EXPIRE";

    private final MarketplaceDatabase database;
    private final WalletBridge wallet;
    private final MailBridge mail;
    private final FactionBridge factions;
    private PluginSettings settings;
    private boolean legacyCurrenciesBound;

    public MarketplaceService(MarketplaceDatabase database, WalletBridge wallet, MailBridge mail,
            PluginSettings settings) {
        this(database, wallet, mail, settings, null);
    }

    public MarketplaceService(MarketplaceDatabase database, WalletBridge wallet, MailBridge mail,
            PluginSettings settings, FactionBridge factions) {
        this.database = database;
        this.wallet = wallet;
        this.mail = mail;
        this.settings = settings;
        this.factions = factions;
    }

    public void updateSettings(PluginSettings settings) {
        this.settings = settings;
    }

    public synchronized boolean walletAvailable() {
        if (!wallet.isAvailable()) return false;
        if (!legacyCurrenciesBound) {
            try {
                legacyCurrenciesBound = database.bindLegacyCurrencies(wallet.migrationCurrencyIdentifier());
            } catch (SQLException ex) {
                Marketplace.logger().error("Could not bind legacy market currencies: " + ex.getMessage());
                return false;
            }
        }
        return legacyCurrenciesBound;
    }

    /** Criers without an override inherit the market at their own position. */
    String crierCurrency(MarketCrier crier) throws SQLException {
        String assignment = database.currencyAssignment(crier.endpointId(), true);
        if (assignment != null) return assignment.isBlank() ? defaultCurrencyIdentifier() : assignment;
        Npc npc = World.getNpc(crier.npcId());
        if (npc == null) throw new SQLException("Missing market crier " + crier.npcId());
        Vector3i chunk = ChunkUtils.getChunkPosition(npc.getPosition());
        List<MarketZone> zones = database.listZones();
        MarketZone containing = zones.stream().filter(zone -> {
            if (!zone.isAreaZone()) return false;
            Area area = Server.getArea(zone.areaId());
            return area != null && area.isPointInArea(npc.getPosition());
        }).min(Comparator.comparing(MarketZone::id)).orElseGet(() -> zones.stream()
                .filter(zone -> !zone.isAreaZone() && zone.contains(chunk.x, chunk.y, chunk.z))
                .min(Comparator.comparing(MarketZone::id)).orElse(null));
        String inherited = containing == null ? null : database.currencyAssignment(containing.id(), false);
        return inherited == null || inherited.isBlank() ? defaultCurrencyIdentifier() : inherited;
    }

    public String currencyFor(Player player, Optional<MarketZone> zone) throws SQLException {
        if (zone.isEmpty()) return defaultCurrencyIdentifier();
        String assignment = player.getAttribute("oz.marketplace.crier.endpoint") instanceof MarketCrier crier
                ? crierCurrency(crier) : database.currencyAssignment(zone.get().id(), false);
        return assignment == null || assignment.isBlank() ? defaultCurrencyIdentifier() : assignment;
    }

    private String listingCurrency(Player player, Optional<MarketZone> zone, String requested) throws SQLException {
        String effective = currencyFor(player, zone);
        if (requested == null || requested.isBlank()) return effective;
        String code = requested.trim().toUpperCase(Locale.ROOT);
        // Reject stale confirmations or attempts to bypass an endpoint assignment.
        return zone.isPresent() && !code.equalsIgnoreCase(effective) ? null : code;
    }

    public MarketplaceResult setCurrency(Player player, String id, boolean crier, String code) throws SQLException {
        if (player == null || !player.isAdmin() || code == null || !walletAvailable()
                || wallet.resolveCurrency(code) == null
                || crier != (player.getAttribute("oz.marketplace.crier.endpoint") instanceof MarketCrier)
                || currentZone(player).filter(zone -> zone.id().equals(id)).isEmpty()
                || !database.setCurrencyAssignment(id, crier, code)) {
            return MarketplaceResult.failKey("tc.market.result.wallet.currencies.failed",
                    "Could not update market currency.");
        }
        return MarketplaceResult.okKey("tc.market.result.currency.accepted", "Currency accepted.");
    }

    public String defaultCurrencyIdentifier() {
        return wallet.defaultCurrencyIdentifier();
    }

    public List<WalletBridge.CurrencyInfo> availableCurrencies() {
        return wallet.listCurrencies();
    }

    public MarketplaceResult createZone(String id, String name, Vector3i center, int radius, int feePercent,
            boolean allowGlobalTrade) {
        return createZone(id, name, 0L, center, radius, feePercent,
                allowGlobalTrade ? MarketZone.GLOBAL_ALLOW : MarketZone.GLOBAL_DENY);
    }

    public MarketplaceResult createAreaZone(String id, String name, long areaId, int feePercent, int globalTradeMode) {
        Area area = Server.getArea(areaId);
        if (area != null && area.isValid()) {
            try {
                database.upsertZone(areaZone(id, name, area, feePercent, globalTradeMode, 0, "", "", now()));
                return MarketplaceResult.okKey("tc.market.result.zone.saved", "Market zone saved: PH_ZONE.",
                        "PH_ZONE", id);
            } catch (SQLException ex) {
                Marketplace.logger().error("Failed to save market zone: " + ex.getMessage());
                return MarketplaceResult.failKey("tc.market.result.zone.save.failed", "Could not save market zone.");
            }
        }
        return createZone(id, name, areaId, new Vector3i(0, 0, 0), 0, feePercent, globalTradeMode);
    }

    public MarketplaceResult createZone(String id, String name, long areaId, Vector3i center, int radius, int feePercent,
            int globalTradeMode) {
        if (id == null || id.isBlank()) {
            return MarketplaceResult.failKey("tc.market.result.zone.id.required", "Zone id is required.");
        }
        if (radius < 0) {
            return MarketplaceResult.failKey("tc.market.result.zone.radius.invalid",
                    "Zone radius must be at least 0 chunks.");
        }
        int fee = Math.max(0, Math.min(100, feePercent));
        MarketZone zone = new MarketZone(
                id.trim().toLowerCase(),
                name == null || name.isBlank() ? id.trim() : name.trim(),
                Math.max(0L, areaId),
                center.x - radius,
                center.x + radius,
                center.y - radius,
                center.y + radius,
                center.z - radius,
                center.z + radius,
                fee,
                MarketZone.normalizeGlobalTradeMode(globalTradeMode),
                now(), 0, "", "");
        try {
            database.upsertZone(zone);
            return MarketplaceResult.okKey("tc.market.result.zone.saved", "Market zone saved: PH_ZONE.",
                    "PH_ZONE", zone.id());
        } catch (SQLException ex) {
            Marketplace.logger().error("Failed to save market zone: " + ex.getMessage());
            return MarketplaceResult.failKey("tc.market.result.zone.save.failed", "Could not save market zone.");
        }
    }

    public MarketplaceResult updateZone(MarketZone zone) {
        if (zone == null || zone.id() == null || zone.id().isBlank()) {
            return MarketplaceResult.failKey("tc.market.result.zone.id.required", "Zone id is required.");
        }
        int fee = Math.max(0, Math.min(100, zone.feePercent()));
        MarketZone updated = new MarketZone(
                zone.id().trim().toLowerCase(),
                zone.name() == null || zone.name().isBlank() ? zone.id().trim() : zone.name().trim(),
                zone.areaId(),
                zone.minChunkX(),
                zone.maxChunkX(),
                zone.minChunkY(),
                zone.maxChunkY(),
                zone.minChunkZ(),
                zone.maxChunkZ(),
                fee,
                zone.globalTradeMode(),
                zone.createdAt(), zone.ownerDbId(), zone.ownerName(), zone.ownerAreaPermission());
        try {
            database.upsertZone(updated);
            return MarketplaceResult.okKey("tc.market.result.zone.saved", "Market zone saved: PH_ZONE.",
                    "PH_ZONE", updated.id());
        } catch (SQLException ex) {
            Marketplace.logger().error("Failed to save market zone: " + ex.getMessage());
            return MarketplaceResult.failKey("tc.market.result.zone.save.failed", "Could not save market zone.");
        }
    }

    public MarketplaceResult deleteZone(String id) {
        if (id == null || id.isBlank()) {
            return MarketplaceResult.failKey("tc.market.result.zone.id.required", "Zone id is required.");
        }
        try {
            MarketplaceDatabase.ZoneDeleteResult result = database.deleteZoneIfEmpty(id.trim().toLowerCase());
            if (!result.deleted()) {
                if (result.activeListings() > 0) {
                    return MarketplaceResult.failKey("tc.market.result.zone.not.empty",
                            "A market can only be dissolved after all listings are gone.");
                }
                return MarketplaceResult.failKey("tc.market.result.zone.not.found",
                        "Market zone not found: PH_ZONE.", "PH_ZONE", id);
            }
            return MarketplaceResult.okKey("tc.market.result.zone.deleted",
                    "Market zone deleted: PH_ZONE.", "PH_ZONE", id);
        } catch (SQLException ex) {
            Marketplace.logger().error("Failed to delete market zone: " + ex.getMessage());
            return MarketplaceResult.failKey("tc.market.result.zone.delete.failed",
                    "Could not delete market zone.");
        }
    }

    public List<MarketZone> listZones() throws SQLException {
        return database.listZones();
    }

    public Optional<MarketZone> currentZone(Player player) throws SQLException {
        Object endpoint = player.getAttribute("oz.marketplace.crier.endpoint");
        if (endpoint instanceof MarketCrier crier) return Optional.of(asEndpointZone(crier));
        Area area = player.getCurrentArea();
        if (area != null && area.getID() > 0L) {
            Optional<MarketZone> areaZone = database.listZones().stream()
                    .filter(zone -> zone.areaId() == area.getID())
                    .min(Comparator.comparing(MarketZone::id));
            if (areaZone.isPresent()) {
                return areaZone;
            }
        }
        Vector3i chunk = player.getChunkPosition();
        return database.listZones().stream()
                .filter(zone -> !zone.isAreaZone())
                .filter(zone -> zone.contains(chunk.x, chunk.y, chunk.z))
                .min(Comparator.comparing(MarketZone::id));
    }

    private MarketZone asEndpointZone(MarketCrier crier) {
        int globalMode = crier.global() && crier.globalTradeEnabled()
                ? MarketZone.GLOBAL_ALLOW : MarketZone.GLOBAL_DENY;
        return new MarketZone(crier.endpointId(), crier.name(), 0L, 0, 0, 0, 0, 0, 0,
                crier.feePercent(), globalMode, crier.createdAt(), crier.ownerDbId(),
                crier.ownerName(), "");
    }

    public MarketplaceResult createPlayerMarket(Player player) {
        if (player == null || player.getDbID() <= 0) {
            return MarketplaceResult.failKey("tc.market.result.player.id.missing",
                    "Player has no database id.");
        }
        if (settings.maxPlayerMarketplaces == 0) {
            return MarketplaceResult.failKey("tc.market.result.player.markets.disabled",
                    "Player-created markets are disabled.");
        }
        Area area = player.getCurrentArea();
        if (area == null || area.getID() <= 0L) {
            return MarketplaceResult.failKey("tc.market.result.area.required",
                    "Stand inside an existing area to create a market.");
        }
        if (!hasAddPlayerPermission(player)) {
            return MarketplaceResult.failKey("tc.market.result.area.permission.required",
                    "You need the area addplayer permission to create a market.");
        }
        try {
            if (database.areaHasMarket(area.getID(), "")) {
                return MarketplaceResult.failKey("tc.market.result.area.already.market",
                        "This area is already linked to a market.");
            }
            if (settings.maxPlayerMarketplaces > 0
                    && database.playerMarketCount(player.getDbID()) + database.playerCrierCount(player.getDbID())
                            >= settings.maxPlayerMarketplaces) {
                return MarketplaceResult.failKey("tc.market.result.player.market.limit",
                        "You reached the player market limit.");
            }
            String permission = permissionToken(area, player.getDbID());
            MarketZone zone = areaZone("player-" + player.getDbID() + "-area-" + area.getID(), area.getName(),
                    area, settings.defaultLocalFeePercent, MarketZone.GLOBAL_DEFAULT, player.getDbID(),
                    player.getName(), permission, now());
            database.upsertZone(zone);
            return MarketplaceResult.okKey("tc.market.result.player.market.created",
                    "Player market created: PH_ZONE.", "PH_ZONE", zone.name());
        } catch (SQLException ex) {
            Marketplace.logger().error("Failed to create player market: " + ex.getMessage());
            return MarketplaceResult.failKey("tc.market.result.player.market.create.failed",
                    "Could not create player market.");
        }
    }

    public boolean canCreatePlayerMarket(Player player) {
        if (player == null || player.getDbID() <= 0 || settings.maxPlayerMarketplaces == 0) return false;
        Area area = player.getCurrentArea();
        if (area == null || area.getID() <= 0L || !hasAddPlayerPermission(player)) return false;
        try {
            return !database.areaHasMarket(area.getID(), "") && (settings.maxPlayerMarketplaces < 0
                    || database.playerMarketCount(player.getDbID()) + database.playerCrierCount(player.getDbID())
                            < settings.maxPlayerMarketplaces);
        } catch (SQLException ex) { return false; }
    }

    public boolean canManageZone(Player player, MarketZone zone) {
        return player != null && zone != null && (player.isAdmin() || zone.ownedBy(player.getDbID()));
    }

    public int repairLostPlayerMarkets() {
        int repairs = 0;
        try {
            List<MarketZone> zones = database.listZones();
            Set<Long> usedAreas = new HashSet<>();
            for (MarketZone zone : zones) if (zone.areaId() > 0L) usedAreas.add(zone.areaId());
            for (MarketZone zone : zones) {
                if (!zone.playerOwned()) continue;
                Area linked = Server.getArea(zone.areaId());
                if (eligibleOwnerArea(linked, zone)) continue;
                Area replacement = nearestEligibleArea(zone, Server.getAllAreas(), usedAreas);
                if (replacement != null) {
                    usedAreas.remove(zone.areaId());
                    usedAreas.add(replacement.getID());
                    MarketZone moved = areaZone(zone.id(), replacement.getName(), replacement, zone.feePercent(),
                            zone.globalTradeMode(), zone.ownerDbId(), zone.ownerName(),
                            permissionToken(replacement, zone.ownerDbId()), zone.createdAt());
                    database.upsertZone(moved);
                    repairs++;
                    Marketplace.logger().warn("Repaired player market " + zone.id() + ": area " + zone.areaId()
                            + " -> " + replacement.getID() + ".");
                    continue;
                }
                MarketZone nearest = zones.stream()
                        .filter(candidate -> !candidate.id().equals(zone.id()))
                        .min(Comparator.comparingLong((MarketZone candidate) -> squaredDistance(zone, candidate))
                                .thenComparing(MarketZone::id))
                        .orElse(null);
                int movedListings = database.relinkListings(zone.id(), nearest == null ? "global" : nearest.id(),
                        nearest == null);
                database.deleteZone(zone.id());
                repairs++;
                Marketplace.logger().warn("Removed lost player market " + zone.id() + " and moved "
                        + movedListings + " listing(s) to " + (nearest == null ? "global" : nearest.id()) + ".");
            }
        } catch (SQLException | RuntimeException ex) {
            Marketplace.logger().error("Failed to repair lost player markets: " + ex.getMessage());
        }
        return repairs;
    }

    public MarketplaceResult createListing(Player seller, String itemName, int itemVariant, int amount, long price,
            String currencyIdentifier, boolean globalListing) {
        return createListing(seller, itemName, itemVariant, amount, price, currencyIdentifier, globalListing, null);
    }

    public MarketplaceResult createWantedListing(Player requester, String itemName, int itemVariant, int amount,
            long offeredPrice, String currencyIdentifier, boolean globalListing) {
        if (!walletAvailable()) {
            return MarketplaceResult.failKey("tc.market.result.wallet.required",
                    "OZ - Wallet is required for this Marketplace action.");
        }
        if (requester == null || requester.getDbID() <= 0 || itemName == null || itemName.isBlank()) {
            return MarketplaceResult.failKey("tc.market.result.requester.item.required",
                    "Requester and item are required.");
        }
        if (amount <= 0 || offeredPrice <= 0 || itemVariant < 0) {
            return MarketplaceResult.failKey("tc.market.result.amount.price.invalid",
                    "Amount and offered price must be greater than 0.");
        }
        try {
            if (database.activeListingCount(requester.getDbID()) >= listingCapacity(requester)) {
                return MarketplaceResult.failKey("tc.market.result.listing.limit",
                        "You reached the active listing limit.");
            }
            Optional<MarketZone> zone = currentZone(requester);
            String currency = listingCurrency(requester, zone, currencyIdentifier);
            MarketplaceResult currencyValidation = validateCurrency(currency);
            if (!currencyValidation.success()) return currencyValidation;
            MarketCrier crier = currentCrier(zone);
            boolean endpointGlobalListing = crier == null ? globalListing : crier.global();
            MarketplaceResult access = validateListingLocation(endpointGlobalListing, zone);
            if (!access.success()) return access;
            MarketplaceResult crierAccess = validateCrierListing(requester, zone, MarketplaceListing.TYPE_WANTED);
            if (!crierAccess.success()) return crierAccess;
            MarketplaceListing listing = new MarketplaceListing(0L, requester.getDbID(), requester.getName(),
                    itemName.trim(), itemVariant, amount, MarketplaceItemState.NEUTRAL, offeredPrice, currency,
                    wantedListingEndpoint(zone, crier), endpointGlobalListing, now(), STATUS_ACTIVE,
                    MarketplaceListing.TYPE_WANTED, amount, 0, offeredPrice);
            long id = database.createListing(listing, expiresAt(now()));
            return id > 0L ? MarketplaceResult.okKey("tc.market.result.wanted.created",
                    "Wanted listing #PH_LISTING created.", "PH_LISTING", String.valueOf(id))
                    : MarketplaceResult.failKey("tc.market.result.wanted.create.failed",
                            "Could not create wanted listing.");
        } catch (SQLException ex) {
            Marketplace.logger().error("Failed to create wanted listing: " + ex.getMessage());
            return MarketplaceResult.failKey("tc.market.result.wanted.create.failed",
                    "Could not create wanted listing.");
        }
    }

    public MarketplaceResult createListing(Player seller, String itemName, int itemVariant, int amount, long price,
            String currencyIdentifier, boolean globalListing, MarketplaceItemState requestedItemState) {
        if (!walletAvailable()) {
            return MarketplaceResult.failKey("tc.market.result.wallet.required",
                    "OZ - Wallet is required for this Marketplace action.");
        }
        if (seller == null || seller.getDbID() <= 0) {
            return MarketplaceResult.failKey("tc.market.result.player.id.missing",
                    "Player has no database id.");
        }
        if (price <= 0 || amount <= 0) {
            return MarketplaceResult.failKey("tc.market.result.amount.price.invalid",
                    "Amount and offered price must be greater than 0.");
        }
        boolean inventoryRemoved = false;
        MarketplaceItemState itemState = null;
        try {
            if (database.activeListingCount(seller.getDbID()) >= listingCapacity(seller)) {
                return MarketplaceResult.failKey("tc.market.result.listing.limit",
                        "You reached the active listing limit.");
            }
            Optional<MarketZone> zone = currentZone(seller);
            String listingCurrency = listingCurrency(seller, zone, currencyIdentifier);
            MarketplaceResult currencyValidation = validateCurrency(listingCurrency);
            if (!currencyValidation.success()) return currencyValidation;
            if (!globalListing && !localTradeEnabledAt(zone)) {
                return MarketplaceResult.failKey("tc.market.result.local.disabled", "Local marketplace listings are disabled.");
            }
            if (!globalListing && zone.isEmpty()) {
                return MarketplaceResult.failKey("tc.market.result.local.zone.required",
                        "You must stand in a market zone to create a local listing.");
            }
            if (globalListing && settings.marketZoneOnlyMode && zone.isEmpty()) {
                return MarketplaceResult.failKey("tc.market.result.global.zone.required",
                        "You must stand in a market zone to create a global listing.");
            }
            if (globalListing && zone.isEmpty() && !settings.globalMarketplaceEnabled) {
                return MarketplaceResult.failKey("tc.market.result.global.disabled",
                        "Global marketplace listings are disabled.");
            }
            if (globalListing && zone.isPresent() && !zone.get().globalTradeAllowed(settings.globalMarketplaceEnabled)) {
                return MarketplaceResult.failKey("tc.market.result.global.not.allowed",
                        "This market zone does not allow global trade.");
            }
            MarketplaceResult crierAccess = validateCrierListing(seller, zone, MarketplaceListing.TYPE_OFFER);
            if (!crierAccess.success()) return crierAccess;
            itemState = requestedItemState == null
                    ? InventoryTransfer.snapshotForSeller(seller, itemName, itemVariant, amount)
                    : requestedItemState;
            if (itemState == null) return MarketplaceResult.failKey("tc.market.result.items.not.matching",
                    "You do not have enough matching items in one item state.");
            MarketplaceResult inventory = InventoryTransfer.removeFromSeller(seller, itemName, itemVariant, amount, itemState);
            if (!inventory.success()) {
                return inventory;
            }
            inventoryRemoved = true;
            MarketplaceListing listing = new MarketplaceListing(
                    0L,
                    seller.getDbID(),
                    seller.getName(),
                    itemName.trim(),
                    itemVariant,
                    amount,
                    itemState,
                    price,
                    listingCurrency,
                    zone.map(MarketZone::id).orElse("global"),
                    globalListing,
                    now(),
                    STATUS_ACTIVE);
            long id = database.createListing(listing, expiresAt(listing.createdAt()));
            if (id <= 0L) {
                MarketplaceResult returned = InventoryTransfer.addToBuyer(seller, itemName, itemVariant, amount, itemState);
                if (!returned.success()) {
                    Marketplace.logger().error("Failed to return inventory after marketplace listing id generation failed.");
                }
                return MarketplaceResult.failKey("tc.market.result.listing.create.failed",
                        "Could not create listing.");
            }
            return MarketplaceResult.okKey("tc.market.result.listing.created",
                    "Listing #PH_LISTING created.", "PH_LISTING", String.valueOf(id));
        } catch (SQLException ex) {
            Marketplace.logger().error("Failed to create listing: " + ex.getMessage());
            if (inventoryRemoved && itemState != null) {
                MarketplaceResult returned = InventoryTransfer.addToBuyer(seller, itemName, itemVariant, amount, itemState);
                if (!returned.success()) {
                    Marketplace.logger().error("Failed to return inventory after marketplace listing creation failed.");
                }
            }
            return MarketplaceResult.failKey("tc.market.result.listing.create.failed",
                    "Could not create listing.");
        }
    }

    /** Retries undelivered offer returns whenever a player logs in; Mail correlation IDs make this idempotent. */
    public void expireDueListings() {
        try {
            for (MarketplaceListing listing : database.expiredActiveListings(now())) {
                if (!database.transitionListingStatus(listing.id(), STATUS_ACTIVE, STATUS_PENDING_EXPIRE)) continue;
                if (listing.wanted()) {
                    database.transitionListingStatus(listing.id(), STATUS_PENDING_EXPIRE, STATUS_CANCELLED);
                    continue;
                }
                Player recipient = Server.getPlayerByDbID(listing.sellerDbId());
                String language = recipient == null ? "en" : recipient.getLanguage();
                I18n translations = I18n.getInstance(Marketplace.name);
                MarketplaceItemState state = listing.itemState();
                MailBridge.BridgeResult delivered = mail.sendAttachmentMail(new MailBridge.PluginAttachmentMailRequest(
                        Marketplace.name, listing.sellerDbId(), listing.sellerName(),
                        translations.get("tc.market.crier.return.subject", language),
                        translations.get("tc.market.crier.return.body", language).replace("PH_CRIER", "Marketplace")
                                .replace("PH_LISTING", String.valueOf(listing.id())),
                        "expired-listing-" + listing.id(), List.of(new MailBridge.PluginAttachment(listing.itemName(),
                                listing.itemVariant(), listing.amount(), state.durability(), state.status(), state.modifier(), state.color()))));
                if (delivered.success()) database.transitionListingStatus(listing.id(), STATUS_PENDING_EXPIRE, STATUS_CANCELLED);
                else releaseListing(listing.id(), STATUS_PENDING_EXPIRE);
            }
        } catch (SQLException ex) { Marketplace.logger().error("Failed to expire Marketplace listings: " + ex.getMessage()); }
    }

    private long expiresAt(long createdAt) {
        if (settings.maxListingLifetimeDays <= 0) return 0L;
        return createdAt + settings.maxListingLifetimeDays * 86_400_000L;
    }

    public MarketplaceResult buy(Player buyer, long listingId) {
        return buy(buyer, listingId, Integer.MAX_VALUE);
    }

    public MarketplaceResult buy(Player buyer, long listingId, int requestedAmount) {
        if (!walletAvailable()) {
            return MarketplaceResult.failKey("tc.market.result.wallet.required",
                    "OZ - Wallet is required for this Marketplace action.");
        }
        boolean listingReserved = false;
        boolean externalTransferCompleted = false;
        try {
            Optional<MarketplaceListing> found = database.findActiveListing(listingId);
            if (found.isEmpty()) {
                return MarketplaceResult.failKey("tc.market.result.listing.not.found", "Listing not found.");
            }
            MarketplaceListing listing = found.get();
            MarketplaceResult validation = validateCurrency(listing.currencyIdentifier());
            if (!validation.success()) return validation;
            if (listing.wanted()) {
                return fulfillWanted(buyer, listing, requestedAmount);
            }
            if (listing.sellerDbId() == buyer.getDbID()) {
                return MarketplaceResult.failKey("tc.market.result.own.listing",
                        "You cannot trade with your own listing.");
            }
            int purchaseAmount = requestedAmount == Integer.MAX_VALUE ? listing.amount() : requestedAmount;
            if (purchaseAmount <= 0 || purchaseAmount > listing.amount()) {
                return MarketplaceResult.failKey("tc.market.result.amount.range",
                        "Amount must be between 1 and PH_AVAILABLE.",
                        "PH_AVAILABLE", String.valueOf(listing.amount()));
            }
            Optional<MarketZone> zone = currentZone(buyer);
            if (!listing.globalListing() && !localTradeEnabledAt(zone)) {
                return MarketplaceResult.failKey("tc.market.result.local.disabled",
                        "Local marketplace listings are disabled.");
            }
            if (!listing.globalListing() && zone.isEmpty()) {
                return MarketplaceResult.failKey("tc.market.result.local.trade.zone.required",
                        "You must stand in the listing's market zone for this local trade.");
            }
            if (listing.globalListing() && settings.marketZoneOnlyMode && zone.isEmpty()) {
                return MarketplaceResult.failKey("tc.market.result.global.trade.zone.required",
                        "You must stand in a market zone for global trading.");
            }
            if (listing.globalListing() && zone.isEmpty() && !settings.globalMarketplaceEnabled) {
                return MarketplaceResult.failKey("tc.market.result.global.disabled",
                        "Global marketplace listings are disabled.");
            }
            if (!listing.globalListing() && !zone.get().id().equals(listing.marketZoneId())) {
                return MarketplaceResult.failKey("tc.market.result.wrong.market.zone",
                        "This local listing belongs to another market zone.");
            }
            if (listing.globalListing() && zone.isPresent()
                    && !zone.get().globalTradeAllowed(settings.globalMarketplaceEnabled)) {
                return MarketplaceResult.failKey("tc.market.result.global.not.allowed",
                        "This market zone does not allow global trade.");
            }
            String feeRecipientAccountId = crierFeeAccount(zone);
            if (!database.transitionListingStatus(listing.id(), STATUS_ACTIVE, STATUS_PENDING_PURCHASE)) {
                return MarketplaceResult.failKey("tc.market.result.listing.unavailable",
                        "Listing is no longer available.");
            }
            listingReserved = true;

            long purchasePrice = partialPrice(listing.price(), listing.amount(), purchaseAmount);
            String paymentCurrency = paymentCurrencyIdentifier(listing.currencyIdentifier());
            WalletBridge.WalletCallResult withdraw = purchasePrice > 0
                    ? wallet.withdraw(buyer.getDbID(), purchasePrice,
                            "Marketplace purchase #" + listing.id(), paymentCurrency, "OZ - Marketplace")
                    : new WalletBridge.WalletCallResult(true, "No item charge.");
            if (!withdraw.success()) {
                releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                return walletFailure(withdraw.message());
            }

            long fee = fee(listing, zone.orElse(null), purchasePrice);
            long sellerPayout = purchasePrice;
            int feeRecipientDbId = zone.filter(MarketZone::playerOwned).map(MarketZone::ownerDbId).orElse(0);
            FeePayment feePayment = chargeFee(buyer.getDbID(), fee, systemAuditText("tc.wallet.market.fee", listing.id()),
                    paymentCurrency, feeRecipientDbId, feeRecipientAccountId,
                    "sale:" + listing.id());
            WalletBridge.WalletCallResult feeWithdraw = feePayment.result();
            if (!feeWithdraw.success()) {
                WalletBridge.WalletCallResult purchaseRefund = wallet.deposit(buyer.getDbID(), purchasePrice,
                        "Marketplace purchase refund #" + listing.id(), paymentCurrency, "OZ - Marketplace");
                logWalletRollbackFailure("buyer purchase refund", listing.id(), purchaseRefund);
                releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                return walletFailure(feeWithdraw.message());
            }
            if (sellerPayout > 0) {
                WalletBridge.WalletCallResult deposit = wallet.deposit(listing.sellerDbId(), sellerPayout,
                        "Marketplace sale #" + listing.id(), paymentCurrency, "OZ - Marketplace");
                if (!deposit.success()) {
                    refundRoutedFee(feePayment, systemAuditText("tc.wallet.market.fee.refund", listing.id()));
                    WalletBridge.WalletCallResult refund = wallet.deposit(buyer.getDbID(),
                            purchasePrice + (feePayment.routedToWorld() ? 0 : fee),
                            "Marketplace refund #" + listing.id(), paymentCurrency, "OZ - Marketplace");
                    logWalletRollbackFailure("buyer refund", listing.id(), refund);
                    releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                    return walletFailure(deposit.message());
                }
            }
            if (fee > 0 && feeRecipientDbId > 0) {
                WalletBridge.WalletCallResult feeDeposit = wallet.deposit(feeRecipientDbId, fee,
                        "Marketplace market tax #" + listing.id(), paymentCurrency, "OZ - Marketplace");
                if (!feeDeposit.success()) {
                    if (sellerPayout > 0) {
                        logWalletRollbackFailure("seller payout rollback", listing.id(),
                                wallet.withdraw(listing.sellerDbId(), sellerPayout,
                                        "Marketplace payout rollback #" + listing.id(),
                                        paymentCurrency, "OZ - Marketplace"));
                    }
                    logWalletRollbackFailure("buyer refund", listing.id(), wallet.deposit(buyer.getDbID(),
                            purchasePrice + fee,
                            "Marketplace refund #" + listing.id(), paymentCurrency, "OZ - Marketplace"));
                    releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                    return walletFailure(feeDeposit.message());
                }
            }
            MarketplaceResult addItem = InventoryTransfer.addToBuyer(buyer, listing.itemName(), listing.itemVariant(),
                    purchaseAmount, listing.itemState());
            if (!addItem.success()) {
                refundRoutedFee(feePayment, systemAuditText("tc.wallet.market.fee.refund", listing.id()));
                if (fee > 0 && feeRecipientDbId > 0) {
                    logWalletRollbackFailure("market tax rollback", listing.id(),
                            wallet.withdraw(feeRecipientDbId, fee, "Marketplace tax rollback #" + listing.id(),
                                    paymentCurrency, "OZ - Marketplace"));
                }
                if (sellerPayout > 0) {
                    WalletBridge.WalletCallResult payoutRollback = wallet.withdraw(listing.sellerDbId(), sellerPayout,
                            "Marketplace payout rollback #" + listing.id(),
                            paymentCurrency, "OZ - Marketplace");
                    logWalletRollbackFailure("seller payout rollback", listing.id(), payoutRollback);
                }
                WalletBridge.WalletCallResult refund = wallet.deposit(buyer.getDbID(),
                        purchasePrice + (feePayment.routedToWorld() ? 0 : fee),
                        "Marketplace refund #" + listing.id(), paymentCurrency, "OZ - Marketplace");
                logWalletRollbackFailure("buyer refund", listing.id(), refund);
                releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                return addItem;
            }
            externalTransferCompleted = true;
            int remainingAmount = listing.amount() - purchaseAmount;
            long remainingPrice = Math.max(0L, listing.price() - purchasePrice);
            boolean completed = database.completePartialSale(new MarketplaceSale(0L, listing.id(),
                    listing.sellerDbId(), buyer.getDbID(),
                    listing.itemName(), listing.itemVariant(), purchaseAmount, listing.itemState(), purchasePrice,
                    listing.currencyIdentifier(), fee, sellerPayout, zone.map(MarketZone::id).orElse("global"), now()),
                    purchaseAmount, remainingAmount, remainingPrice, STATUS_PENDING_PURCHASE, STATUS_SOLD);
            if (!completed) {
                Marketplace.logger().error("Marketplace purchase completed externally but listing was already finalized: "
                        + listing.id());
                return MarketplaceResult.failKey("tc.market.result.admin.review",
                        "The transaction needs administrator review.");
            }
            notifyOnlineSeller(listing, buyer, purchaseAmount, purchasePrice);
            return MarketplaceResult.okKey("tc.market.result.purchased",
                    "Purchased PH_AMOUNT item(s) from listing #PH_LISTING.",
                    "PH_AMOUNT", String.valueOf(purchaseAmount),
                    "PH_LISTING", String.valueOf(listing.id()));
        } catch (SQLException ex) {
            Marketplace.logger().error("Failed to buy listing: " + ex.getMessage());
            if (listingReserved && !externalTransferCompleted) {
                releaseListing(listingId, STATUS_PENDING_PURCHASE);
            }
            return MarketplaceResult.failKey("tc.market.result.purchase.failed",
                    "Could not complete the purchase.");
        }
    }

    private void notifyOnlineSeller(MarketplaceListing listing, Player buyer, int amount, long price) {
        Player seller = Server.getPlayerByDbID(listing.sellerDbId());
        if (seller == null) {
            return;
        }
        String message = I18n.getInstance(Marketplace.name).get("tc.market.seller.sale.notification", seller)
                .replace("PH_AMOUNT", String.valueOf(amount))
                .replace("PH_ITEM", MarketplaceItemNames.listingLabel(listing.itemName(), listing.itemVariant(),
                        seller.getLanguage()))
                .replace("PH_PRICE", String.valueOf(price))
                .replace("PH_CURRENCY", listing.currencyIdentifier())
                .replace("PH_BUYER", buyer.getName());
        seller.sendTextMessage(message);
    }

    public MarketplaceDatabase.CrierDeleteResult dissolveCrier(MarketCrier crier, boolean mailAvailable)
            throws SQLException {
        return new CrierRemovalService(database).remove(crier, mailAvailable, (listing, correlationId) -> {
            Player recipient = Server.getPlayerByDbID(listing.sellerDbId());
            String language = recipient == null ? "en" : recipient.getLanguage();
            I18n translations = I18n.getInstance(Marketplace.name);
            String subject = translations.get("tc.market.crier.return.subject", language);
            String body = translations.get("tc.market.crier.return.body", language)
                    .replace("PH_CRIER", crier.name()).replace("PH_LISTING", String.valueOf(listing.id()));
            MarketplaceItemState state = listing.itemState();
            return mail.sendAttachmentMail(new MailBridge.PluginAttachmentMailRequest(Marketplace.name,
                    listing.sellerDbId(), listing.sellerName(), subject, body, correlationId,
                    List.of(new MailBridge.PluginAttachment(listing.itemName(), listing.itemVariant(), listing.amount(),
                            state.durability(), state.status(), state.modifier(), state.color())))).success();
        });
    }

    public MarketplaceResult cancel(Player seller, long listingId) {
        boolean listingReserved = false;
        try {
            Optional<MarketplaceListing> found = database.findActiveListing(listingId);
            if (found.isEmpty()) {
                return MarketplaceResult.failKey("tc.market.result.listing.not.found", "Listing not found.");
            }
            MarketplaceListing listing = found.get();
            if (listing.sellerDbId() != seller.getDbID()) {
                return MarketplaceResult.failKey("tc.market.result.only.owner.cancel",
                        "Only the listing owner can withdraw it.");
            }
            if (listing.wanted() && listing.fulfilledAmount() > 0) {
                return MarketplaceResult.failKey("tc.market.result.wanted.withdraw.locked",
                        "A wanted listing cannot be withdrawn after its first fulfillment.");
            }
            if (!database.transitionListingStatus(listing.id(), STATUS_ACTIVE, STATUS_PENDING_CANCEL)) {
                return MarketplaceResult.failKey("tc.market.result.listing.unavailable",
                        "Listing is no longer available.");
            }
            listingReserved = true;
            if (listing.offer()) {
                MarketplaceResult returned = InventoryTransfer.addToBuyer(seller, listing.itemName(),
                        listing.itemVariant(), listing.amount(), listing.itemState());
                if (!returned.success()) {
                    releaseListing(listing.id(), STATUS_PENDING_CANCEL);
                    return returned;
                }
            }
            if (!database.transitionListingStatus(listing.id(), STATUS_PENDING_CANCEL, STATUS_CANCELLED)) {
                Marketplace.logger().error("Marketplace cancellation returned inventory but failed to finalize listing: "
                        + listing.id());
                return MarketplaceResult.failKey("tc.market.result.admin.review",
                        "The transaction needs administrator review.");
            }
            return MarketplaceResult.okKey("tc.market.result.listing.cancelled",
                    "Listing #PH_LISTING withdrawn.", "PH_LISTING", String.valueOf(listing.id()));
        } catch (SQLException ex) {
            Marketplace.logger().error("Failed to cancel listing: " + ex.getMessage());
            if (listingReserved) {
                releaseListing(listingId, STATUS_PENDING_CANCEL);
            }
            return MarketplaceResult.failKey("tc.market.result.listing.cancel.failed",
                    "Could not withdraw the listing.");
        }
    }

    public List<MarketplaceListing> listVisibleListings(Player player) throws SQLException {
        return listVisibleListings(player, null);
    }

    public List<MarketplaceListing> listVisibleWantedListings(Player player) throws SQLException {
        return listVisibleListings(player, MarketplaceListing.TYPE_WANTED);
    }

    private List<MarketplaceListing> listVisibleListings(Player player, String listingType) throws SQLException {
        Optional<MarketZone> zone = currentZone(player);
        if (zone.isEmpty()) {
            if (settings.marketZoneOnlyMode || !settings.globalMarketplaceEnabled) {
                return List.of();
            }
            return database.listGlobalListings(listingType);
        }
        MarketCrier crier = currentCrier(zone);
        if (crier != null) {
            return listCrierListings(crier, listingType);
        }
        if (!settings.localMarketplaceEnabled && !settings.globalMarketplaceEnabled) {
            return zone.get().globalTradeAllowed(false) ? database.listGlobalListings(listingType) : List.of();
        }
        boolean allowGlobal = zone.get().globalTradeAllowed(settings.globalMarketplaceEnabled);
        if (!settings.localMarketplaceEnabled) {
            return allowGlobal ? database.listGlobalListings(listingType) : List.of();
        }
        if (!allowGlobal) {
            return database.listActiveListings(zone.get().id(), false, listingType);
        }
        return database.listActiveListings(zone.get().id(), true, listingType);
    }

    public List<MarketplaceListing> listOwnActiveListings(Player player) throws SQLException {
        if (player == null) {
            return List.of();
        }
        return database.listActiveListingsForSeller(player.getDbID());
    }

    public int activeListingLimit(Player player) {
        return player == null ? 0 : listingCapacity(player);
    }

    boolean localTradeEnabledAt(Optional<MarketZone> zone) throws SQLException {
        return settings.localMarketplaceEnabled || currentCrier(zone) != null;
    }

    List<MarketplaceListing> listCrierListings(MarketCrier crier) throws SQLException {
        return listCrierListings(crier, null);
    }

    private List<MarketplaceListing> listCrierListings(MarketCrier crier, String listingType) throws SQLException {
        return database.listActiveListings(crier.endpointId(), crier.global(), listingType);
    }

    public long buyerFee(Player buyer, MarketplaceListing listing) {
        if (buyer == null || listing == null) {
            return 0L;
        }
        try {
            return fee(listing, currentZone(buyer).orElse(null));
        } catch (SQLException ex) {
            Marketplace.logger().warn("Failed to calculate marketplace fee for listing " + listing.id() + ": "
                    + ex.getMessage());
            return fee(listing, null);
        }
    }

    public int buyerFeePercent(Player buyer, MarketplaceListing listing) {
        if (buyer == null || listing == null) {
            return 0;
        }
        try {
            return feePercent(listing, currentZone(buyer).orElse(null));
        } catch (SQLException ex) {
            Marketplace.logger().warn("Failed to calculate marketplace fee percent for listing " + listing.id()
                    + ": " + ex.getMessage());
            return feePercent(listing, null);
        }
    }

    public long defaultCurrencyBalance(Player player) {
        return player == null ? 0L : wallet.balanceDefault(player.getDbID());
    }

    public WalletBridge.BalanceInfo balance(Player player, String currencyIdentifier) {
        return player == null ? new WalletBridge.BalanceInfo(false, 0L)
                : wallet.balance(player.getDbID(), currencyIdentifier);
    }

    public List<MarketplaceSale> listSales(Player seller, int limit) throws SQLException {
        return database.listSalesForSeller(seller.getDbID(), limit);
    }

    public MarketplaceResult hideSale(Player seller, long saleId) {
        if (seller == null || seller.getDbID() <= 0) {
            return MarketplaceResult.failKey("tc.market.result.player.id.missing",
                    "Player has no database id.");
        }
        if (saleId <= 0L) {
            return MarketplaceResult.failKey("tc.market.result.sale.not.found", "Sale not found.");
        }
        try {
            return switch (database.hideSaleForSeller(saleId, seller.getDbID(), now())) {
                case SUCCESS -> MarketplaceResult.okKey("tc.market.result.sale.removed",
                        "Sale removed from your history.");
                case NOT_FOUND -> MarketplaceResult.failKey("tc.market.result.sale.not.found", "Sale not found.");
                case WRONG_SELLER -> MarketplaceResult.failKey("tc.market.result.sale.owner.only",
                        "Only the seller can remove this sale.");
            };
        } catch (SQLException ex) {
            Marketplace.logger().error("Failed to hide marketplace sale: " + ex.getMessage());
            return MarketplaceResult.failKey("tc.market.result.sale.remove.failed",
                    "Could not remove the sale.");
        }
    }

    private long now() {
        return System.currentTimeMillis();
    }

    private MarketplaceResult validateCrierListing(Player player, Optional<MarketZone> zone, String listingType)
            throws SQLException {
        if (zone.isEmpty()) return MarketplaceResult.okKey("tc.market.result.currency.accepted", "Currency accepted.");
        MarketCrier crier = database.findCrierByEndpoint(zone.get().id()).orElse(null);
        if (crier == null || crier.global()) return MarketplaceResult.okKey("tc.market.result.currency.accepted", "Currency accepted.");
        if (crier.factionId() > 0 && (factions == null || factions.factionAccountId(crier.factionId()) == null
                || !wallet.hasSystemAccountApi()))
            return MarketplaceResult.failKey("tc.market.result.wallet.required",
                    "Faction account and Wallet are required at this market crier.");
        if (crier.factionId() == 0 && !crier.sharedListings() && !crier.ownedBy(player.getDbID())) {
            return MarketplaceResult.failKey("tc.market.result.crier.owner.only",
                    "Only the owner may create listings at this market crier.");
        }
        if (database.activeListingCountForEndpoint(crier.endpointId(), listingType) >= crierServiceSlotLimit(crier)) {
            return MarketplaceResult.failKey("tc.market.result.crier.slot.limit",
                    "This market crier has no free listing slots.");
        }
        return MarketplaceResult.okKey("tc.market.result.currency.accepted", "Currency accepted.");
    }

    private int crierServiceSlotLimit(MarketCrier crier) {
        long slots = (long) Math.max(1, crier.level()) * Math.max(1, settings.marketCrierBaseSlots);
        return slots > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) slots;
    }

    private MarketCrier currentCrier(Optional<MarketZone> zone) throws SQLException {
        return zone.isEmpty() ? null : database.findCrierByEndpoint(zone.get().id()).orElse(null);
    }

    static String wantedListingEndpoint(Optional<MarketZone> zone, MarketCrier crier) {
        return crier != null && crier.global() ? "global" : zone.map(MarketZone::id).orElse("global");
    }

    private long fee(MarketplaceListing listing, MarketZone buyerZone) {
        return fee(listing, buyerZone, listing.price());
    }

    private long fee(MarketplaceListing listing, MarketZone buyerZone, long taxablePrice) {
        int percent = feePercent(listing, buyerZone);
        if (percent <= 0) return 0L;
        long percentFee = ceilPercent(taxablePrice, percent);
        long minimumFee = listing.globalListing() ? settings.minimumGlobalFee : settings.minimumLocalFee;
        return Math.max(percentFee, minimumFee);
    }

    private int feePercent(MarketplaceListing listing, MarketZone buyerZone) {
        if (listing.globalListing()) {
            return settings.defaultGlobalFeePercent;
        }
        if (buyerZone == null) {
            return settings.defaultLocalFeePercent;
        }
        return buyerZone.id().equals(listing.marketZoneId())
                ? buyerZone.feePercent()
                : settings.defaultLocalFeePercent;
    }

    private MarketplaceResult validateCurrency(String currencyIdentifier) {
        String effectiveCurrency = currencyIdentifier;
        if (effectiveCurrency == null || effectiveCurrency.isBlank()) {
            return MarketplaceResult.failKey("tc.market.result.wallet.currency.missing",
                    "Wallet default currency is not available.");
        }
        boolean exists = wallet.resolveCurrency(effectiveCurrency) != null;
        return exists
                ? MarketplaceResult.okKey("tc.market.result.currency.accepted", "Currency accepted.")
                : MarketplaceResult.failKey("tc.market.result.currency.unknown",
                        "Unknown Wallet currency: PH_CURRENCY.", "PH_CURRENCY", effectiveCurrency);
    }

    static String paymentCurrencyIdentifier(String listingCurrencyIdentifier, String defaultCurrencyIdentifier) {
        if (listingCurrencyIdentifier != null && !listingCurrencyIdentifier.isBlank()) {
            return listingCurrencyIdentifier.trim().toUpperCase(Locale.ROOT);
        }
        return defaultCurrencyIdentifier == null ? "" : defaultCurrencyIdentifier.trim().toUpperCase(Locale.ROOT);
    }

    private String paymentCurrencyIdentifier(String listingCurrencyIdentifier) {
        return paymentCurrencyIdentifier(listingCurrencyIdentifier, null);
    }

    private void releaseListing(long listingId, String expectedStatus) {
        try {
            if (!database.transitionListingStatus(listingId, expectedStatus, STATUS_ACTIVE)) {
                Marketplace.logger().error("Failed to release marketplace listing " + listingId
                        + " from status " + expectedStatus + ".");
            }
        } catch (SQLException ex) {
            Marketplace.logger().error("Failed to release marketplace listing " + listingId + ": " + ex.getMessage());
        }
    }

    private void logWalletRollbackFailure(String action, long listingId, WalletBridge.WalletCallResult result) {
        if (!result.success()) {
            Marketplace.logger().error("Marketplace " + action + " failed for listing " + listingId + ": "
                    + result.message());
        }
    }

    private MarketplaceResult walletFailure(String detail) {
        Marketplace.logger().warn("Marketplace Wallet operation failed: " + safe(detail));
        if ("Wallet balance is too low for this withdrawal.".equals(detail)
                || "Wallet balance is too low for this transfer.".equals(detail)) {
            return MarketplaceResult.failKey("tc.market.result.wallet.balance.insufficient",
                    "The available balance is too low for this Marketplace payment.");
        }
        return MarketplaceResult.failKey("tc.market.result.wallet.failed.detail",
                "The Wallet transaction failed: PH_REASON", "PH_REASON", safe(detail));
    }

    private MarketplaceResult crierFundsInsufficient() {
        return MarketplaceResult.failKey("tc.market.result.crier.funds.insufficient",
                "This market crier does not have enough funds for that wanted listing.");
    }

    public static long partialPrice(long remainingPrice, int remainingAmount, int requestedAmount) {
        if (remainingPrice <= 0L || remainingAmount <= 0 || requestedAmount <= 0) return 0L;
        if (requestedAmount >= remainingAmount) return remainingPrice;
        long quotient = remainingPrice / remainingAmount;
        long remainder = remainingPrice % remainingAmount;
        return quotient * requestedAmount + (remainder * requestedAmount + remainingAmount - 1L) / remainingAmount;
    }

    public static long ceilPercent(long amount, int percent) {
        if (amount <= 0L || percent <= 0) return 0L;
        long quotient = amount / 100L;
        long remainder = amount % 100L;
        return quotient * percent + (remainder * percent + 99L) / 100L;
    }

    private MarketplaceResult fulfillWanted(Player seller, MarketplaceListing listing, int requestedAmount)
            throws SQLException {
        if (seller == null || seller.getDbID() <= 0) return MarketplaceResult.failKey(
                "tc.market.result.player.id.missing", "Player has no database id.");
        if (listing.sellerDbId() == seller.getDbID()) {
            return MarketplaceResult.failKey("tc.market.result.own.listing",
                    "You cannot trade with your own listing.");
        }
        int amount = requestedAmount == Integer.MAX_VALUE ? listing.amount() : requestedAmount;
        if (amount <= 0 || amount > listing.amount()) {
            return MarketplaceResult.failKey("tc.market.result.amount.range",
                    "Amount must be between 1 and PH_AVAILABLE.",
                    "PH_AVAILABLE", String.valueOf(listing.amount()));
        }
        Optional<MarketZone> zone = currentZone(seller);
        MarketplaceResult access = validateTradeLocation(listing, zone);
        if (!access.success()) return access;
        String feeRecipientAccountId = crierFeeAccount(zone);
        if (mail == null || !mail.canReceiveMail(listing.sellerDbId())) {
            return MarketplaceResult.failKey("tc.market.result.mailbox.full",
                    "The requester's OZ Mail mailbox has no free space.");
        }
        MarketplaceItemState itemState = InventoryTransfer.snapshotForSeller(seller, listing.itemName(),
                listing.itemVariant(), amount);
        if (itemState == null) {
            return MarketplaceResult.failKey("tc.market.result.items.not.matching",
                    "You do not have enough matching items in one item state.");
        }
        long payout = partialPrice(listing.price(), listing.amount(), amount);
        String paymentCurrency = paymentCurrencyIdentifier(listing.currencyIdentifier());
        boolean finalFulfillment = amount == listing.amount();
        long fee = finalFulfillment ? fee(listing, zone.orElse(null), listing.originalPrice()) : 0L;
        String crierPayoutAccountId = crierAccountForEndpoint(listing.marketZoneId());
        boolean crierPayout = !crierPayoutAccountId.isBlank();
        if (crierPayout && !wallet.hasSystemAccountApi()) return crierFundsInsufficient();
        int sellerDbId = seller.getDbID();
        String payoutCorrelation = crierPayout ? "marketplace:wanted:payout:" + listing.id() + ':' + UUID.randomUUID() : "";
        String mailCorrelation = "wanted-" + listing.id() + '-' + (listing.fulfilledAmount() + amount);
        String stage = "RESERVED";
        try {
            if (!database.reserveWantedSettlement(listing.id(), sellerDbId, amount, itemState, payout, fee,
                    paymentCurrency, mailCorrelation, payoutCorrelation)) {
                return MarketplaceResult.failKey("tc.market.result.listing.unavailable",
                        "Listing is no longer available.");
            }
            stage = "INVENTORY_ATTEMPTED";
            database.recordWantedSettlement(listing.id(), stage);
            MarketplaceResult removal = InventoryTransfer.removeWantedFromSeller(seller, listing.itemName(),
                    listing.itemVariant(), amount, itemState);
            if (!removal.success()) {
                database.recordWantedSettlement(listing.id(), "INVENTORY_REJECTED");
                releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                return removal;
            }
            stage = "ITEMS_REMOVED";
            database.recordWantedSettlement(listing.id(), stage);
            boolean requesterDebited = false;
            boolean sellerCredited = false;
            if (crierPayout) {
                stage = "CRIER_PAYOUT_ATTEMPTED";
                database.recordWantedSettlement(listing.id(), stage);
                WalletBridge.WalletTransferCallResult transfer = wallet.transferSystemToPlayerIdempotent(
                        crierPayoutAccountId, sellerDbId, payout, "Marketplace wanted #" + listing.id(),
                        paymentCurrency, "OZ - Marketplace", payoutCorrelation);
                if (!transfer.success()) {
                    if (uncertainWantedPayment(transfer.message())
                            || !restoreWantedSeller(seller, listing, amount, itemState)) {
                        return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
                    }
                    releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                    return crierFundsInsufficient();
                }
            } else if (payout > 0) {
                stage = "REQUESTER_DEBIT_ATTEMPTED";
                database.recordWantedSettlement(listing.id(), stage);
                WalletBridge.WalletCallResult debit = wallet.withdraw(listing.sellerDbId(), payout,
                        "Marketplace wanted #" + listing.id(), paymentCurrency, "OZ - Marketplace");
                if (!debit.success()) {
                    if (uncertainWantedPayment(debit.message()) || !restoreWantedSeller(seller, listing, amount, itemState)) {
                        return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
                    }
                    releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                    return walletFailure(debit.message());
                }
                requesterDebited = true;
            }

            int feeRecipientDbId = zone.filter(MarketZone::playerOwned).map(MarketZone::ownerDbId).orElse(0);
            stage = "REQUESTER_FEE_ATTEMPTED";
            database.recordWantedSettlement(listing.id(), stage);
            FeePayment feePayment = fee > 0
                    ? chargeFee(listing.sellerDbId(), fee, systemAuditText("tc.wallet.market.wanted.fee", listing.id()),
                            paymentCurrency, feeRecipientDbId, feeRecipientAccountId, "wanted:" + listing.id())
                    : FeePayment.none();
            stage = "REQUESTER_FEE_RESULT " + feePayment.correlationId();
            database.recordWantedSettlement(listing.id(), stage);
            if (!feePayment.result().success()) {
                if (uncertainWantedPayment(feePayment.result().message())) {
                    return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
                }
                stage = "FEE_ROLLBACK " + feePayment.correlationId();
                database.recordWantedSettlement(listing.id(), stage);
                if (!rollbackWantedPayout(listing, sellerDbId, payout, paymentCurrency, payoutCorrelation,
                                requesterDebited, false)
                        || !restoreWantedSeller(seller, listing, amount, itemState)) {
                    return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
                }
                releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                return walletFailure(feePayment.result().message());
            }

            if (requesterDebited) {
                stage = "SELLER_CREDIT_ATTEMPTED " + feePayment.correlationId();
                database.recordWantedSettlement(listing.id(), stage);
                WalletBridge.WalletCallResult credit = wallet.deposit(sellerDbId, payout,
                        "Marketplace wanted fulfillment #" + listing.id(), paymentCurrency, "OZ - Marketplace");
                if (!credit.success()) {
                    if (uncertainWantedPayment(credit.message())) {
                        return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
                    }
                    stage = "CREDIT_ROLLBACK " + feePayment.correlationId();
                    database.recordWantedSettlement(listing.id(), stage);
                    if (!rollbackWantedFee(listing, fee, paymentCurrency, feePayment, 0)
                            || !rollbackWantedPayout(listing, sellerDbId, payout, paymentCurrency, "", true, false)
                            || !restoreWantedSeller(seller, listing, amount, itemState)) {
                        return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
                    }
                    releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                    return walletFailure(credit.message());
                }
                sellerCredited = true;
            }

            int creditedTaxRecipient = 0;
            if (fee > 0 && feeRecipientDbId > 0 && !feePayment.routedToWorld()) {
                stage = "MARKET_TAX_ATTEMPTED " + feePayment.correlationId();
                database.recordWantedSettlement(listing.id(), stage);
                WalletBridge.WalletCallResult taxDeposit = wallet.deposit(feeRecipientDbId, fee,
                        "Marketplace wanted market tax #" + listing.id(), paymentCurrency, "OZ - Marketplace");
                if (!taxDeposit.success()) {
                    if (uncertainWantedPayment(taxDeposit.message())) {
                        return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
                    }
                    stage = "TAX_ROLLBACK " + feePayment.correlationId();
                    database.recordWantedSettlement(listing.id(), stage);
                    if (!rollbackWantedFee(listing, fee, paymentCurrency, feePayment, 0)
                            || !rollbackWantedPayout(listing, sellerDbId, payout, paymentCurrency, payoutCorrelation,
                                    requesterDebited, sellerCredited)
                            || !restoreWantedSeller(seller, listing, amount, itemState)) {
                        return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
                    }
                    releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                    return walletFailure(taxDeposit.message());
                }
                creditedTaxRecipient = feeRecipientDbId;
            }
            stage = "MAIL_ATTEMPTED " + feePayment.correlationId();
            database.recordWantedSettlement(listing.id(), stage);
            MailBridge.PluginAttachment attachment = new MailBridge.PluginAttachment(listing.itemName(),
                    listing.itemVariant(), amount, itemState.durability(), itemState.status(), itemState.modifier(),
                    itemState.color());
            Player requester = Server.getPlayerByDbID(listing.sellerDbId());
            I18n translations = I18n.getInstance(Marketplace.name);
            String subject = (requester == null ? translations.get("tc.market.wanted.mail.subject", "en")
                    : translations.get("tc.market.wanted.mail.subject", requester))
                    .replace("PH_LISTING", String.valueOf(listing.id()));
            String body = (requester == null ? translations.get("tc.market.wanted.mail.body", "en")
                    : translations.get("tc.market.wanted.mail.body", requester))
                    .replace("PH_AMOUNT", String.valueOf(amount))
                    .replace("PH_ITEM", MarketplaceItemNames.listingLabel(listing.itemName(), listing.itemVariant(),
                            requester == null ? "en" : requester.getLanguage()))
                    .replace("PH_SELLER", seller.getName());
            MailBridge.BridgeResult mailResult = mail.sendAttachmentMail(new MailBridge.PluginAttachmentMailRequest(
                    Marketplace.name, listing.sellerDbId(), listing.sellerName(), subject, body,
                    mailCorrelation, List.of(attachment)));
            if (!mailResult.success()) {
                if (mailResult.reconciliationRequired() || "MAIL_UNAVAILABLE".equals(mailResult.code())
                        || mailResult.code().isBlank()) {
                    return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
                }
                stage = "MAIL_REJECTED_ROLLBACK " + feePayment.correlationId();
                database.recordWantedSettlement(listing.id(), stage);
                if (!rollbackWantedFee(listing, fee, paymentCurrency, feePayment, creditedTaxRecipient)
                        || !rollbackWantedPayout(listing, sellerDbId, payout, paymentCurrency, payoutCorrelation,
                                requesterDebited, sellerCredited)
                        || !restoreWantedSeller(seller, listing, amount, itemState)) {
                    return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
                }
                releaseListing(listing.id(), STATUS_PENDING_PURCHASE);
                return MarketplaceResult.failKey("tc.market.result.mail.delivery.failed",
                        "OZ Mail could not deliver the wanted items (PH_CODE).",
                        "PH_CODE", mailResult.code());
            }
            stage = "MAIL_DELIVERED";
            database.recordWantedSettlement(listing.id(), stage);
            int remainingAmount = listing.amount() - amount;
            long remainingPrice = Math.max(0L, listing.price() - payout);
            boolean completed = database.completePartialSale(new MarketplaceSale(0L, listing.id(), seller.getDbID(),
                    listing.sellerDbId(), listing.itemName(), listing.itemVariant(), amount, itemState, payout,
                    listing.currencyIdentifier(), fee, payout, zone.map(MarketZone::id).orElse("global"), now()),
                    amount, remainingAmount, remainingPrice, STATUS_PENDING_PURCHASE, STATUS_SOLD);
            if (!completed) {
                return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
            }
            return MarketplaceResult.okKey("tc.market.result.wanted.sold",
                    "Sold PH_AMOUNT item(s) to wanted listing #PH_LISTING.",
                    "PH_AMOUNT", String.valueOf(amount),
                    "PH_LISTING", String.valueOf(listing.id()));
        } catch (SQLException | RuntimeException ex) {
            Marketplace.logger().error("Wanted settlement failed for listing " + listing.id() + ": " + ex.getMessage());
            return wantedNeedsReview(listing.id(), sellerDbId, amount, mailCorrelation, payoutCorrelation, stage);
        }
    }

    private static boolean uncertainWantedPayment(String message) {
        return message == null || message.isBlank() || "Wallet transaction failed.".equals(message)
                || "Wallet transfer failed.".equals(message) || "Wallet database is not available.".equals(message);
    }

    private MarketplaceResult wantedNeedsReview(long listingId, int sellerDbId, int amount, String mailCorrelation,
            String payoutCorrelation, String stage) {
        Marketplace.logger().error("Wanted fulfillment pending review for listing " + listingId
                + ", seller DB ID " + sellerDbId + ", amount " + amount + ", Mail correlation " + mailCorrelation
                + ", Wallet correlation " + payoutCorrelation + ", stage " + stage + ".");
        return MarketplaceResult.failKey("tc.market.result.admin.review", "The transaction needs administrator review.");
    }

    boolean rollbackWantedPayout(MarketplaceListing listing, int sellerDbId, long payout, String currency,
            String payoutCorrelation, boolean requesterDebited, boolean sellerCredited) {
        if (!payoutCorrelation.isBlank()) {
            return wallet.reverseAccountTransferIdempotent(payoutCorrelation, payoutCorrelation + ":refund",
                    "Marketplace wanted payout refund #" + listing.id(), "OZ - Marketplace").success();
        }
        if (sellerCredited && !wallet.withdraw(sellerDbId, payout, "Marketplace wanted payout rollback #" + listing.id(),
                currency, "OZ - Marketplace").success()) {
            return false;
        }
        return !requesterDebited || wallet.deposit(listing.sellerDbId(), payout,
                "Marketplace wanted refund #" + listing.id(), currency, "OZ - Marketplace").success();
    }

    private boolean rollbackWantedFee(MarketplaceListing listing, long fee, String currency, FeePayment payment,
            int creditedTaxRecipient) {
        if (fee <= 0) return true;
        if (payment.routedToWorld()) {
            return wallet.reverseAccountTransferIdempotent(payment.correlationId(), payment.correlationId() + ":refund",
                    systemAuditText("tc.wallet.market.wanted.fee.refund", listing.id()), "OZ - Marketplace").success();
        }
        if (creditedTaxRecipient > 0 && !wallet.withdraw(creditedTaxRecipient, fee,
                "Marketplace wanted tax rollback #" + listing.id(), currency, "OZ - Marketplace").success()) {
            return false;
        }
        return wallet.deposit(listing.sellerDbId(), fee, "Marketplace wanted fee refund #" + listing.id(),
                currency, "OZ - Marketplace").success();
    }

    /** Routes personal market-crier fees directly into its Wallet system account. */
    private FeePayment chargeFee(int payerDbId, long fee, String reason, String currencyIdentifier,
            int playerFeeRecipientDbId, String systemFeeRecipientAccountId, String operationId) {
        if (fee <= 0) return FeePayment.none();
        if (!systemFeeRecipientAccountId.isBlank() && !wallet.hasSystemAccountApi())
            return new FeePayment(new WalletBridge.WalletCallResult(false, "Wallet system accounts are unavailable."),
                    "", false);
        if (!systemFeeRecipientAccountId.isBlank() && wallet.hasSystemAccountApi()) {
            String correlation = "marketplace:fee:" + operationId + ":" + UUID.randomUUID();
            WalletBridge.WalletTransferCallResult transfer = wallet.transferPlayerToSystemIdempotent(payerDbId,
                    systemFeeRecipientAccountId, fee, reason, currencyIdentifier, "OZ - Marketplace", correlation);
            return new FeePayment(new WalletBridge.WalletCallResult(transfer.success(), transfer.message()),
                    correlation, true);
        }
        if (playerFeeRecipientDbId <= 0 && wallet.hasSystemAccountApi()) {
            String correlation = "marketplace:fee:" + operationId + ":" + UUID.randomUUID();
            WalletBridge.WalletTransferCallResult transfer = wallet.transferPlayerToWorldIdempotent(payerDbId, fee,
                    reason, currencyIdentifier, "OZ - Marketplace", correlation);
            return new FeePayment(new WalletBridge.WalletCallResult(transfer.success(), transfer.message()),
                    correlation, true);
        }
        return new FeePayment(wallet.withdraw(payerDbId, fee, reason, currencyIdentifier, "OZ - Marketplace"),
                "", false);
    }

    private String systemAuditText(String key, long listingId) {
        return I18n.getInstance(Marketplace.name).get(key, wallet.walletAuditLanguage())
                .replace("PH_LISTING", String.valueOf(listingId));
    }

    private void refundRoutedFee(FeePayment payment, String reason) {
        if (!payment.routedToWorld()) return;
        WalletBridge.WalletTransferCallResult reversal = wallet.reverseAccountTransferIdempotent(
                payment.correlationId(), payment.correlationId() + ":refund", reason, "OZ - Marketplace");
        if (!reversal.success()) {
            Marketplace.logger().error("Marketplace world-fee refund failed: " + reversal.message());
        }
    }

    private String crierFeeAccount(Optional<MarketZone> zone) throws SQLException {
        if (zone.isEmpty()) return "";
        MarketCrier crier = database.findCrierByEndpoint(zone.get().id()).orElse(null);
        if (crier == null) return "";
        if (crier.factionId() > 0) {
            String account = factions == null ? null : factions.factionAccountId(crier.factionId());
            if (account == null || account.isBlank()) throw new SQLException("Faction account unavailable for crier " + crier.npcId());
            return account;
        }
        return crier.personal() ? crier.accountId() : "";
    }

    private String crierAccountForEndpoint(String endpointId) throws SQLException {
        MarketCrier crier = database.findCrierByEndpoint(endpointId).orElse(null);
        return crier != null && crier.personal() ? crier.accountId() : "";
    }

    private record FeePayment(WalletBridge.WalletCallResult result, String correlationId, boolean routedToWorld) {
        private static FeePayment none() {
            return new FeePayment(new WalletBridge.WalletCallResult(true, "No fee."), "", false);
        }
    }

    private boolean restoreWantedSeller(Player seller, MarketplaceListing listing, int amount,
            MarketplaceItemState itemState) {
        MarketplaceResult restore = InventoryTransfer.addToBuyer(seller, listing.itemName(), listing.itemVariant(),
                amount, itemState);
        if (!restore.success()) {
            Marketplace.logger().error("Failed to restore wanted-listing inventory for " + listing.id() + ".");
        }
        return restore.success();
    }

    private MarketplaceResult validateListingLocation(boolean globalListing, Optional<MarketZone> zone) throws SQLException {
        if (!globalListing && !localTradeEnabledAt(zone)) {
            return MarketplaceResult.failKey("tc.market.result.local.disabled",
                    "Local marketplace listings are disabled.");
        }
        if (!globalListing && zone.isEmpty()) {
            return MarketplaceResult.failKey("tc.market.result.local.zone.required",
                    "You must stand in a market zone to create a local listing.");
        }
        if (globalListing && settings.marketZoneOnlyMode && zone.isEmpty()) {
            return MarketplaceResult.failKey("tc.market.result.global.zone.required",
                    "You must stand in a market zone to create a global listing.");
        }
        if (globalListing && zone.isEmpty() && !settings.globalMarketplaceEnabled) {
            return MarketplaceResult.failKey("tc.market.result.global.disabled",
                    "Global marketplace listings are disabled.");
        }
        if (globalListing && zone.isPresent() && !zone.get().globalTradeAllowed(settings.globalMarketplaceEnabled)) {
            return MarketplaceResult.failKey("tc.market.result.global.not.allowed",
                    "This market zone does not allow global trade.");
        }
        return MarketplaceResult.okKey("tc.market.result.location.accepted", "Listing location accepted.");
    }

    private MarketplaceResult validateTradeLocation(MarketplaceListing listing, Optional<MarketZone> zone) {
        if (!listing.globalListing() && zone.isEmpty()) {
            return MarketplaceResult.failKey("tc.market.result.local.trade.zone.required",
                    "You must stand in the listing's market zone for this local trade.");
        }
        if (!listing.globalListing() && !zone.get().id().equals(listing.marketZoneId())) {
            return MarketplaceResult.failKey("tc.market.result.wrong.market.zone",
                    "This local listing belongs to another market zone.");
        }
        if (listing.globalListing() && settings.marketZoneOnlyMode && zone.isEmpty()) {
            return MarketplaceResult.failKey("tc.market.result.global.trade.zone.required",
                    "You must stand in a market zone for global trading.");
        }
        if (listing.globalListing() && zone.isPresent()
                && !zone.get().globalTradeAllowed(settings.globalMarketplaceEnabled)) {
            return MarketplaceResult.failKey("tc.market.result.global.not.allowed",
                    "This market zone does not allow global trade.");
        }
        return MarketplaceResult.okKey("tc.market.result.location.accepted", "Listing location accepted.");
    }

    private boolean hasAddPlayerPermission(Player player) {
        return Boolean.TRUE.equals(player.getPermissionValue("area_addplayer", true));
    }

    private int listingCapacity(Player player) {
        double capacity = settings.maxListingsPerPlayer * MarketplacePlayerPreferences.capacityFactor(player);
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1, Math.floor(capacity)));
    }

    private String permissionToken(Area area, int ownerDbId) {
        String explicit = area.getPlayerPermission(ownerDbId);
        return explicit == null || explicit.isBlank() ? "@default:" + safe(area.getDefaultPermission()) : explicit;
    }

    private boolean eligibleOwnerArea(Area area, MarketZone zone) {
        if (area == null || !area.isValid()) return false;
        String permission = zone.ownerAreaPermission();
        if (permission != null && permission.startsWith("@default:")) {
            return permission.substring("@default:".length()).equals(safe(area.getDefaultPermission()))
                    && (area.getPlayerPermission(zone.ownerDbId()) == null
                            || area.getPlayerPermission(zone.ownerDbId()).isBlank());
        }
        return permission != null && permission.equals(area.getPlayerPermission(zone.ownerDbId()));
    }

    private Area nearestEligibleArea(MarketZone zone, Area[] areas, Set<Long> usedAreas) {
        if (areas == null) return null;
        Area best = null;
        long bestDistance = Long.MAX_VALUE;
        for (Area area : areas) {
            if (area == null || area.getID() <= 0L || usedAreas.contains(area.getID())) continue;
            MarketZone candidate = new MarketZone("", "", area.getID(), area.getStartChunkPosition().x,
                    area.getEndChunkPosition().x, area.getStartChunkPosition().y, area.getEndChunkPosition().y,
                    area.getStartChunkPosition().z, area.getEndChunkPosition().z, 0, MarketZone.GLOBAL_DEFAULT, 0L,
                    zone.ownerDbId(), zone.ownerName(), zone.ownerAreaPermission());
            if (!eligibleOwnerArea(area, candidate)) continue;
            long distance = squaredDistance(zone, candidate);
            if (distance < bestDistance || (distance == bestDistance && best != null && area.getID() < best.getID())) {
                best = area;
                bestDistance = distance;
            }
        }
        return best;
    }

    private MarketZone areaZone(String id, String name, Area area, int feePercent, int globalMode, int ownerDbId,
            String ownerName, String ownerPermission, long createdAt) {
        Vector3i start = area.getStartChunkPosition();
        Vector3i end = area.getEndChunkPosition();
        return new MarketZone(id, name == null || name.isBlank() ? id : name, area.getID(),
                Math.min(start.x, end.x), Math.max(start.x, end.x),
                Math.min(start.y, end.y), Math.max(start.y, end.y),
                Math.min(start.z, end.z), Math.max(start.z, end.z), Math.max(0, Math.min(100, feePercent)),
                MarketZone.normalizeGlobalTradeMode(globalMode), createdAt, ownerDbId, safe(ownerName),
                safe(ownerPermission));
    }

    private long squaredDistance(MarketZone first, MarketZone second) {
        long dx = ((long) first.minChunkX() + first.maxChunkX()) - ((long) second.minChunkX() + second.maxChunkX());
        long dy = ((long) first.minChunkY() + first.maxChunkY()) - ((long) second.minChunkY() + second.maxChunkY());
        long dz = ((long) first.minChunkZ() + first.maxChunkZ()) - ((long) second.minChunkZ() + second.maxChunkZ());
        return dx * dx + dy * dy + dz * dz;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
