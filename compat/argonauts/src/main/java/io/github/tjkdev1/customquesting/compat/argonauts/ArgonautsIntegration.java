package io.github.tjkdev1.customquesting.compat.argonauts;

import earth.terrarium.argonauts.api.events.ArgonautsEvents;
import earth.terrarium.argonauts.api.teams.MemberStatus;
import earth.terrarium.argonauts.api.teams.guild.Guild;
import io.github.tjkdev1.customquesting.compat.Integration;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

// Progress follows guilds, which last across logins; parties don't. Argonauts also fires these events on the client,
// when it applies a guild packet, so each listener checks for a server level.
public final class ArgonautsIntegration implements Integration {
    @Override
    public void register() {
        TeamChanges.useProvider(server -> new GuildTeams(server.overworld()));
        ArgonautsEvents.CreateGuildEvent.register(ArgonautsIntegration::created);
        ArgonautsEvents.ModifyGuildMemberEvent.register(ArgonautsIntegration::memberChanged);
        ArgonautsEvents.RemoveGuildMemberEvent.register(ArgonautsIntegration::removed);
        ArgonautsEvents.RemoveGuildEvent.register(ArgonautsIntegration::disbanded);
    }

    // Only a player in no guild can create one, so the owner comes from their team of one.
    private static void created(Level level, Guild guild) {
        if (level instanceof ServerLevel serverLevel) {
            TeamChanges.of(serverLevel.getServer()).merged(guild.getOwner(), guild.id());
        }
    }

    // Also fires for invites, allies and fake players, and when a member's permissions or ownership change.
    private static void memberChanged(Level level, Guild guild, UUID player, MemberStatus status) {
        if (level instanceof ServerLevel serverLevel && status.isMember()) {
            TeamChanges.of(serverLevel.getServer()).joined(player, guild.id());
        }
    }

    // Also fires for invites, allies and fake players. Argonauts has dropped the player's status by then, so the team
    // they were last seen in tells whether they were a member.
    private static void removed(Level level, Guild guild, UUID player) {
        if (level instanceof ServerLevel serverLevel) {
            MinecraftServer server = serverLevel.getServer();
            if (ProgressStore.get(server).lastTeam(player).equals(Optional.of(guild.id()))) {
                TeamChanges.of(server).left(player, guild.id());
            }
        }
    }

    private static void disbanded(Level level, Guild guild) {
        for (UUID player : guild.members().keySet()) {
            removed(level, guild, player);
        }
    }
}
