package de.omegazirkel.risingworld.marketplace;

import static org.junit.Assert.*;
import org.junit.Test;
import de.omegazirkel.risingworld.tools.bridge.MapLayers.Viewport;

public class CrierMapProviderTest {
    private MarketCrier crier(boolean global, int faction) {
        return new MarketCrier(17, "secret", "<Jane>\n", 5, "Ada", global, false, false, 1, false, 0, 5, faction);
    }

    @Test public void onlyPersonalOwnerReadsWallet() {
        var personal = crier(false, 0);
        assertEquals("Jane\nowner: Ada\nbalance: 0 OZ", CrierMapProvider.tooltip(personal, 5, k -> k, account -> {
            assertEquals("market-crier::17", account);
            return "0 OZ";
        }));
        assertEquals("Jane\nowner: Ada", CrierMapProvider.tooltip(personal, 5, k -> k, account -> null));
        for (MarketCrier c : new MarketCrier[]{personal, crier(true, 0), crier(false, 3)}) {
            String text = CrierMapProvider.tooltip(c, c.personal() ? 6 : 5, k -> k, account -> {
                throw new AssertionError("Unauthorized balance read");
            });
            assertEquals("Jane\nowner: " + (c.global() ? "System" : "Ada"), text);
        }
    }

    @Test public void locationUsesHalfOpenViewport() {
        var view = new Viewport(-5, -10, 5, 10, 1);
        assertTrue(CrierMapProvider.inside(view, -5, -10));
        assertFalse(CrierMapProvider.inside(view, 5, 0));
        assertFalse(CrierMapProvider.inside(view, 0, 10));
        assertFalse(CrierMapProvider.inside(view, Double.NaN, 0));
    }
}
