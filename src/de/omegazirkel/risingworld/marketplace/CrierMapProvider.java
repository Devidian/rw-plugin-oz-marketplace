package de.omegazirkel.risingworld.marketplace;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import de.omegazirkel.risingworld.Marketplace;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.bridge.MapLayers;
import de.omegazirkel.risingworld.tools.bridge.MapLayers.*;
import net.risingworld.api.World;
import net.risingworld.api.objects.Player;

/** Read-only per-viewer snapshot. No listing access or changes to the active trading endpoint. */
public final class CrierMapProvider implements Provider {
    private static final String LAYER = "criers";
    private final MarketplaceDatabase database;
    private final I18n translations;
    private final WalletBridge wallet;
    private final MarketplaceService service;

    private CrierMapProvider(Marketplace owner, MarketplaceDatabase database, I18n translations,
            MarketplaceService service) {
        this.service = service;
        this.database = database;
        this.translations = translations;
        wallet = new WalletBridge(owner);
    }

    public static AutoCloseable register(Marketplace owner, MarketplaceDatabase database, I18n translations,
            MarketplaceService service) {
        return MapLayers.register(owner, "marketplace", new CrierMapProvider(owner, database, translations, service));
    }

    @Override public List<Layer> layers(Player viewer) {
        return List.of(new Layer(LAYER, translations.get("tc.market.map.layer", viewer), Visibility.ALWAYS_VISIBLE));
    }

    @Override public List<Element> elements(Player viewer, String layer, Viewport view) {
        if (viewer == null || !LAYER.equals(layer)) return List.of();
        List<Element> result = new ArrayList<>();
        int viewerId = viewer.getDbID();
        Function<String, String> label = key -> translations.get("tc.market.map." + key, viewer);
        try {
            for (MarketCrier crier : database.listCriers()) {
                var npc = World.getNpc(crier.npcId());
                if (npc == null) continue;
                var position = npc.getPosition();
                if (position == null || !inside(view, position.x, position.z)) continue;
                String currency = crier.ownedBy(viewerId) ? service.crierCurrency(crier) : null;
                String text = tooltip(crier, viewerId, label, account -> balance(account, currency));
                result.add(new Element("crier-" + crier.npcId(), new Point(position.x, position.z),
                        0x45DCEAFF, null, text, false));
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("Cannot list market criers", failure);
        }
        return result;
    }

    private String balance(String account, String currency) {
        if (currency == null || currency.isBlank()) return null;
        return wallet.systemAccountBalances(account).stream()
                .filter(b -> currency.equalsIgnoreCase(b.currencyIdentifier()))
                .map(b -> b.balance() + " " + clean(currency)).findFirst().orElse(null);
    }

    static boolean inside(Viewport view, double x, double z) {
        return x >= view.minX() && x < view.maxX() && z >= view.minZ() && z < view.maxZ();
    }

    static String tooltip(MarketCrier crier, int viewerId, Function<String, String> label,
            Function<String, String> balance) {
        String owner = crier.global() ? "System" : clean(crier.ownerName());
        String text = clean(crier.name()) + "\n" + label.apply("owner") + ": " + (owner.isBlank() ? "—" : owner);
        if (!crier.ownedBy(viewerId)) return text;
        String amount = balance.apply(crier.accountId());
        return amount == null ? text : text + "\n" + label.apply("balance") + ": " + amount;
    }

    private static String clean(String value) {
        return value.replaceAll("[<>\\p{Cntrl}]", " ").trim();
    }
}
