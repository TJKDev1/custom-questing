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

    // The vanilla packages are the ones Loom marks client-only in the 1.21.1 merged jar, because the server jar lacks
    // them. The Fabric API packages are those of its modules with "environment": "client". A mixin's @Mixin target is
    // a dependency too, so a mixin on a client class has to live under ..client.. as well.
    @ArchTest
    public static final ArchRule onlyClientClassesUseGameClientClasses = noClasses()
            .that()
            .resideOutsideOfPackage("..client..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "net.minecraft.client..",
                    "net.minecraft.realms..",
                    "com.mojang.blaze3d..",
                    "com.mojang.realmsclient..",
                    "net.neoforged.neoforge.client..",
                    "net.fabricmc.fabric..client..",
                    "net.fabricmc.fabric.api.blockrenderlayer..",
                    "net.fabricmc.fabric.api.renderer..")
            .because("dedicated servers don't have these classes; see docs/CODE_STYLE.md#boundaries");

    private BoundaryRules() {}
}
