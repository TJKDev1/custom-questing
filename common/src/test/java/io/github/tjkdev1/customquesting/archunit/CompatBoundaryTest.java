package io.github.tjkdev1.customquesting.archunit;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;

class CompatBoundaryTest {
    @Test
    void classOutsideCompatModuleThatUsesTheModFails() {
        assertThrows(
                AssertionError.class,
                () -> BoundaryRules.onlyCompatModuleUses("concurrent", "java.util.concurrent..")
                        .check(new ClassFileImporter().importClasses(Leak.class)));
    }

    private static final class Leak {
        private final ConcurrentHashMap<String, String> values = new ConcurrentHashMap<>();

        @Override
        public String toString() {
            return values.toString();
        }
    }
}
