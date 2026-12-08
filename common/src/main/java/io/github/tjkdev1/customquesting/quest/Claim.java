package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum Claim implements StringRepresentable {
    MANUAL("manual"),
    AUTO("auto");

    public static final Codec<Claim> CODEC = StringRepresentable.fromEnum(Claim::values);

    private final String name;

    Claim(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
