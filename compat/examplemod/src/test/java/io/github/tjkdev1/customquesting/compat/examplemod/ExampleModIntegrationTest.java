package io.github.tjkdev1.customquesting.compat.examplemod;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tjkdev1.customquesting.compat.Integrations;
import io.github.tjkdev1.examplemod.ExampleModApi;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExampleModIntegrationTest {
    @Test
    void coreFindsAndRegistersTheModule() {
        int listeners = ExampleModApi.listeners();

        assertEquals(List.of("examplemod"), Integrations.load(Map.of("examplemod", "1.5"), String::compareTo));
        assertEquals(listeners + 1, ExampleModApi.listeners());
    }
}
