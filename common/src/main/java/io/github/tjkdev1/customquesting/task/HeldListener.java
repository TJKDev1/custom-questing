package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.SubmissionTask;
import net.minecraft.server.level.ServerPlayer;

// A submission task without consume, started for one player. Submissions fires it with the player whose stores may
// have changed.
final class HeldListener<F> extends TaskListener<ServerPlayer> {
    private final TaskShape.Submission<F> shape;
    private final Entry<SubmissionTask<F>> task;

    HeldListener(
            TaskShape.Submission<F> shape, QuestStates.Frontier frontier, int quest, Entry<SubmissionTask<F>> task) {
        super(frontier, quest);
        this.shape = shape;
        this.task = task;
    }

    // Submissions.tick fires it only with a player from the player list, which is never fake.
    @Override
    @HotPath
    boolean fire(boolean fake, ServerPlayer player) {
        if (!isActive()) {
            return false;
        }
        SubmissionTask<F> value = task.value();
        if (shape.count(player, value) >= value.amount()) {
            shape.submit(frontier.states(), frontier.team(), quest, task, value.amount());
        }
        return isActive();
    }
}
