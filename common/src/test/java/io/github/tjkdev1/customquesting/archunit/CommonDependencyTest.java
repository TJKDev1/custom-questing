package io.github.tjkdev1.customquesting.archunit;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;
import java.util.Set;
import java.util.stream.Collectors;

@AnalyzeClasses(locations = MainClasses.class)
class CommonDependencyTest {
    @ArchTest
    static final ArchTests api = ArchTests.in(ApiRules.class);

    // Allowing common's own classes by name, not by package, also rejects common-exp classes in the same packages.
    @ArchTest
    static void commonUsesOnlyItselfAndAllowedLibraries(JavaClasses classes) {
        Set<String> common = classes.stream().map(JavaClass::getName).collect(Collectors.toSet());
        // An array of a common type, such as an enum's values(), counts as that type.
        DescribedPredicate<JavaClass> inCommon = DescribedPredicate.describe(
                "are in common",
                target -> common.contains(target.getBaseComponentType().getName()));
        classes()
                .should()
                .onlyDependOnClassesThat(inCommon.or(resideInAnyPackage(ApiRules.ALLOWED_LIBRARIES)))
                .because("common runs on every loader and never sees common-exp; see docs/CODE_STYLE.md#boundaries")
                .check(classes);
    }
}
