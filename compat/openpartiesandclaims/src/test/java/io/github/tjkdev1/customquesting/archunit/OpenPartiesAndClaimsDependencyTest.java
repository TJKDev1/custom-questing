package io.github.tjkdev1.customquesting.archunit;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;

@AnalyzeClasses(locations = MainClasses.class)
class OpenPartiesAndClaimsDependencyTest {
    @ArchTest
    static final ArchTests api = ArchTests.in(ApiRules.class);
}
