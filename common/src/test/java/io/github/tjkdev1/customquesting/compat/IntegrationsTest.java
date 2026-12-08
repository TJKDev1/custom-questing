package io.github.tjkdev1.customquesting.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class IntegrationsTest {
    private static final List<String> EVENTS = new ArrayList<>();

    @BeforeEach
    void clearEvents() {
        EVENTS.clear();
    }

    @Test
    void presentModInRangeRegisters() {
        assertEquals(List.of("recorded"), Integrations.load(Map.of("recorded", "1.0"), String::compareTo));
        assertEquals(List.of("recorded constructed", "recorded registered"), EVENTS);
    }

    @Test
    void absentModsDescriptorIsNeverLoaded() {
        assertEquals(List.of(), Integrations.load(Map.of(), String::compareTo));
        assertEquals(List.of(), EVENTS);
    }

    @Test
    void modWithoutDescriptorIsIgnored() {
        assertEquals(List.of(), Integrations.load(Map.of("minecraft", "1.21.1"), String::compareTo));
    }

    @Test
    void versionBelowMinimumIsSkipped() {
        assertEquals(List.of(), Integrations.load(Map.of("recorded", "0.9"), String::compareTo));
        assertEquals(List.of("recorded constructed"), EVENTS);
    }

    @Test
    void maximumVersionIsExcluded() {
        assertEquals(List.of(), Integrations.load(Map.of("recorded", "2.0"), String::compareTo));
        assertEquals(List.of("recorded constructed"), EVENTS);
    }

    @Test
    void failingRegisterDisablesOnlyItsModule() {
        assertEquals(
                List.of("recorded"), Integrations.load(Map.of("failing", "1.0", "recorded", "1.0"), String::compareTo));
    }

    @Test
    void descriptorThatFailsToLoadDisablesOnlyItsModule() {
        assertEquals(
                List.of("recorded"),
                Integrations.load(Map.of("unloadable", "1.0", "recorded", "1.0"), String::compareTo));
    }

    public static final class Recorded implements Integration {
        public Recorded() {
            EVENTS.add("recorded constructed");
        }

        @Override
        public String minVersion() {
            return "1.0";
        }

        @Override
        public String maxVersion() {
            return "2.0";
        }

        @Override
        public void register() {
            EVENTS.add("recorded registered");
        }
    }

    public static final class Failing implements Integration {
        @Override
        public String minVersion() {
            return "1.0";
        }

        @Override
        public String maxVersion() {
            return "2.0";
        }

        @Override
        public void register() {
            throw new IllegalStateException("thrown on purpose by a test");
        }
    }

    public static final class Absent implements Integration {
        public Absent() {
            EVENTS.add("absent constructed");
        }

        @Override
        public String minVersion() {
            return "1.0";
        }

        @Override
        public String maxVersion() {
            return "2.0";
        }

        @Override
        public void register() {
            EVENTS.add("absent registered");
        }
    }

    // Its initializer fails, as a descriptor does when the mod is missing a class it uses.
    public static final class Unloadable implements Integration {
        private static final String MIN_VERSION = fail();

        private static String fail() {
            throw new NoClassDefFoundError("thrown on purpose by a test");
        }

        @Override
        public String minVersion() {
            return MIN_VERSION;
        }

        @Override
        public String maxVersion() {
            return "2.0";
        }

        @Override
        public void register() {}
    }
}
