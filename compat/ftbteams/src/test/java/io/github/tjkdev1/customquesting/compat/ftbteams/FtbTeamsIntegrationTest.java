package io.github.tjkdev1.customquesting.compat.ftbteams;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tjkdev1.customquesting.compat.Integrations;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FtbTeamsIntegrationTest {
    @Test
    void coreFindsAndRegistersTheModule() {
        assertEquals(List.of("ftbteams"), Integrations.load(Map.of("ftbteams", "2101.1.12"), String::compareTo));
    }
}
