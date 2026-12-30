package com.coldstorage.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class EndpointTest {
    @Test
    void singleHostUsesTheDefaultPort() {
        assertEquals(List.of(new Endpoint("192.168.10.2", 9000)), Endpoint.parseList("192.168.10.2", 9000));
    }

    @Test
    void backupListKeepsPriorityOrderAndPerEntryPorts() {
        assertEquals(
                List.of(new Endpoint("a", 9000), new Endpoint("b", 9001)),
                Endpoint.parseList(" a , b:9001 ", 9000));
    }

    @Test
    void invalidEntriesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Endpoint.parseList("a:xyz", 9000));
        assertThrows(IllegalArgumentException.class, () -> Endpoint.parseList("a:70000", 9000));
        assertThrows(IllegalArgumentException.class, () -> Endpoint.parseList(" , ", 9000));
    }
}
