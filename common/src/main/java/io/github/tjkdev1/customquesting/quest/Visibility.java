package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum Visibility implements StringRepresentable {
    VISIBLE("visible"),
    LOCKED("locked"),
    HIDDEN("hidden"),
    SECRET("secret");

    public static final Codec<Visibility> CODEC = StringRepresentable.fromEnum(Visibility::values);

    private final String name;

    Visibility(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
