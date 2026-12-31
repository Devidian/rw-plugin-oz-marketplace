package de.omegazirkel.risingworld.marketplace;

import static org.junit.Assert.*;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.junit.Test;

public class CrierPositionTest {
    @Test public void failedSavePreservesLastTransformAtWorldPrecision() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            var database = new MarketplaceDatabase(connection);
            var original = new MarketplaceDatabase.CrierLocation(100000.001, 12, -42, 0, 0, 0, 1);
            var saved = new MarketplaceDatabase.CrierLocation(100000.002, 13, -43, .5f, .5f, -.5f, .5f);
            database.upsertCrierLocation("one", original);
            database.upsertCrierLocation("one", saved);
            try (var statement = connection.createStatement()) {
                statement.execute("PRAGMA query_only=ON");
                try {
                    database.upsertCrierLocation("one", original);
                    fail("Read-only database must reject save");
                } catch (SQLException expected) {
                    assertNotNull(expected.getMessage());
                }
            }
            assertEquals(saved, database.findCrierLocation("one").orElseThrow());
            assertTrue(database.findCrierLocation("two").isEmpty());
        }
    }
}
