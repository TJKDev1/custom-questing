package io.github.tjkdev1.customquesting.compat.argonauts;

import earth.terrarium.argonauts.api.events.ArgonautsEvents;
import earth.terrarium.argonauts.api.teams.MemberStatus;
import earth.terrarium.argonauts.api.teams.guild.Guild;
import io.github.tjkdev1.customquesting.compat.Integration;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import io.github.tjkdev1.customquesting.team.TeamProvider;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

// Progress follows guilds, which last across logins; parties don't. Argonauts also fires these events on the client,
// when it applies a guild packet, and another team mod's teams may be the ones in use, so each listener checks both.
public final class ArgonautsIntegration implements Integration {
    static final String MOD_ID = "argonauts";

    @Override
    public void register() {
        TeamChanges.useModProvider(MOD_ID, ArgonautsIntegration::teams);
        ArgonautsEvents.CreateGuildEvent.register(ArgonautsIntegration::created);
        ArgonautsEvents.ModifyGuildMemberEvent.register(ArgonautsIntegration::memberChanged);
        ArgonautsEvents.RemoveGuildMemberEvent.register(ArgonautsIntegration::removed);
        ArgonautsEvents.RemoveGuildEvent.register(ArgonautsIntegration::disbanded);
    }

    static TeamProvider teams(MinecraftServer server) {
        return new GuildTeams(server.overworld());
    }

    // Only a player in no guild can create one, so the owner comes from their team of one.
    private static void created(Level level, Guild guild) {
        MinecraftServer server = server(level);
        if (server != null) {
            TeamChanges.of(server).merged(guild.getOwner(), guild.id());
        }
    }

    // Also fires for invites, allies and fake players, and when a member's permissions or ownership change. Argonauts'
    // commands invite, ally or add as a fake player only someone who isn't a member, so a member never drops to one of
    // those statuses here.
    private static void memberChanged(Level level, Guild guild, UUID player, MemberStatus status) {
        MinecraftServer server = server(level);
        if (server != null && status.isMember()) {
            TeamChanges.of(server).joined(player, guild.id());
        }
    }

    // Also fires for invites, allies and fake players. Argonauts has dropped the player's status by then, so the team
    // they were last seen in tells whether they were a member.
    private static void removed(Level level, Guild guild, UUID player) {
        MinecraftServer server = server(level);
        if (server != null && ProgressStore.get(server).lastTeam(player).equals(Optional.of(guild.id()))) {
            TeamChanges.of(server).left(player, guild.id());
        }
    }

    private static void disbanded(Level level, Guild guild) {
        for (UUID player : guild.members().keySet()) {
            removed(level, guild, player);
        }
    }

    private static @Nullable MinecraftServer server(Level level) {
        return TeamChanges.isActive(MOD_ID) && level instanceof ServerLevel serverLevel
                ? serverLevel.getServer()
                : null;
    }
}
