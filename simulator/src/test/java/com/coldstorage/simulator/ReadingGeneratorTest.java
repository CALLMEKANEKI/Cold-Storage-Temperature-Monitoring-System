package com.coldstorage.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ReadingGeneratorTest {

    private static final Instant NOW = Instant.parse("2026-12-21T08:30:00Z");

    @Test
    void freezerStaysAroundMinusTwenty() {
        ReadingGenerator generator = ReadingGenerator.forSensor(1, new Random(1));
        for (int i = 0; i < 5000; i++) {
            Reading reading = generator.next(NOW);
            // biên dao động 1.0 cộng thêm tối đa 0.4 khi cửa mở
            assertTrue(reading.temperature() >= -21.0 && reading.temperature() <= -18.6,
                    "nhiệt độ ngoài dải: " + reading.temperature());
            assertTrue(reading.humidity() >= 50.0 && reading.humidity() <= 80.0);
        }
    }

    @Test
    void sensorsFourAndFiveAreChillers() {
        for (int number : new int[] {4, 5}) {
            ReadingGenerator generator = ReadingGenerator.forSensor(number, new Random(2));
            for (int i = 0; i < 2000; i++) {
                double t = generator.next(NOW).temperature();
                assertTrue(t >= 3.0 && t <= 5.4, "kho mát ngoài dải: " + t);
            }
        }
    }

    @Test
    void sensorsAboveFiveAreFreezersAgain() {
        ReadingGenerator generator = ReadingGenerator.forSensor(6, new Random(3));
        assertTrue(generator.next(NOW).temperature() < -15.0);
    }

    @Test
    void heatRaisesTemperatureOnlyUntilTheDeadline() {
        ReadingGenerator generator = ReadingGenerator.forSensor(1, new Random(4));
        generator.heat(8.0, NOW.plusSeconds(10));
        for (int i = 0; i < 50; i++) {
            assertTrue(generator.next(NOW.plusSeconds(5)).temperature() > -14.0, "đang tăng nhiệt mà vẫn thấp");
        }
        for (int i = 0; i < 50; i++) {
            assertTrue(generator.next(NOW.plusSeconds(11)).temperature() < -17.0, "hết hạn mà vẫn cao");
        }
    }

    @Test
    void spikeAppliesExactlyOnce() {
        ReadingGenerator generator = ReadingGenerator.forSensor(1, new Random(5));
        generator.spike(15.0);
        assertTrue(generator.next(NOW).temperature() > -8.0);
        assertTrue(generator.next(NOW).temperature() < -17.0);
    }

    @Test
    void doorStaysClosedUnlessOpenedOnPurpose() {
        ReadingGenerator generator = ReadingGenerator.forSensor(1, new Random(6));
        for (int i = 0; i < 2_000; i++) {
            assertFalse(generator.next(NOW).doorOpen());
        }
    }

    @Test
    void doorIsOpenOnlyUntilTheGivenTime() {
        ReadingGenerator generator = ReadingGenerator.forSensor(1, new Random(6));
        generator.openDoor(NOW.plusSeconds(10));
        assertTrue(generator.next(NOW).doorOpen());
        assertTrue(generator.next(NOW.plusSeconds(9)).doorOpen());
        assertFalse(generator.next(NOW.plusSeconds(10)).doorOpen());
    }

    @Test
    void forcedHumidityIsReportedOnlyForTheGivenTime() {
        ReadingGenerator generator = ReadingGenerator.forSensor(1, new Random(6));
        generator.forceHumidity(95.0, NOW.plusSeconds(10));
        assertEquals(95.0, generator.next(NOW).humidity(), 1e-9);
        assertEquals(95.0, generator.next(NOW.plusSeconds(9)).humidity(), 1e-9);
        assertTrue(generator.next(NOW.plusSeconds(10)).humidity() <= 80.0);
    }

    @Test
    void valuesAreRoundedToTwoDecimals() {
        ReadingGenerator generator = ReadingGenerator.forSensor(1, new Random(7));
        for (int i = 0; i < 200; i++) {
            Reading reading = generator.next(NOW);
            assertEquals(reading.temperature(), Math.round(reading.temperature() * 100.0) / 100.0, 1e-9);
            assertEquals(reading.humidity(), Math.round(reading.humidity() * 100.0) / 100.0, 1e-9);
        }
    }
}
