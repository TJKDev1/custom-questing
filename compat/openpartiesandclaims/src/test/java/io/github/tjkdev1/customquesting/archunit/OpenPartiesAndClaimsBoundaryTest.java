package io.github.tjkdev1.customquesting.archunit;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;

@AnalyzeClasses(locations = ModuleClasses.class)
class OpenPartiesAndClaimsBoundaryTest {
    @ArchTest
    static final ArchTests boundaries = ArchTests.in(BoundaryRules.class);
}
