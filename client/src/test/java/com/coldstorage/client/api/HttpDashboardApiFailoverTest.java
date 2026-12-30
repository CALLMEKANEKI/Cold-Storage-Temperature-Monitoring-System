package com.coldstorage.client.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.coldstorage.client.config.ServerAddress;
import java.net.ConnectException;
import java.util.List;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;

class HttpDashboardApiFailoverTest {
    @Test
    void connectionRefusedCountsAsConnectionFailure() {
        assertTrue(HttpDashboardApi.isConnectionFailure(new CompletionException(new ConnectException("refused"))));
    }

    @Test
    void httpErrorFromServerIsNotAConnectionFailure() {
        assertFalse(HttpDashboardApi.isConnectionFailure(
            new CompletionException(new IllegalStateException("HTTP 403: forbidden"))));
    }

    @Test
    void startsOnTheFirstServerOfTheList() {
        var api = new HttpDashboardApi(ServerAddress.parseList("10.0.0.1:8080,10.0.0.2:8080"));
        assertEquals("10.0.0.1:8080", api.activeServerLabel());
    }

    @Test
    void requestMovesToTheBackupServerWhenThePrimaryIsDown() {
        // Cổng 1 và 2 đều không có ai nghe nên bị từ chối ngay, cuối cùng báo lỗi; server đang dùng phải đã
        // chuyển từ địa chỉ đầu sang địa chỉ kế tiếp (và chỉ thử mỗi địa chỉ một lần cho mỗi request).
        var api = new HttpDashboardApi(List.of(ServerAddress.parse("127.0.0.1:1"), ServerAddress.parse("127.0.0.1:2")));
        assertThrows(Exception.class, () -> api.sensors().join());
        assertEquals("127.0.0.1:2", api.activeServerLabel());
    }

    @Test
    void emptyListIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new HttpDashboardApi(List.<ServerAddress>of()));
    }
}
