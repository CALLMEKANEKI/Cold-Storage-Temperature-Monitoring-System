package com.coldstorage.client.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class HttpDashboardApiAlertsPathTest {

    @Test
    void sendsStatusFilterSoResolvedAlertsAreNotReturned() {
        assertEquals("/alerts?page=1&size=100&status=ACTIVE%2CACKNOWLEDGED",
            HttpDashboardApi.alertsPath("ACTIVE,ACKNOWLEDGED", null, null, null, null, 1, 100));
    }

    @Test
    void omitsEmptyFilters() {
        assertEquals("/alerts?page=2&size=20",
            HttpDashboardApi.alertsPath(null, "", " ", null, null, 2, 20));
    }

    @Test
    void includesAllFilters() {
        assertEquals("/alerts?page=1&size=50&status=RESOLVED&type=HIGH_TEMP&sensorId=S-001"
                + "&from=2026-12-27T00%3A00%3A00Z&to=2026-12-28T00%3A00%3A00Z",
            HttpDashboardApi.alertsPath("RESOLVED", "HIGH_TEMP", "S-001",
                Instant.parse("2026-12-27T00:00:00Z"), Instant.parse("2026-12-28T00:00:00Z"), 1, 50));
    }
}
