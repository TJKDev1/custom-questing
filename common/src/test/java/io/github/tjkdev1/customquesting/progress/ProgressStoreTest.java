package io.github.tjkdev1.customquesting.progress;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProgressStoreTest {
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TEAM = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final ResourceLocation QUEST = ResourceLocation.parse("examplepack:getting_started/iron");
    private static final ResourceLocation NEXT_QUEST = ResourceLocation.parse("examplepack:getting_started/diamond");
    private static final RewardKey TORCHES = new RewardKey(QUEST, "torches");
    private static final ResourceLocation OTHER_QUEST = ResourceLocation.parse("examplepack:getting_started/gold");
    private static final ResourceLocation APPLE = ResourceLocation.withDefaultNamespace("apple");
    private static final ResourceLocation BREAD = ResourceLocation.withDefaultNamespace("bread");

    private final ProgressStore store = new ProgressStore();

    @Test
    void addingToATaskCountsAndMarksTheStoreDirty() {
        TeamProgress team = store.team(TEAM);

        assertEquals(3, team.add(QUEST, "pickaxe", 3));
        assertTrue(store.isDirty());
        assertEquals(3_000_000_003L, team.add(QUEST, "pickaxe", 3_000_000_000L));
        assertEquals(3_000_000_003L, team.count(QUEST, "pickaxe"));
        assertEquals(0, team.count(QUEST, "torch"));
        assertEquals(0, team.count(NEXT_QUEST, "pickaxe"));
        assertEquals(0, store.team(OTHER_TEAM).count(QUEST, "pickaxe"));
    }

    @Test
    void countPastLongMaxFailsInsteadOfWrapping() {
        TeamProgress team = store.team(TEAM);
        team.add(QUEST, "pickaxe", Long.MAX_VALUE);

        assertThrows(ArithmeticException.class, () -> team.add(QUEST, "pickaxe", 1));
        assertEquals(Long.MAX_VALUE, team.count(QUEST, "pickaxe"));
    }

    @Test
    void distinctTaskCountsEachKeyOnce() {
        TeamProgress team = store.team(TEAM);

        assertTrue(team.addDistinct(QUEST, "foods", APPLE));
        store.setDirty(false);
        assertFalse(team.addDistinct(QUEST, "foods", APPLE));
        assertFalse(store.isDirty());
        assertTrue(team.addDistinct(QUEST, "foods", ResourceLocation.withDefaultNamespace("bread")));
        assertTrue(store.isDirty());
        assertEquals(2, team.count(QUEST, "foods"));
        assertTrue(team.addDistinct(QUEST, "drinks", APPLE));
    }

    @Test
    void completingAQuestDropsItsTaskProgressOnce() {
        TeamProgress team = store.team(TEAM);
        team.add(QUEST, "pickaxe", 2);
        team.addDistinct(QUEST, "foods", APPLE);
        team.add(NEXT_QUEST, "pickaxe", 1);
        store.setDirty(false);

        team.complete(QUEST);
        assertTrue(team.isComplete(QUEST));
        assertTrue(store.isDirty());
        assertEquals(0, team.count(QUEST, "pickaxe"));
        assertEquals(0, team.count(QUEST, "foods"));
        assertEquals(1, team.count(NEXT_QUEST, "pickaxe"));
        store.setDirty(false);
        team.complete(QUEST);
        assertFalse(store.isDirty());
        assertFalse(store.team(OTHER_TEAM).isComplete(QUEST));
    }

    @Test
    void resettingAQuestMarksTheStoreDirtyOnlyIfItHadProgress() {
        TeamProgress team = store.team(TEAM);
        team.add(QUEST, "pickaxe", 2);
        team.complete(NEXT_QUEST);
        store.setDirty(false);

        assertFalse(team.reset(ResourceLocation.withDefaultNamespace("untouched")));
        assertFalse(store.isDirty());
        assertTrue(team.reset(QUEST));
        assertTrue(store.isDirty());
        assertEquals(0, team.count(QUEST, "pickaxe"));
        store.setDirty(false);
        assertTrue(team.reset(NEXT_QUEST));
        assertTrue(store.isDirty());
        assertFalse(team.isComplete(NEXT_QUEST));
    }

    @Test
    void claimingARewardTwiceFailsTheSecondTime() {
        PlayerClaims claims = store.claims(PLAYER);

        assertTrue(claims.claim(TORCHES));
        assertTrue(claims.isClaimed(TORCHES));
        assertTrue(store.isDirty());
        store.setDirty(false);
        assertFalse(claims.claim(TORCHES));
        assertFalse(store.isDirty());
        assertFalse(store.claims(TEAM).isClaimed(TORCHES));
    }

    @Test
    void unclaimingMarksTheStoreDirtyOnlyIfTheRewardWasClaimed() {
        PlayerClaims claims = store.claims(PLAYER);
        RewardKey reward = new RewardKey(QUEST, "pickaxe");
        claims.claim(reward);
        store.setDirty(false);

        claims.unclaim(new RewardKey(QUEST, "other"));
        assertFalse(store.isDirty());
        claims.unclaim(reward);
        assertTrue(store.isDirty());
        assertFalse(claims.isClaimed(reward));
        assertTrue(claims.claim(reward));
    }

    @Test
    void joiningATeamRecordsItAndLeavesTheOldProgress() {
        store.team(PLAYER).complete(QUEST);
        store.setDirty(false);

        store.join(PLAYER, TEAM);

        assertEquals(Optional.of(TEAM), store.lastTeam(PLAYER));
        assertTrue(store.isDirty());
        assertTrue(store.team(PLAYER).isComplete(QUEST));
        assertFalse(store.team(TEAM).isComplete(QUEST));
        store.setDirty(false);
        store.join(PLAYER, TEAM);
        assertFalse(store.isDirty());
        assertEquals(Optional.empty(), store.lastTeam(OTHER_TEAM));
    }

    @Test
    void leavingATeamCopiesItsProgressIntoATeamOfOne() {
        store.team(PLAYER).complete(NEXT_QUEST);
        store.team(TEAM).complete(QUEST);
        store.team(TEAM).add(NEXT_QUEST, "pickaxe", 4);
        store.team(TEAM).addDistinct(NEXT_QUEST, "foods", APPLE);
        store.join(PLAYER, TEAM);
        store.setDirty(false);

        store.leave(PLAYER, TEAM);

        TeamProgress own = store.team(PLAYER);
        assertTrue(store.isDirty());
        assertEquals(Optional.of(PLAYER), store.lastTeam(PLAYER));
        assertTrue(own.isComplete(QUEST));
        assertFalse(own.isComplete(NEXT_QUEST));
        assertEquals(4, own.count(NEXT_QUEST, "pickaxe"));
        assertFalse(own.addDistinct(NEXT_QUEST, "foods", APPLE));
        own.add(NEXT_QUEST, "pickaxe", 1);
        own.addDistinct(NEXT_QUEST, "foods", BREAD);
        assertEquals(4, store.team(TEAM).count(NEXT_QUEST, "pickaxe"));
        assertEquals(1, store.team(TEAM).count(NEXT_QUEST, "foods"));
    }

    @Test
    void leavingATeamWithoutProgressStartsEmpty() {
        store.team(PLAYER).complete(QUEST);

        store.leave(PLAYER, TEAM);

        assertFalse(store.team(PLAYER).isComplete(QUEST));
        assertEquals(Optional.of(PLAYER), store.lastTeam(PLAYER));
        assertEquals(List.of(PLAYER.toString()), savedTeamIds());
    }

    @Test
    void leavingYourOwnTeamOfOneIsRefused() {
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> store.leave(PLAYER, PLAYER));
        assertEquals("Player " + PLAYER + " can't leave their own team of one", error.getMessage());
    }

    @Test
    void mergingTeamsTakesTheHigherCountsAndUnionsKeys() {
        TeamProgress into = store.team(TEAM);
        into.complete(QUEST);
        into.add(NEXT_QUEST, "pickaxe", 2);
        into.add(NEXT_QUEST, "torch", 9);
        into.addDistinct(NEXT_QUEST, "foods", APPLE);
        into.add(OTHER_QUEST, "pickaxe", 3);
        TeamProgress from = store.team(OTHER_TEAM);
        from.complete(OTHER_QUEST);
        from.add(QUEST, "pickaxe", 1);
        from.add(NEXT_QUEST, "pickaxe", 5);
        from.add(NEXT_QUEST, "torch", 1);
        from.addDistinct(NEXT_QUEST, "foods", APPLE);
        from.addDistinct(NEXT_QUEST, "foods", BREAD);
        from.addDistinct(NEXT_QUEST, "drinks", APPLE);
        store.setDirty(false);

        store.merge(OTHER_TEAM, TEAM);

        assertTrue(store.isDirty());
        assertTrue(into.isComplete(QUEST));
        assertTrue(into.isComplete(OTHER_QUEST));
        assertFalse(into.isComplete(NEXT_QUEST));
        assertEquals(0, into.count(QUEST, "pickaxe"));
        assertEquals(0, into.count(OTHER_QUEST, "pickaxe"));
        assertEquals(Set.of(NEXT_QUEST), into.tasks.keySet());
        assertEquals(5, into.count(NEXT_QUEST, "pickaxe"));
        assertEquals(9, into.count(NEXT_QUEST, "torch"));
        assertEquals(2, into.count(NEXT_QUEST, "foods"));
        assertFalse(into.addDistinct(NEXT_QUEST, "foods", BREAD));
        assertEquals(1, into.count(NEXT_QUEST, "drinks"));
        assertEquals(List.of(TEAM.toString()), savedTeamIds());
    }

    @Test
    void mergingATeamWithoutProgressChangesNothing() {
        store.team(TEAM).add(QUEST, "pickaxe", 2);
        store.setDirty(false);

        store.merge(OTHER_TEAM, TEAM);

        assertFalse(store.isDirty());
        assertEquals(2, store.team(TEAM).count(QUEST, "pickaxe"));
    }

    @Test
    void mergingATeamWithItselfIsRefused() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> store.merge(TEAM, TEAM));
        assertEquals("Team " + TEAM + " can't merge with itself", error.getMessage());
    }

    @Test
    void claimsStayWithThePlayerThroughTeamChanges() {
        store.claims(PLAYER).claim(TORCHES);
        store.join(PLAYER, TEAM);
        store.merge(TEAM, OTHER_TEAM);
        store.join(PLAYER, OTHER_TEAM);
        store.leave(PLAYER, OTHER_TEAM);

        assertTrue(store.claims(PLAYER).isClaimed(TORCHES));
        assertFalse(store.claims(TEAM).isClaimed(TORCHES));
        assertFalse(store.claims(OTHER_TEAM).isClaimed(TORCHES));
    }

    @Test
    void lastTeamsLoadBack() {
        store.join(PLAYER, TEAM);
        store.join(TEAM, TEAM);

        ProgressStore loaded = ProgressStore.load(save(store));

        assertEquals(Optional.of(TEAM), loaded.lastTeam(PLAYER));
        assertEquals(Optional.of(TEAM), loaded.lastTeam(TEAM));
        assertEquals(Optional.empty(), loaded.lastTeam(OTHER_TEAM));
    }

    @Test
    void lastTeamListedTwiceIsRefused() {
        store.join(PLAYER, TEAM);
        CompoundTag tag = save(store);
        ListTag lastTeams = tag.getList("last_teams", CompoundTag.TAG_COMPOUND);
        lastTeams.add(lastTeams.getCompound(0).copy());

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> ProgressStore.load(tag));
        assertEquals("Quest progress lists the last team of player " + PLAYER + " twice", error.getMessage());
    }

    @Test
    void savedProgressLoadsBack() {
        store.team(TEAM).complete(NEXT_QUEST);
        store.team(TEAM).add(QUEST, "pickaxe", 5_000_000_000L);
        store.team(TEAM).addDistinct(QUEST, "foods", APPLE);
        store.team(OTHER_TEAM).add(QUEST, "pickaxe", 1);
        store.claims(PLAYER).claim(TORCHES);

        ProgressStore loaded = ProgressStore.load(save(store));

        TeamProgress team = loaded.team(TEAM);
        assertTrue(team.isComplete(NEXT_QUEST));
        assertFalse(team.isComplete(QUEST));
        assertEquals(5_000_000_000L, team.count(QUEST, "pickaxe"));
        assertEquals(1, team.count(QUEST, "foods"));
        assertFalse(team.addDistinct(QUEST, "foods", APPLE));
        assertFalse(loaded.team(OTHER_TEAM).isComplete(NEXT_QUEST));
        assertEquals(1, loaded.team(OTHER_TEAM).count(QUEST, "pickaxe"));
        assertTrue(loaded.claims(PLAYER).isClaimed(TORCHES));
        assertFalse(loaded.isDirty());
        assertEquals(save(store), save(loaded));
    }

    @Test
    void loadedTeamsShareIds() {
        store.team(TEAM).complete(ResourceLocation.parse(QUEST.toString()));
        store.team(TEAM).add(ResourceLocation.parse(NEXT_QUEST.toString()), "pickaxe", 1);
        store.team(OTHER_TEAM).complete(ResourceLocation.parse(QUEST.toString()));
        store.team(OTHER_TEAM).add(ResourceLocation.parse(NEXT_QUEST.toString()), "pickaxe", 1);
        store.claims(PLAYER).claim(new RewardKey(ResourceLocation.parse(QUEST.toString()), "torches"));
        store.claims(TEAM).claim(new RewardKey(ResourceLocation.parse(QUEST.toString()), "torches"));

        ProgressStore loaded = ProgressStore.load(save(store));

        TeamProgress team = loaded.team(TEAM);
        TeamProgress otherTeam = loaded.team(OTHER_TEAM);
        ResourceLocation quest = team.completed.iterator().next();
        assertSame(quest, otherTeam.completed.iterator().next());
        assertSame(
                team.tasks.keySet().iterator().next(),
                otherTeam.tasks.keySet().iterator().next());
        RewardKey reward = loaded.claims(PLAYER).claimed.iterator().next();
        assertSame(reward, loaded.claims(TEAM).claimed.iterator().next());
        assertSame(quest, reward.quest());
    }

    // Format 1 as the first release that stores progress writes it. Later versions must keep reading it.
    @Test
    void formatOneLoads() throws CommandSyntaxException {
        ProgressStore loaded = ProgressStore.load(TagParser.parseTag("""
                {
                  format: 1,
                  ids: ["examplepack:getting_started/diamond", "examplepack:getting_started/iron", "minecraft:apple"],
                  rewards: [{quest: 1, reward: "torches"}],
                  teams: [{
                    id: [I; 0, 0, 0, 1],
                    completed: [I; 0],
                    tasks: [
                      {quest: 1, task: "pickaxe", count: 5000000000L},
                      {quest: 1, task: "foods", count: 1L, keys: [I; 2]}
                    ]
                  }],
                  claims: [{player: [I; 0, 0, 0, 3], rewards: [I; 0]}]
                }"""));

        assertTrue(loaded.team(TEAM).isComplete(NEXT_QUEST));
        assertFalse(loaded.team(TEAM).isComplete(QUEST));
        assertEquals(5_000_000_000L, loaded.team(TEAM).count(QUEST, "pickaxe"));
        assertEquals(1, loaded.team(TEAM).count(QUEST, "foods"));
        assertFalse(loaded.team(TEAM).addDistinct(QUEST, "foods", APPLE));
        assertTrue(loaded.claims(PLAYER).isClaimed(TORCHES));
    }

    @Test
    void indexOutsideTheTableIsRefused() throws CommandSyntaxException {
        CompoundTag tag = TagParser.parseTag("""
                {format: 1, ids: ["minecraft:apple"], teams: [{id: [I; 0, 0, 0, 1], completed: [I; 1]}]}""");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> ProgressStore.load(tag));
        assertEquals("Quest progress refers to entry 1 of ids, which has 1 entries", error.getMessage());
    }

    @Test
    void negativeRewardIndexIsRefused() throws CommandSyntaxException {
        CompoundTag tag = TagParser.parseTag("""
                {format: 1, claims: [{player: [I; 0, 0, 0, 3], rewards: [I; -1]}]}""");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> ProgressStore.load(tag));
        assertEquals("Quest progress refers to entry -1 of rewards, which has 0 entries", error.getMessage());
    }

    @Test
    void newerFormatIsRefused() {
        CompoundTag tag = save(store);
        tag.putInt("format", ProgressStore.FORMAT + 1);
        tag.putString("teams", "changed in format 2");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> ProgressStore.load(tag));
        assertEquals(
                "Quest progress was saved in format 2 by a newer version of Custom Questing. This version reads"
                        + " format 1 and won't load it, so the newer progress isn't lost.",
                error.getMessage());
    }

    @Test
    void progressWithoutFormatIsRefused() {
        IllegalStateException error =
                assertThrows(IllegalStateException.class, () -> ProgressStore.load(new CompoundTag()));
        assertMessageStartsWith("Quest progress has no valid format: ", error);
    }

    @Test
    void progressWithBadFieldsIsRefused() {
        CompoundTag tag = save(store);
        tag.putString("teams", "not a list");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> ProgressStore.load(tag));
        assertMessageStartsWith("Couldn't read quest progress: ", error);
    }

    @Test
    void teamListedTwiceIsRefused() {
        store.team(TEAM).complete(QUEST);
        CompoundTag tag = save(store);
        ListTag teams = tag.getList("teams", CompoundTag.TAG_COMPOUND);
        teams.add(teams.getCompound(0).copy());

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> ProgressStore.load(tag));
        assertEquals("Quest progress lists team " + TEAM + " twice", error.getMessage());
    }

    @Test
    void playerListedTwiceIsRefused() {
        store.claims(PLAYER).claim(TORCHES);
        CompoundTag tag = save(store);
        ListTag claims = tag.getList("claims", CompoundTag.TAG_COMPOUND);
        claims.add(claims.getCompound(0).copy());

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> ProgressStore.load(tag));
        assertEquals("Quest progress lists the claims of player " + PLAYER + " twice", error.getMessage());
    }

    @Test
    void missingFileStartsEmpty(@TempDir Path folder) {
        ProgressStore created = ProgressStore.create(folder.resolve(ProgressStore.NAME + ".dat"));

        assertFalse(created.team(TEAM).isComplete(QUEST));
        assertFalse(created.isDirty());
    }

    @Test
    void unreadableFileIsLeftAsItIs(@TempDir Path folder) throws IOException {
        Path file = folder.resolve(ProgressStore.NAME + ".dat");
        Files.writeString(file, "not NBT");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> ProgressStore.create(file));
        assertEquals(
                "Couldn't read quest progress from " + file + "; the reason is logged above. Fix the file or replace"
                        + " it with customquesting_progress.dat.bak. Until then, progress isn't loaded or saved, so"
                        + " the file stays as it is.",
                error.getMessage());
        assertEquals("not NBT", Files.readString(file));
    }

    @Test
    void backupCopiesTheLastSave(@TempDir Path folder) throws IOException {
        Path file = folder.resolve(ProgressStore.NAME + ".dat");
        Path backup = folder.resolve(ProgressStore.NAME + ".dat.bak");
        Files.writeString(backup, "older save");
        byte[] lastSave = compressedSave("last");
        Files.write(file, lastSave);

        ProgressStore.backUp(file);

        assertArrayEquals(lastSave, Files.readAllBytes(backup));
        assertArrayEquals(lastSave, Files.readAllBytes(file));
        assertEquals(List.of(file, backup), filesIn(folder));
    }

    @Test
    void halfWrittenSaveKeepsThePreviousBackup(@TempDir Path folder) throws IOException {
        Path file = folder.resolve(ProgressStore.NAME + ".dat");
        Path backup = folder.resolve(ProgressStore.NAME + ".dat.bak");
        Files.writeString(backup, "older save");
        byte[] lastSave = compressedSave("last");
        Files.write(file, Arrays.copyOf(lastSave, lastSave.length / 2));

        ProgressStore.backUp(file);

        assertEquals("older save", Files.readString(backup));
        assertEquals(List.of(file, backup), filesIn(folder));
    }

    @Test
    void failedBackupKeepsThePreviousBackup(@TempDir Path folder) throws IOException {
        Path file = folder.resolve(ProgressStore.NAME + ".dat");
        Path backup = folder.resolve(ProgressStore.NAME + ".dat.bak");
        // A folder that isn't empty can't be replaced by a move, so the move fails after the copy is written.
        Path olderSave = Files.createDirectories(backup).resolve("older save");
        Files.writeString(olderSave, "older save");
        Files.write(file, compressedSave("last"));

        ProgressStore.backUp(file);

        assertEquals("older save", Files.readString(olderSave));
        assertEquals(List.of(file, backup), filesIn(folder));
    }

    @Test
    void firstSaveHasNothingToBackUp(@TempDir Path folder) {
        ProgressStore.backUp(folder.resolve(ProgressStore.NAME + ".dat"));

        assertFalse(Files.exists(folder.resolve(ProgressStore.NAME + ".dat.bak")));
    }

    private static byte[] compressedSave(String value) throws IOException {
        CompoundTag tag = new CompoundTag();
        tag.putString("save", value);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, bytes);
        return bytes.toByteArray();
    }

    private static List<Path> filesIn(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.sorted().toList();
        }
    }

    private static void assertMessageStartsWith(String prefix, Exception error) {
        String message = String.valueOf(error.getMessage());
        assertTrue(message.startsWith(prefix), message);
    }

    private List<String> savedTeamIds() {
        List<String> ids = new ArrayList<>();
        ListTag teams = save(store).getList("teams", CompoundTag.TAG_COMPOUND);
        for (int i = 0; i < teams.size(); i++) {
            ids.add(teams.getCompound(i).getUUID("id").toString());
        }
        return ids;
    }

    private static CompoundTag save(ProgressStore store) {
        return store.save(new CompoundTag(), RegistryAccess.EMPTY);
    }
}
