package io.github.tjkdev1.customquesting.archunit;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.Arrays;
import java.util.stream.Stream;

// Run on main classes only: tests of API types depend on JUnit by design.
public final class ApiRules {
    static final String[] ALLOWED_LIBRARIES = {
        "java..",
        "net.minecraft..",
        "com.mojang..",
        "org.jspecify..",
        "org.jetbrains.annotations",
        "it.unimi.dsi.fastutil..",
        "org.slf4j.."
    };

    private static final String API = "io.github.tjkdev1.customquesting..api..";

    @ArchTest
    public static final ArchRule apiUsesOnlyApiAndAllowedLibraries = classes()
            .that()
            .resideInAPackage(API)
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage(Stream.concat(Stream.of(API), Arrays.stream(ALLOWED_LIBRARIES))
                    .toArray(String[]::new))
            .allowEmptyShould(true)
            .because("addons compile against ..api.. alone; see docs/CODE_STYLE.md#boundaries");

    private ApiRules() {}
}
