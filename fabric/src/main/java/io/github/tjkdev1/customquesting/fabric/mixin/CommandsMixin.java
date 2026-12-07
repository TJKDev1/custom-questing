package io.github.tjkdev1.customquesting.fabric.mixin;

import io.github.tjkdev1.customquesting.fabric.CustomQuestingFabric;
import io.github.tjkdev1.customquesting.pack.QuestReloadCommand;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Fabric API's CommandRegistrationCallback would register the command, but the mod has no runtime dependency on
// Fabric API, and adding one needs the owner's approval; see docs/CODE_STYLE.md#dependencies. Vanilla registers its
// own commands in this constructor, which runs on every data pack load.
@Mixin(Commands.class)
abstract class CommandsMixin {
    // The handler is package-private because Error Prone reports private methods that nothing in Java calls.
    @Inject(method = "<init>", at = @At("TAIL"))
    void customquesting$registerCommands(
            Commands.CommandSelection selection, CommandBuildContext context, CallbackInfo callback) {
        QuestReloadCommand.register(((Commands) (Object) this).getDispatcher(), CustomQuestingFabric.QUEST_FILES);
    }
}
