package com.coldstorage.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;

class SimulatorConfigTest {

    @Test
    void usesDefaultsWhenNothingIsGiven() {
        SimulatorConfig config = SimulatorConfig.parse(new String[0], Map.of());
        assertEquals(new SimulatorConfig("localhost", 9000, 5, 1, 2000), config);
    }

    @Test
    void readsHostAndPortFromEnvironment() {
        SimulatorConfig config = SimulatorConfig.parse(new String[0],
                Map.of("SERVER_HOST", "192.168.1.10", "SERVER_PORT", "9100"));
        assertEquals("192.168.1.10", config.host());
        assertEquals(9100, config.port());
    }

    @Test
    void commandLineOverridesEnvironment() {
        SimulatorConfig config = SimulatorConfig.parse(
                new String[] {"--host", "10.0.0.5", "--port", "9200", "--sensors", "50", "--start", "6", "--interval-ms", "500"},
                Map.of("SERVER_HOST", "192.168.1.10", "SERVER_PORT", "9100"));
        assertEquals(new SimulatorConfig("10.0.0.5", 9200, 50, 6, 500), config);
    }

    @Test
    void rejectsInvalidValues() {
        Map<String, String> noEnv = Map.of();
        assertThrows(IllegalArgumentException.class, () -> SimulatorConfig.parse(new String[] {"--port", "70000"}, noEnv));
        assertThrows(IllegalArgumentException.class, () -> SimulatorConfig.parse(new String[] {"--port", "abc"}, noEnv));
        assertThrows(IllegalArgumentException.class, () -> SimulatorConfig.parse(new String[] {"--sensors", "0"}, noEnv));
        assertThrows(IllegalArgumentException.class, () -> SimulatorConfig.parse(new String[] {"--start", "0"}, noEnv));
        assertThrows(IllegalArgumentException.class, () -> SimulatorConfig.parse(new String[] {"--interval-ms", "99"}, noEnv));
        assertThrows(IllegalArgumentException.class,
                () -> SimulatorConfig.parse(new String[] {"--start", "998", "--sensors", "5"}, noEnv));
        assertThrows(IllegalArgumentException.class, () -> SimulatorConfig.parse(new String[] {"--bogus"}, noEnv));
        assertThrows(IllegalArgumentException.class, () -> SimulatorConfig.parse(new String[] {"--host"}, noEnv));
        assertThrows(IllegalArgumentException.class, () -> SimulatorConfig.parse(new String[] {"--host", " "}, noEnv));
    }

    @Test
    void acceptsTheLastAllowedSensor() {
        SimulatorConfig config = SimulatorConfig.parse(new String[] {"--start", "995", "--sensors", "5"}, Map.of());
        assertEquals(995, config.start());
    }

    @Test
    void sensorIdsAndTokensFollowSeedConvention() {
        assertEquals("S-001", SensorIds.format(1));
        assertEquals("S-055", SensorIds.format(55));
        assertEquals("demo-token-s007", SensorIds.token(7));
        assertEquals("S-001", SensorIds.normalize("1"));
        assertEquals("S-012", SensorIds.normalize("s-12"));
        assertEquals("S-003", SensorIds.normalize(" S-003 "));
        assertEquals(null, SensorIds.normalize("xyz"));
        assertEquals(null, SensorIds.normalize(null));
    }

    @Test
    void backupSensorsHaveTheirOwnIdsAndTokens() {
        assertEquals("S-001B", SensorIds.formatBackup(1));
        assertEquals("demo-token-s001b", SensorIds.tokenBackup(1));
        assertEquals("S-002B", SensorIds.normalize("2b"));
        assertEquals("S-012B", SensorIds.normalize("s-12B"));
        assertEquals("S-002", SensorIds.normalize("2"));
    }

    @Test
    void backupOptionIsOffByDefaultAndSwitchedOnByTheFlag() {
        assertEquals(false, SimulatorConfig.parse(new String[] {}, Map.of()).backup());
        assertEquals(true, SimulatorConfig.parse(new String[] {"--backup"}, Map.of()).backup());
    }

    @Test
    void hostCanBeAListOfBackupServers() {
        SimulatorConfig config = SimulatorConfig.parse(new String[] {"--host", "a,b:9001"}, Map.of());
        assertEquals(2, config.endpoints().size());
        assertEquals(9001, config.endpoints().get(1).port());
    }
}
