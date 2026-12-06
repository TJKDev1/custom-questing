package io.github.tjkdev1.customquesting.fabric.mixin;

import com.google.common.collect.ImmutableSet;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Fabric API for 1.21.1 adds packs only from inside a mod jar, through
// ResourceManagerHelper.registerBuiltinResourcePack,
// and has no way to add a RepositorySource. Vanilla copies the constructor's sources into an immutable set, so this
// replaces the set, as Fabric API's own ResourcePackManagerMixin does. Every repository gets the quest pack: the data
// packs of each world, the client's resource packs, and the vanilla-only one the create-world screen loads a new
// world's first session from. KnownPacksManagerMixin takes it out of the client's known-pack repository.
@Mixin(PackRepository.class)
abstract class PackRepositoryMixin {
    // The handler is package-private because Error Prone reports private methods that nothing in Java calls.
    @Inject(method = "<init>", at = @At("RETURN"))
    void customquesting$addQuestPack(RepositorySource[] arguments, CallbackInfo callback) {
        PackRepositoryAccessor repository = (PackRepositoryAccessor) this;
        repository.customquesting$setSources(ImmutableSet.<RepositorySource>builder()
                .addAll(repository.customquesting$sources())
                .add(new QuestPackSource(FabricLoader.getInstance().getConfigDir()))
                .build());
    }
}
