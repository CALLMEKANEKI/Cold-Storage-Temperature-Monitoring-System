package com.coldstorage.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.coldstorage.client.model.Alert;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AlertBadgeModelTest {

    private static Alert alert(long id, Alert.Status status) {
        return new Alert(id, "S-001", Alert.Type.HIGH_TEMP, Alert.Severity.WARNING, status,
            "m", "r", -10.0, -15.0, Instant.parse("2026-12-30T08:00:00Z"), null, null, null);
    }

    @Test
    void countsOnlyActiveAlerts() {
        AlertBadgeModel model = new AlertBadgeModel();
        model.replace(List.of(alert(1, Alert.Status.ACTIVE), alert(2, Alert.Status.ACKNOWLEDGED)));
        assertEquals(1, model.count());
    }

    @Test
    void newRealtimeAlertIsReportedOnceAndRaisesTheCount() {
        AlertBadgeModel model = new AlertBadgeModel();
        assertTrue(model.onRaised(alert(5, Alert.Status.ACTIVE)));
        assertEquals(1, model.count());
        assertFalse(model.onRaised(alert(5, Alert.Status.ACTIVE)), "trùng id không thông báo lại");
        assertEquals(1, model.count());
    }

    @Test
    void alertsLoadedOnConnectDoNotTriggerPush() {
        AlertBadgeModel model = new AlertBadgeModel();
        model.replace(List.of(alert(7, Alert.Status.ACTIVE)));
        assertFalse(model.onRaised(alert(7, Alert.Status.ACTIVE)));
        assertEquals(1, model.count());
    }

    @Test
    void acknowledgingOrResolvingClearsTheBadge() {
        AlertBadgeModel model = new AlertBadgeModel();
        model.onRaised(alert(1, Alert.Status.ACTIVE));
        model.onRaised(alert(2, Alert.Status.ACTIVE));
        model.onUpdated(alert(1, Alert.Status.ACKNOWLEDGED));
        assertEquals(1, model.count());
        model.onUpdated(alert(2, Alert.Status.RESOLVED));
        assertEquals(0, model.count());
    }
}
