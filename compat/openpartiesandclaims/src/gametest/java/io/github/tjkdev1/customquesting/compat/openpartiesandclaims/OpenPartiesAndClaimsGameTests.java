package io.github.tjkdev1.customquesting.compat.openpartiesandclaims;

import com.mojang.authlib.GameProfile;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.TeamProviderGameTests;
import io.github.tjkdev1.customquesting.gametest.TestPlayers;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.Services;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.GameProfileCache;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.parties.party.api.IPartyManagerAPI;
import xaero.pac.common.server.parties.party.api.IServerPartyAPI;

// Each loader registers these only when Open Parties and Claims is loaded. Players change parties through the mod's
// API, whose calls end in the same methods as its commands.
public final class OpenPartiesAndClaimsGameTests extends TeamProviderGameTests {
    private static final String BATCH = "customquesting_openpartiesandclaims";
    private static final ResourceLocation QUEST =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest/openpartiesandclaims");

    public List<TestFunction> create(String emptyStructure) {
        List<TestFunction> tests = new ArrayList<>(create(BATCH, emptyStructure));
        tests.add(new TestFunction(
                BATCH,
                BATCH + ".newpartystartswithownersprogress",
                emptyStructure,
                200,
                0L,
                true,
                OpenPartiesAndClaimsGameTests::newPartyStartsWithOwnersProgress));
        return tests;
    }

    // Open Parties and Claims reads the profile cache when the server starts, and a GameTest server has none, so each
    // loader calls this before the mod's start-up hook. MinecraftServer has no setter for its services.
    public static void addProfileCache(MinecraftServer server) {
        try {
            Field field = MinecraftServer.class.getDeclaredField("services");
            field.setAccessible(true);
            Services services = (Services) field.get(server);
            if (services.profileCache() == null) {
                GameProfileCache cache = new GameProfileCache(
                        services.profileRepository(),
                        server.getFile("usercache.json").toFile());
                field.set(
                        server,
                        new Services(
                                services.sessionService(),
                                services.servicesKeySet(),
                                services.profileRepository(),
                                cache));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Can't give the GameTest server a profile cache", e);
        }
    }

    @Override
    protected UUID createTeam(ServerPlayer owner) {
        return Objects.requireNonNull(parties(owner.server).createPartyForOwner(owner), "the created party")
                .getId();
    }

    @Override
    protected void join(ServerPlayer player, UUID team) {
        party(player.server, team)
                .addMember(player.getUUID(), null, player.getGameProfile().getName());
    }

    @Override
    protected void leave(ServerPlayer player) {
        IServerPartyAPI party =
                Objects.requireNonNull(parties(player.server).getPartyByMember(player.getUUID()), "the player's party");
        party.removeMember(player.getUUID());
    }

    // The owner can't leave a party, so removing it is how they get back to a team of one.
    private static void newPartyStartsWithOwnersProgress(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ProgressStore store = ProgressStore.get(server);
        ServerPlayer owner = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "creator"));
        try {
            store.team(owner.getUUID()).add(QUEST, "count", 3);
            IServerPartyAPI party =
                    Objects.requireNonNull(parties(server).createPartyForOwner(owner), "the created party");
            helper.assertValueEqual(store.team(party.getId()).count(QUEST, "count"), 3L, "the new party's count");
            parties(server).removeParty(party);
            helper.assertValueEqual(
                    store.team(owner.getUUID()).count(QUEST, "count"), 3L, "the count copied on removing the party");
        } finally {
            TestPlayers.leave(owner);
        }
        helper.succeed();
    }

    private static IPartyManagerAPI parties(MinecraftServer server) {
        return OpenPACServerAPI.get(server).getPartyManager();
    }

    private static IServerPartyAPI party(MinecraftServer server, UUID id) {
        return Objects.requireNonNull(parties(server).getPartyById(id), "party " + id);
    }
}
