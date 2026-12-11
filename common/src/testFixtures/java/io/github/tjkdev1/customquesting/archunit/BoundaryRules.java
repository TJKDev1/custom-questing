package io.github.tjkdev1.customquesting.archunit;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;
import java.util.Map;

public final class BoundaryRules {
    // The packages of each mod that has a module in compat/<modid>/, whose classes are in
    // io.github.tjkdev1.customquesting.compat.<modid>. A new module adds its mod here.
    private static final Map<String, List<String>> MOD_PACKAGES = Map.of(
            "examplemod", List.of("io.github.tjkdev1.examplemod.."),
            "argonauts", List.of("earth.terrarium.argonauts.."),
            "ftbteams", List.of("dev.ftb.mods.ftbteams.."),
            "openpartiesandclaims", List.of("xaero.pac.."),
            "kubejs", List.of("dev.latvian.mods.kubejs..", "dev.latvian.mods.rhino.."));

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

    @ArchTest
    public static void onlyCompatModulesUseTheirMod(JavaClasses classes) {
        MOD_PACKAGES.forEach((modId, packages) ->
                onlyCompatModuleUses(modId, packages.toArray(String[]::new)).check(classes));
    }

    public static ArchRule onlyCompatModuleUses(String modId, String... modPackages) {
        return noClasses()
                .that()
                .resideOutsideOfPackage("io.github.tjkdev1.customquesting.compat." + modId + "..")
                .and()
                .resideOutsideOfPackages(modPackages)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(modPackages)
                .allowEmptyShould(true)
                .because(
                        "a missing optional mod must never cause NoClassDefFoundError; see docs/CODE_STYLE.md#boundaries");
    }

    @ArchTest
    public static final ArchRule onlyCompatClassesNameCompatClasses = noClasses()
            .that()
            .resideOutsideOfPackage("io.github.tjkdev1.customquesting..compat.*..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("io.github.tjkdev1.customquesting..compat.*..")
            .because("the core loads a compat module by name after checking its mod is present; see"
                    + " docs/CODE_STYLE.md#boundaries");

    @ArchTest
    public static final ArchRule onlyItsCompatModuleUsesFabricPermissionsApi = noClasses()
            .that()
            .resideOutsideOfPackage("io.github.tjkdev1.customquesting..compat.fabricpermissionsapi..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("me.lucko.fabric.api.permissions..")
            .because("fabric-permissions-api is optional; see docs/CODE_STYLE.md#boundaries");

    private BoundaryRules() {}
}
