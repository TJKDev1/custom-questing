package io.github.tjkdev1.customquesting.archunit;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

public final class BoundaryRules {
    @ArchTest
    public static final ArchRule onlyRenderClassesUseGuiGraphics = noClasses()
            .that()
            .resideOutsideOfPackage("..client.render..")
            .should()
            .dependOnClassesThat()
            .haveFullyQualifiedName("net.minecraft.client.gui.GuiGraphics")
            .because("the port to 26.x rewrites one drawing layer; see docs/CODE_STYLE.md#porting");

    @ArchTest
    public static final ArchRule onlyClientClassesUseClientClasses = noClasses()
            .that()
            .resideOutsideOfPackage("..client..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("io.github.tjkdev1.customquesting..client..")
            .because("dedicated servers must never load client classes; see docs/CODE_STYLE.md#boundaries");

    private BoundaryRules() {}
}
