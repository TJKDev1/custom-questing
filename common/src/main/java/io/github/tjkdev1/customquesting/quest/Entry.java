package io.github.tjkdev1.customquesting.quest;

// A task or a reward: its id within the quest, its type, and the type's own fields.
public record Entry<T>(String id, EntryType<T> type, T value) {}
