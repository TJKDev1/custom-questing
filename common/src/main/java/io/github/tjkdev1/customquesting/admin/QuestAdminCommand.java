package io.github.tjkdev1.customquesting.admin;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import io.github.tjkdev1.customquesting.progress.PlayerClaims;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.progress.RewardKey;
import io.github.tjkdev1.customquesting.progress.TeamProgress;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.QuestState;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// /customquesting complete|reset|inspect player <player>|team <team> [<quest>]. A player target acts on the player's
// team.
public final class QuestAdminCommand {
    private static final DynamicCommandExceptionType UNKNOWN_QUEST = new DynamicCommandExceptionType(
            id -> Component.translatable("customquesting.command.unknown_quest", String.valueOf(id)));

    private QuestAdminCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, Supplier<QuestIndex> index) {
        dispatcher.register(Commands.literal(CustomQuesting.MOD_ID)
                .then(action(
                        "complete",
                        (builder, target) ->
                                builder.then(quest(index).executes(context -> complete(context, index.get(), target)))))
                .then(action(
                        "reset",
                        (builder, target) ->
                                builder.then(quest(index).executes(context -> reset(context, index.get(), target)))))
                .then(action(
                        "inspect",
                        (builder, target) -> builder.executes(context -> inspect(context, index.get(), target, false))
                                .then(quest(index).executes(context -> inspect(context, index.get(), target, true))))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> action(
            String name,
            BiFunction<ArgumentBuilder<CommandSourceStack, ?>, Target, ArgumentBuilder<CommandSourceStack, ?>> then) {
        return Commands.literal(name)
                .requires(source -> Platform.CURRENT.hasPermission(source, QuestPermission.ADMIN))
                .then(Commands.literal("player")
                        .then(then.apply(
                                Commands.argument("player", GameProfileArgument.gameProfile()),
                                QuestAdminCommand::players)))
                .then(Commands.literal("team")
                        .then(then.apply(
                                Commands.argument("team", UuidArgument.uuid()),
                                (context, states) -> Set.of(UuidArgument.getUuid(context, "team")))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> quest(Supplier<QuestIndex> index) {
        return Commands.argument("quest", ResourceLocationArgument.id()).suggests((context, builder) -> {
            QuestIndex quests = index.get();
            return SharedSuggestionProvider.suggestResource(
                    IntStream.range(0, quests.size()).mapToObj(quests::id), builder);
        });
    }

    // Auto rewards go out through RewardClaims, as for a completion by tasks.
    private static int complete(CommandContext<CommandSourceStack> context, QuestIndex index, Target target)
            throws CommandSyntaxException {
        int quest = quest(context, index);
        QuestStates states = QuestStates.of(context.getSource().getServer(), index);
        Set<UUID> teams = target.teams(context, states);
        for (UUID team : teams) {
            states.complete(team, quest);
            context.getSource()
                    .sendSuccess(
                            () -> Component.translatable(
                                    "customquesting.command.complete.success",
                                    index.id(quest).toString(),
                                    team.toString()),
                            true);
        }
        return teams.size();
    }

    // Clears the claims of the team's current members too; see docs/DESIGN.md#progress-and-teams.
    private static int reset(CommandContext<CommandSourceStack> context, QuestIndex index, Target target)
            throws CommandSyntaxException {
        int quest = quest(context, index);
        MinecraftServer server = context.getSource().getServer();
        QuestStates states = QuestStates.of(server, index);
        ProgressStore store = ProgressStore.get(server);
        ResourceLocation id = index.id(quest);
        Set<UUID> teams = target.teams(context, states);
        for (UUID team : teams) {
            states.reset(team, quest);
            for (UUID member : TeamChanges.of(server).members(team)) {
                PlayerClaims claims = store.claims(member);
                for (Entry<?> reward : index.quest(quest).rewards()) {
                    for (RewardKey key : RewardKey.of(id, reward)) {
                        claims.unclaim(key);
                    }
                }
            }
            context.getSource()
                    .sendSuccess(
                            () -> Component.translatable(
                                    "customquesting.command.reset.success", id.toString(), team.toString()),
                            true);
        }
        return teams.size();
    }

    private static int inspect(
            CommandContext<CommandSourceStack> context, QuestIndex index, Target target, boolean named)
            throws CommandSyntaxException {
        int quest = named ? quest(context, index) : -1;
        CommandSourceStack source = context.getSource();
        MinecraftServer server = source.getServer();
        QuestStates states = QuestStates.of(server, index);
        Set<UUID> teams = target.teams(context, states);
        for (UUID team : teams) {
            StringJoiner members = new StringJoiner(", ");
            for (UUID member : TeamChanges.of(server).members(team)) {
                ServerPlayer player = server.getPlayerList().getPlayer(member);
                members.add(
                        player == null
                                ? member.toString()
                                : player.getGameProfile().getName());
            }
            source.sendSuccess(
                    () -> Component.translatable(
                            "customquesting.command.inspect.team", team.toString(), members.toString()),
                    false);
            if (named) {
                inspectQuest(source, index, states, ProgressStore.get(server).team(team), team, quest);
            } else {
                int frontier = states.frontier(team).size();
                source.sendSuccess(
                        () -> Component.translatable("customquesting.command.inspect.frontier", frontier), false);
            }
        }
        return teams.size();
    }

    private static void inspectQuest(
            CommandSourceStack source,
            QuestIndex index,
            QuestStates states,
            TeamProgress progress,
            UUID team,
            int quest) {
        ResourceLocation id = index.id(quest);
        long counted = 0;
        for (Entry<?> task : index.quest(quest).tasks()) {
            counted += progress.count(id, task.id());
        }
        QuestState state;
        if (states.isComplete(team, quest)) {
            state = QuestState.COMPLETE;
        } else if (states.isLocked(team, quest)) {
            state = QuestState.LOCKED;
        } else {
            state = counted > 0 ? QuestState.IN_PROGRESS : QuestState.AVAILABLE;
        }
        source.sendSuccess(
                () -> Component.translatable(
                        "customquesting.command.inspect.quest", id.toString(), state.getSerializedName()),
                false);
        if (state == QuestState.COMPLETE) {
            return;
        }
        for (Entry<?> task : index.quest(quest).tasks()) {
            long count = progress.count(id, task.id());
            source.sendSuccess(
                    () -> Component.translatable("customquesting.command.inspect.task", task.id(), count), false);
        }
    }

    private static int quest(CommandContext<CommandSourceStack> context, QuestIndex index)
            throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(context, "quest");
        int quest = index.indexOf(id);
        if (quest < 0) {
            throw UNKNOWN_QUEST.create(id);
        }
        return quest;
    }

    private static Set<UUID> players(CommandContext<CommandSourceStack> context, QuestStates states)
            throws CommandSyntaxException {
        Set<UUID> teams = new LinkedHashSet<>();
        for (GameProfile profile : GameProfileArgument.getGameProfiles(context, "player")) {
            teams.add(states.team(profile.getId()));
        }
        return teams;
    }

    private interface Target {
        Set<UUID> teams(CommandContext<CommandSourceStack> context, QuestStates states) throws CommandSyntaxException;
    }
}
