package de.omegazirkel.risingworld.marketplace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class MarketplaceTechnicalNamesTest {
    @Test
    public void usesActualGameCatalogKeysForStoredAndObjectKitNames() {
        for (String id : new String[] { "technical_waterdrops", "technicalwaterdrops",
                "object.technical_waterdrops.name", "object.technicalwaterdrops.name" }) {
            assertEquals("Technische Wassertropfen", MarketplaceItemNames.localizedTechnicalObject(id, "de",
                    (language, key) -> {
                        assertEquals("de", language);
                        assertEquals("object.technicalwaterdrops.name", key);
                        return "Technische Wassertropfen";
                    }));
        }
        assertEquals("Technischer Rauch", MarketplaceItemNames.localizedTechnicalObject("technical_smoke", "de",
                (language, key) -> {
                    assertEquals("object.technicalsmoke.name", key);
                    return "Technischer Rauch";
                }));
        assertEquals("Technical Smoke", MarketplaceItemNames.localizedTechnicalObject("technical_smoke", "en",
                (language, key) -> {
                    assertEquals("en", language);
                    return "Technical Smoke";
                }));
    }

    @Test
    public void leavesUnknownAndMissingTranslationsToTheExistingFallback() {
        assertNull(MarketplaceItemNames.localizedTechnicalObject("technical_block", "de",
                (language, key) -> { throw new AssertionError("Unexpected translation lookup"); }));
        assertNull(MarketplaceItemNames.localizedTechnicalObject("technical_smoke", "de", (language, key) -> key));
        assertNull(MarketplaceItemNames.localizedTechnicalObject("technical_smoke", "de", (language, key) -> null));
    }
}
