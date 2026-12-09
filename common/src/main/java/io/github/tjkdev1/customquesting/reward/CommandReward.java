package io.github.tjkdev1.customquesting.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.RewardType;
import java.util.List;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public record CommandReward(String command) implements Reward {
    public static final RewardType<CommandReward> TYPE = new RewardType<>(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "command"),
            Fields.required(
                            "command",
                            Codec.STRING.validate(command -> command.isEmpty()
                                    ? DataResult.error(() -> "The command is empty")
                                    : DataResult.success(command)))
                    .xmap(CommandReward::new, CommandReward::command),
            false,
            List.of());

    private static final Logger LOGGER = LoggerFactory.getLogger(CommandReward.class);
    // The level of command blocks and functions: enough for /give, /effect and /tp, not for /op or /stop. Editing
    // books needs the same level; see docs/EDITORS.md#security.
    private static final int PERMISSION_LEVEL = 2;

    // Runs as the server, at the player's position and rotation, with @s the player. Output is dropped unless the
    // command fails.
    @Override
    public void give(ServerPlayer player, ResourceLocation quest) {
        MinecraftServer server = player.server;
        CommandSourceStack source = server.createCommandSourceStack()
                .withSource(new FailureLog(quest, command))
                .withPermission(PERMISSION_LEVEL)
                .withLevel(player.serverLevel())
                .withPosition(player.position())
                .withRotation(player.getRotationVector())
                .withEntity(player);
        server.getCommands().performPrefixedCommand(source, command);
    }

    private record FailureLog(ResourceLocation quest, String command) implements CommandSource {
        @Override
        public void sendSystemMessage(Component message) {
            LOGGER.warn("A command reward of quest {} failed: /{}: {}", quest, command, message.getString());
        }

        @Override
        public boolean acceptsSuccess() {
            return false;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }
    }
}
