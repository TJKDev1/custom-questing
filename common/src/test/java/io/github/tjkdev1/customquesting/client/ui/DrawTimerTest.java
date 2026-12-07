package io.github.tjkdev1.customquesting.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DrawTimerTest {
    private static final long SECOND = 1_000_000_000L;

    @Test
    void reportsTheAverageOfEachOneSecondWindow() {
        DrawTimer timer = new DrawTimer(5 * SECOND);

        assertFalse(timer.record(30_000, 5 * SECOND + 1));
        assertFalse(timer.record(50_000, 6 * SECOND - 1));
        assertTrue(timer.record(40_000, 6 * SECOND));
        assertEquals(40, timer.averageMicros());

        assertFalse(timer.record(10_000, 7 * SECOND - 1));
        assertTrue(timer.record(20_000, 7 * SECOND));
        assertEquals(15, timer.averageMicros());
    }
}
