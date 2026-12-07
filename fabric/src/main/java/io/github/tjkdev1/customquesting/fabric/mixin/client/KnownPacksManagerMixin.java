package io.github.tjkdev1.customquesting.fabric.mixin.client;

import com.google.common.collect.ImmutableSet;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.tjkdev1.customquesting.fabric.mixin.PackRepositoryAccessor;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import net.minecraft.client.multiplayer.KnownPacksManager;
import net.minecraft.server.packs.repository.PackRepository;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// The client decodes a server's known packs with the vanilla data in this repository. The quest pack is required, so
// selecting the known packs would add the client's own folder on top of that data. NeoForge leaves it out through
// AddPackFindersEvent.isTrusted; Fabric API has no equivalent. The repository comes from the static
// ServerPacksSource.createVanillaTrustedRepository, whose handler Mixin would require to be private, so this changes
// the repository where the constructor receives it.
@Mixin(KnownPacksManager.class)
abstract class KnownPacksManagerMixin {
    // The handler is package-private because Error Prone reports private methods that nothing in Java calls.
    @ModifyExpressionValue(
            method = "<init>",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/server/packs/repository/ServerPacksSource;"
                                    + "createVanillaTrustedRepository()"
                                    + "Lnet/minecraft/server/packs/repository/PackRepository;"))
    PackRepository customquesting$removeQuestPack(PackRepository repository) {
        PackRepositoryAccessor sources = (PackRepositoryAccessor) repository;
        sources.customquesting$setSources(sources.customquesting$sources().stream()
                .filter(source -> !(source instanceof QuestPackSource))
                .collect(ImmutableSet.toImmutableSet()));
        return repository;
    }
}
