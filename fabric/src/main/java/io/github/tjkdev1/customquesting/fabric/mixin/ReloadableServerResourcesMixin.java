package io.github.tjkdev1.customquesting.fabric.mixin;

import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.tjkdev1.customquesting.fabric.CustomQuestingFabric;
import java.util.List;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Fabric API's ResourceManagerHelper.registerReloadListener would add the listener, but the mod has no runtime
// dependency on Fabric API, and adding one needs the owner's approval; see docs/CODE_STYLE.md#dependencies. Every
// data pack load, at server start and on /reload, runs the listeners this method returns.
@Mixin(ReloadableServerResources.class)
abstract class ReloadableServerResourcesMixin {
    // The handler is package-private because Error Prone reports private methods that nothing in Java calls.
    @ModifyReturnValue(method = "listeners", at = @At("RETURN"))
    List<PreparableReloadListener> customquesting$addQuestFiles(List<PreparableReloadListener> listeners) {
        return ImmutableList.<PreparableReloadListener>builder()
                .addAll(listeners)
                .add(CustomQuestingFabric.QUEST_FILES)
                .build();
    }
}
