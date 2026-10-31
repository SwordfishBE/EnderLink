package net.enderlink.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModrinthUpdateCheckerTest {
    @Test
    void filtersUsingRawSnapshotId() {
        String response = """
            [{"version_number":"1.2.1","date_published":"2026-10-31T00:00:00Z",
              "version_type":"release","loaders":["fabric"],"game_versions":["26.4-snapshot-6"]},
             {"version_number":"2.0.0","date_published":"2026-11-01T00:00:00Z",
              "version_type":"release","loaders":["fabric"],"game_versions":["26.3"]}]
            """;
        assertEquals("1.2.1", ModrinthUpdateChecker.extractLatestVersion(response, "26.4-snapshot-6").orElseThrow());
        assertTrue(ModrinthUpdateChecker.extractLatestVersion(response, "26.4-alpha.6").isEmpty());
    }
}
