package io.github.tjkdev1.customquesting.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ServiceLookupTest {
    @Test
    void missingProviderFailsLoudly() {
        IllegalStateException error =
                assertThrows(IllegalStateException.class, () -> ServiceLookup.required(null, Platform.class));
        assertEquals("No io.github.tjkdev1.customquesting.platform.Platform in META-INF/services", error.getMessage());
    }

    @Test
    void presentProviderIsReturned() {
        assertEquals("provider", ServiceLookup.required("provider", CharSequence.class));
    }
}
