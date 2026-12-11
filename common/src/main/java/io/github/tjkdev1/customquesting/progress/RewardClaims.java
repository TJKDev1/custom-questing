package io.github.tjkdev1.customquesting.progress;

import io.github.tjkdev1.customquesting.quest.Claim;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.reward.ChoiceReward;
import io.github.tjkdev1.customquesting.reward.Reward;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

// Claims are per player; see docs/DESIGN.md#progress-and-teams. A quest whose rule is auto is claimed for each online
// member when the team completes it, and for each other member on their next login. Which rewards a player is owed
// follows from the team's completed quests and the player's claims, so nothing is queued.
public final class RewardClaims implements QuestEvents.Listener {
    // The running server's listener. Read and written on the server thread only.
    private static @Nullable RewardClaims running;

    private final MinecraftServer server;
    private final Supplier<QuestIndex> index;
    private final ProgressStore store;
    private final QuestEvents events;

    public RewardClaims(MinecraftServer server, Supplier<QuestIndex> index) {
        this.server = server;
        this.index = index;
        this.store = ProgressStore.get(server);
        this.events = QuestEvents.INSTANCE;
    }

    public static void serverStarted(MinecraftServer server, Supplier<QuestIndex> index) {
        running = new RewardClaims(server, index);
        QuestEvents.INSTANCE.subscribe(running);
    }

    public static void serverStopped() {
        if (running != null) {
            QuestEvents.INSTANCE.unsubscribe(running);
            running = null;
        }
    }

    // A claim from the client, which is untrusted. A quest the team has completed is visible to it whatever its
    // visibility, so completion is the only check besides the quest existing. picks holds the indices picked in each
    // choice reward, by the reward's id; ChoiceReward.accepts checks them.
    public void claim(ServerPlayer player, ResourceLocation id, Map<String, List<Integer>> picks) {
        QuestIndex quests = index.get();
        QuestStates.of(store, quests);
        int quest = quests.indexOf(id);
        if (quest >= 0
                && store.team(QuestStates.teamOf(store, player.getUUID())).isComplete(id)) {
            give(player, quests, quest, picks);
        }
    }

    // Gives the player the auto quests they haven't claimed. Call on login, after TeamChanges.loggedIn so the player is
    // in their current team, and on respawn. A copy of the completed quests, because a reward may one day complete a
    // quest.
    public void claimAuto(ServerPlayer player) {
        QuestIndex quests = index.get();
        QuestStates.of(store, quests);
        for (ResourceLocation id : List.copyOf(store.team(QuestStates.teamOf(store, player.getUUID())).completed)) {
            int quest = quests.indexOf(id);
            if (quest >= 0 && quests.claim(quest) == Claim.AUTO) {
                give(player, quests, quest, Map.of());
            }
        }
    }

    // Quests complete through QuestStates.of, which has migrated the store to the index. A quest missing from the index
    // was completed through another index, as GameTests do with their own books.
    @Override
    public void completed(UUID team, @Nullable UUID completer, ResourceLocation id) {
        QuestIndex quests = index.get();
        int quest = quests.indexOf(id);
        if (quest < 0 || quests.claim(quest) != Claim.AUTO) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (QuestStates.teamOf(store, player.getUUID()).equals(team)) {
                give(player, quests, quest, Map.of());
            }
        }
    }

    // Each reward is recorded before it's given, so a second claim, even in the same tick, finds it claimed. A dead
    // player loses their inventory and experience on respawn, so their rewards wait until claimAuto runs at respawn,
    // or the player claims again. A command reward can kill the player, so the check runs before each reward. A choice
    // reward waits, unclaimed, until the player claims it with valid picks, even in an auto quest.
    private void give(ServerPlayer player, QuestIndex quests, int quest, Map<String, List<Integer>> picks) {
        PlayerClaims claims = store.claims(player.getUUID());
        ResourceLocation id = quests.id(quest);
        for (Entry<?> entry : quests.quest(quest).rewards()) {
            if (!player.isAlive()) {
                return;
            }
            RewardKey key = new RewardKey(id, entry.id());
            switch (entry.value()) {
                case ChoiceReward choice -> {
                    List<Integer> picked = picks.get(entry.id());
                    if (claims.isClaimed(key) || picked == null || !giveChoice(player, id, choice, picked, claims)) {
                        continue;
                    }
                    claims.claim(key);
                }
                case Reward reward -> {
                    if (!claims.claim(key)) {
                        continue;
                    }
                    reward.give(player, id);
                }
                default ->
                    throw new IllegalStateException("Reward type "
                            + entry.type().id() + " of " + id + " decodes to something other than a Reward");
            }
            events.claimed(player.getUUID(), key);
        }
    }

    // Each pick is recorded under its own id before it's given, and the choice only once every pick is given. If a
    // pick kills the player, the rest wait, and a later claim must repeat the picks already given. Returns whether
    // every pick was given.
    private static boolean giveChoice(
            ServerPlayer player, ResourceLocation id, ChoiceReward choice, List<Integer> picked, PlayerClaims claims) {
        if (!choice.accepts(picked)) {
            return false;
        }
        for (int index = 0; index < choice.rewards().size(); index++) {
            if (!picked.contains(index)
                    && claims.isClaimed(
                            new RewardKey(id, choice.rewards().get(index).id()))) {
                return false;
            }
        }
        for (int index : picked) {
            if (!player.isAlive()) {
                return false;
            }
            Entry<?> pick = choice.rewards().get(index);
            // RandomReward.nested keeps choice, the one reward type that isn't a Reward, out of a choice.
            if (claims.claim(new RewardKey(id, pick.id()))) {
                ((Reward) pick.value()).give(player, id);
            }
        }
        return true;
    }
}
