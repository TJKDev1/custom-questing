package io.github.tjkdev1.customquesting.progress;

import static io.github.tjkdev1.customquesting.quest.TestBook.decode;
import static io.github.tjkdev1.customquesting.quest.TestBook.id;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JavaOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TestBook;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.task.TaskShape;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import org.junit.jupiter.api.Test;

class ProgressMigrationTest {
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TEAM = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final ResourceLocation A = id("start/a");
    private static final ResourceLocation B = id("start/b");
    private static final ResourceLocation C = id("start/c");
    private static final ResourceLocation MOVED = id("later/a");
    private static final MapCodec<ItemTask> ITEM_TASK = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.STRING.fieldOf("item").forGetter(ItemTask::item),
                    Codec.INT.optionalFieldOf("count", 1).forGetter(ItemTask::count))
            .apply(instance, ItemTask::new));
    private static final Codec<Quest> QUEST;

    static {
        TypeRegistry<TaskType<?>> tasks = new TypeRegistry<>();
        tasks.register(
                new TaskType<>(id("item"), ITEM_TASK, new TaskShape.Threshold<>(ItemTask::count), false, List.of()));
        tasks.register(
                new TaskType<>(id("use"), ITEM_TASK, new TaskShape.Threshold<>(ItemTask::count), false, List.of()));
        TypeRegistry<RewardType<?>> rewards = new TypeRegistry<>();
        rewards.register(new RewardType<>(id("reward"), MapCodec.unit(Unit.INSTANCE), false, List.of()));
        QUEST = Quest.codec(tasks, rewards, false);
    }

    private final TestBook book = new TestBook(QUEST);
    private ProgressStore store = new ProgressStore();

    private record ItemTask(String item, int count) {}

    ProgressMigrationTest() {
        book.chapter("start", "");
        book.chapter("later", "");
    }

    private void quest(ResourceLocation quest, String fields) {
        book.quest(quest.getPath(), fields);
    }

    private static String task(String type, String item, int count) {
        return ", \"tasks\": [{\"id\": \"t\", \"type\": \"examplepack:" + type + "\", \"item\": \"" + item
                + "\", \"count\": " + count + "}]";
    }

    private QuestIndex migrate() {
        QuestIndex index = book.build();
        store.migrate(index);
        return index;
    }

    @Test
    void renamedQuestKeepsItsProgress() {
        store.team(TEAM).add(A, "t", 3);
        store.team(OTHER_TEAM).complete(A);
        quest(B, ", \"previous_ids\": [\"examplepack:start/a\"]");

        migrate();

        assertEquals(3, store.team(TEAM).count(B, "t"));
        assertEquals(0, store.team(TEAM).count(A, "t"));
        assertTrue(store.team(OTHER_TEAM).isComplete(B));
        assertFalse(store.team(OTHER_TEAM).isComplete(A));
        assertTrue(store.isDirty());
    }

    @Test
    void questMovedToAnotherChapterKeepsCompletionAndClaims() {
        store.team(TEAM).complete(A);
        store.claims(PLAYER).claim(new RewardKey(A, "r"));
        quest(
                MOVED,
                ", \"previous_ids\": [\"examplepack:start/a\"], \"rewards\": [{\"id\": \"r\", \"type\":"
                        + " \"examplepack:reward\"}]");

        migrate();

        assertTrue(store.team(TEAM).isComplete(MOVED));
        assertTrue(store.claims(PLAYER).isClaimed(new RewardKey(MOVED, "r")));
        assertFalse(store.claims(PLAYER).isClaimed(new RewardKey(A, "r")));
    }

    @Test
    void chainedRenamesMergeTakingTheHigherCount() {
        store.team(TEAM).add(A, "t", 5);
        quest(B, ", \"previous_ids\": [\"examplepack:start/a\"]");
        migrate();
        store.team(TEAM).add(A, "t", 7);
        store.team(TEAM).add(C, "t", 6);
        store.team(OTHER_TEAM).add(B, "t", 2);
        store.team(OTHER_TEAM).add(C, "t", 4);
        book.removeQuests();
        quest(C, ", \"previous_ids\": [\"examplepack:start/a\", \"examplepack:start/b\"]");

        migrate();

        assertEquals(7, store.team(TEAM).count(C, "t"));
        assertEquals(4, store.team(OTHER_TEAM).count(C, "t"));
        assertEquals(0, store.team(TEAM).count(B, "t"));
        assertEquals(0, store.team(OTHER_TEAM).count(B, "t"));
    }

    @Test
    void movingIntoACompletedQuestDropsTheMovedCounts() {
        store.team(TEAM).complete(B);
        store.team(TEAM).add(A, "t", 3);
        quest(B, ", \"previous_ids\": [\"examplepack:start/a\"]");

        migrate();

        assertTrue(store.team(TEAM).isComplete(B));
        assertFalse(store.team(TEAM).hasProgress(B));
    }

    @Test
    void previousIdStillInTheBookKeepsItsProgress() {
        store.team(TEAM).add(A, "t", 3);
        quest(A, "");
        quest(B, ", \"previous_ids\": [\"examplepack:start/a\"]");

        migrate();

        assertEquals(3, store.team(TEAM).count(A, "t"));
        assertEquals(0, store.team(TEAM).count(B, "t"));
    }

    // Each quest names the other, so whichever is linked first, at index 0, is still a previous id in the book.
    @Test
    void questsNamingEachOtherAsPreviousIdsKeepTheirOwnProgress() {
        store.team(TEAM).add(A, "t", 3);
        store.team(TEAM).add(B, "t", 5);
        quest(A, ", \"previous_ids\": [\"examplepack:start/b\"]");
        quest(B, ", \"previous_ids\": [\"examplepack:start/a\"]");

        migrate();

        assertEquals(3, store.team(TEAM).count(A, "t"));
        assertEquals(5, store.team(TEAM).count(B, "t"));
    }

    @Test
    void removedQuestKeepsItsProgressUntilItIsRestored() {
        store.team(TEAM).add(A, "t", 3);
        store.team(TEAM).complete(B);
        quest(A, task("item", "apple", 5));
        quest(B, "");
        migrate();
        book.removeQuests();
        quest(C, "");

        migrate();
        store = ProgressStore.load(store.save(new CompoundTag(), RegistryAccess.EMPTY));
        quest(A, task("item", "apple", 5));
        quest(B, "");
        migrate();

        assertEquals(3, store.team(TEAM).count(A, "t"));
        assertTrue(store.team(TEAM).isComplete(B));
    }

    @Test
    void taskWithAChangedFilterStartsFromZero() {
        quest(A, task("item", "apple", 5));
        migrate();
        store.team(TEAM).add(A, "t", 3);
        store.team(TEAM).add(A, "other", 2);
        store.team(OTHER_TEAM).addDistinct(A, "t", id("apple"));
        quest(A, task("item", "bread", 5));

        migrate();

        assertEquals(0, store.team(TEAM).count(A, "t"));
        assertEquals(2, store.team(TEAM).count(A, "other"));
        assertFalse(store.team(OTHER_TEAM).hasProgress(A));
        assertTrue(store.team(OTHER_TEAM).addDistinct(A, "t", id("apple")));
    }

    @Test
    void taskWithAChangedTypeStartsFromZero() {
        quest(A, task("item", "apple", 5));
        migrate();
        store.team(TEAM).add(A, "t", 3);
        quest(A, task("use", "apple", 5));

        migrate();

        assertEquals(0, store.team(TEAM).count(A, "t"));
    }

    @Test
    void taskWithOnlyANewCountKeepsItsCountAndCompletesOnTheNextCheck() {
        quest(A, task("item", "apple", 5));
        migrate();
        store.team(TEAM).add(A, "t", 3);
        quest(A, task("item", "apple", 3));

        QuestIndex index = migrate();
        assertEquals(3, store.team(TEAM).count(A, "t"));
        new QuestStates(index, store, new QuestEvents())
                .add(
                        TEAM,
                        PLAYER,
                        index.indexOf(A),
                        index.quest(index.indexOf(A)).tasks().get(0),
                        1);

        assertTrue(store.team(TEAM).isComplete(A));
    }

    @Test
    void fingerprintsLoadBack() {
        quest(A, task("item", "apple", 5));
        migrate();
        store.team(TEAM).add(A, "t", 3);
        store = ProgressStore.load(store.save(new CompoundTag(), RegistryAccess.EMPTY));
        quest(A, task("item", "bread", 5));

        migrate();

        assertEquals(0, store.team(TEAM).count(A, "t"));
    }

    @Test
    void renamedQuestKeepsItsFingerprints() {
        quest(A, task("item", "apple", 5));
        migrate();
        store.team(TEAM).add(A, "t", 3);
        book.removeQuests();
        quest(B, ", \"previous_ids\": [\"examplepack:start/a\"]" + task("item", "bread", 5));

        migrate();

        assertEquals(0, store.team(TEAM).count(B, "t"));
    }

    @Test
    void unchangedBookLeavesTheStoreClean() {
        quest(A, task("item", "apple", 5));
        migrate();
        store.team(TEAM).add(A, "t", 3);
        store.setDirty(false);

        migrate();

        assertFalse(store.isDirty());
        assertEquals(3, store.team(TEAM).count(A, "t"));
    }

    @Test
    void firstMigrationRecordsFingerprintsAndMarksTheStoreDirty() {
        quest(A, task("item", "apple", 5));

        migrate();

        assertTrue(store.isDirty());
    }

    @Test
    void renamingMovesFingerprintsAndMarksTheStoreDirty() {
        quest(A, task("item", "apple", 5));
        migrate();
        store.setDirty(false);
        book.removeQuests();
        quest(B, ", \"previous_ids\": [\"examplepack:start/a\"]" + task("item", "apple", 5));

        migrate();

        assertTrue(store.isDirty());
    }

    @Test
    void renamingMovesClaimsAndMarksTheStoreDirty() {
        store.claims(PLAYER).claim(new RewardKey(A, "r"));
        store.setDirty(false);
        quest(
                B,
                ", \"previous_ids\": [\"examplepack:start/a\"], \"rewards\": [{\"id\": \"r\", \"type\":"
                        + " \"examplepack:reward\"}]");

        migrate();

        assertTrue(store.isDirty());
    }

    @Test
    void renamingMovesTeamProgressAndMarksTheStoreDirty() {
        store.team(TEAM).complete(A);
        store.setDirty(false);
        quest(B, ", \"previous_ids\": [\"examplepack:start/a\"]");

        migrate();

        assertTrue(store.isDirty());
    }

    @Test
    void fingerprintIgnoresTheCount() {
        Entry<?> five = decode(QUEST, "{\"title\": \"a\"" + task("item", "apple", 5) + "}")
                .tasks()
                .get(0);
        Entry<?> nine = decode(QUEST, "{\"title\": \"a\"" + task("item", "apple", 9) + "}")
                .tasks()
                .get(0);

        RegistryOps<Object> ops =
                HolderLookup.Provider.create(Stream.empty()).createSerializationContext(JavaOps.INSTANCE);

        assertEquals(ProgressStore.fingerprint(five, ops), ProgressStore.fingerprint(nine, ops));
    }
}
