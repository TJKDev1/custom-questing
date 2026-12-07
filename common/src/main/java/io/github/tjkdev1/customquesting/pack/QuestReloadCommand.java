package io.github.tjkdev1.customquesting.pack;

import com.mojang.brigadier.CommandDispatcher;
import io.github.tjkdev1.customquesting.CustomQuesting;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

// /customquesting reload: the spike's quest-only reload. Milestone 1 replaces it with the editors' reload call.
public final class QuestReloadCommand {
    private QuestReloadCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, QuestFiles files) {
        dispatcher.register(Commands.literal(CustomQuesting.MOD_ID)
                .then(Commands.literal("reload")
                        .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(context -> reload(context.getSource(), files))));
    }

    private static int reload(CommandSourceStack source, QuestFiles files) {
        long start = System.nanoTime();
        int changed = files.reloadChanged(source.getServer().getResourceManager());
        String millis = String.format(Locale.ROOT, "%.1f", (System.nanoTime() - start) / 1e6);
        String key =
                changed == 1 ? "customquesting.command.reload.success.one" : "customquesting.command.reload.success";
        source.sendSuccess(() -> Component.translatable(key, changed, millis), true);
        return changed;
    }
}
