package io.github.tjkdev1.customquesting.compat.openpartiesandclaims;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tjkdev1.customquesting.compat.Integrations;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OpenPartiesAndClaimsIntegrationTest {
    @Test
    void coreFindsAndRegistersTheModule() {
        assertEquals(
                List.of("openpartiesandclaims"),
                Integrations.load(Map.of("openpartiesandclaims", "0.34.1"), String::compareTo));
    }
}
