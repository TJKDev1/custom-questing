package io.github.tjkdev1.customquesting.compat.kubejs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tjkdev1.customquesting.compat.Integrations;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class KubeJsIntegrationTest {
    @Test
    void coreFindsAndRegistersTheModule() {
        assertEquals(List.of("kubejs"), Integrations.load(Map.of("kubejs", "2101.7.2-build.381"), String::compareTo));
    }
}
