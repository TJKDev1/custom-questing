package io.github.tjkdev1.customquesting.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PlatformTest {
    @Test
    void lookupFailsLoudlyWithoutServiceProvider() {
        ExceptionInInitializerError error =
                assertThrows(ExceptionInInitializerError.class, () -> Platform.CURRENT.loaderName());
        IllegalStateException cause = assertInstanceOf(IllegalStateException.class, error.getCause());
        assertEquals("No io.github.tjkdev1.customquesting.platform.Platform in META-INF/services", cause.getMessage());
    }
}
