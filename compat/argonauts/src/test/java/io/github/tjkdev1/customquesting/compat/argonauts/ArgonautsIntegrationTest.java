package io.github.tjkdev1.customquesting.compat.argonauts;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tjkdev1.customquesting.compat.Integrations;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ArgonautsIntegrationTest {
    @Test
    void coreFindsAndRegistersTheModule() {
        assertEquals(List.of("argonauts"), Integrations.load(Map.of("argonauts", "2.0.0"), String::compareTo));
    }
}
