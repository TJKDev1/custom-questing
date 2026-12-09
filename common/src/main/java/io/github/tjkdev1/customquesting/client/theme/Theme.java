package io.github.tjkdev1.customquesting.client.theme;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.client.render.QuestCanvas;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.QuestState;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

// Font is a font id: examplepack:serif is assets/examplepack/font/serif.json.
public record Theme(Panel panel, Map<QuestState, NodeStyle> states, ResourceLocation font, Sounds sounds, Lines lines) {
    private static final Codec<Map<QuestState, NodeStyle>> STATES =
            RecordCodecBuilder.create(instance -> instance.group(
                            state(QuestState.LOCKED),
                            state(QuestState.AVAILABLE),
                            state(QuestState.IN_PROGRESS),
                            state(QuestState.UNCLAIMED),
                            state(QuestState.COMPLETE),
                            state(QuestState.ERROR))
                    .apply(instance, (locked, available, inProgress, unclaimed, complete, error) -> {
                        var states = new EnumMap<QuestState, NodeStyle>(QuestState.class);
                        states.put(QuestState.LOCKED, locked);
                        states.put(QuestState.AVAILABLE, available);
                        states.put(QuestState.IN_PROGRESS, inProgress);
                        states.put(QuestState.UNCLAIMED, unclaimed);
                        states.put(QuestState.COMPLETE, complete);
                        states.put(QuestState.ERROR, error);
                        return states;
                    }));

    public static final Codec<Theme> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Fields.required("panel", Panel.CODEC).forGetter(Theme::panel),
                    Fields.required("states", STATES).forGetter(Theme::states),
                    Fields.required("font", ResourceLocation.CODEC).forGetter(Theme::font),
                    Fields.required("sounds", Sounds.CODEC).forGetter(Theme::sounds),
                    Fields.required("lines", Lines.CODEC).forGetter(Theme::lines))
            .apply(instance, Theme::new));

    public Theme {
        states = Map.copyOf(states);
    }

    public NodeStyle style(QuestState state) {
        return style(states, state);
    }

    private static RecordCodecBuilder<Map<QuestState, NodeStyle>, NodeStyle> state(QuestState state) {
        return Fields.required(state.getSerializedName(), NodeStyle.CODEC).forGetter(states -> style(states, state));
    }

    private static NodeStyle style(Map<QuestState, NodeStyle> states, QuestState state) {
        NodeStyle style = states.get(state);
        if (style == null) {
            throw new IllegalStateException("The theme codec requires every quest state, but " + state + " is missing");
        }
        return style;
    }

    // Sound event ids. See docs/DESIGN.md#sounds-and-toasts.
    public record Sounds(ResourceLocation click, ResourceLocation questCompleted, ResourceLocation rewardsReady) {
        static final Codec<Sounds> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Fields.required("click", ResourceLocation.CODEC).forGetter(Sounds::click),
                        Fields.required("quest_completed", ResourceLocation.CODEC)
                                .forGetter(Sounds::questCompleted),
                        Fields.required("rewards_ready", ResourceLocation.CODEC).forGetter(Sounds::rewardsReady))
                .apply(instance, Sounds::new));
    }

    // The sprite is a GUI sprite id, nine-sliced with corners of border sprite pixels.
    public record Panel(ResourceLocation sprite, int border) {
        static final Codec<Panel> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Fields.required("sprite", ResourceLocation.CODEC).forGetter(Panel::sprite),
                        Fields.required("border", Codec.intRange(0, Integer.MAX_VALUE))
                                .forGetter(Panel::border))
                .apply(instance, Panel::new));

        public void draw(QuestCanvas canvas, int left, int top, int right, int bottom) {
            canvas.nineSlice(sprite, left, top, right - left, bottom - top, border);
        }
    }

    // Shape and icon are GUI sprite ids: customquesting:theme/shape/circle is
    // assets/customquesting/textures/gui/sprites/theme/shape/circle.png. Color is ARGB.
    public record NodeStyle(ResourceLocation shape, ResourceLocation icon, int color) {
        // The size of the default theme's sprites, and of a node at zoom 1.
        public static final int SIZE = 24;
        static final int ICON_SIZE = 16;

        static final Codec<Integer> COLOR =
                Codec.STRING.comapFlatMap(NodeStyle::parseColor, color -> String.format(Locale.ROOT, "#%08X", color));

        static final Codec<NodeStyle> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Fields.required("shape", ResourceLocation.CODEC).forGetter(NodeStyle::shape),
                        Fields.required("icon", ResourceLocation.CODEC).forGetter(NodeStyle::icon),
                        Fields.required("color", COLOR).forGetter(NodeStyle::color))
                .apply(instance, NodeStyle::new));

        // Only the shape takes the state's color. See docs/DESIGN.md#themes. The icon keeps its proportion to the
        // shape at every size. The space around the icon is kept even, so the icon is centred to the pixel.
        public void draw(QuestCanvas canvas, ResourceLocation shape, int x, int y, int size) {
            canvas.sprite(shape, x, y, size, size, color);
            int iconSize = size * ICON_SIZE / SIZE;
            iconSize -= (size - iconSize) % 2;
            int inset = (size - iconSize) / 2;
            canvas.sprite(icon, x + inset, y + inset, iconSize, iconSize, 0xFFFFFFFF);
        }

        // #RRGGBB is opaque; #AARRGGBB sets the alpha too.
        private static DataResult<Integer> parseColor(String text) {
            String digits = text.startsWith("#") ? text.substring(1) : "";
            if ((digits.length() != 6 && digits.length() != 8)
                    || !digits.chars().allMatch(HexFormat::isHexDigit)) {
                return DataResult.error(() -> "Not a color, write #RRGGBB or #AARRGGBB: " + text);
            }
            int color = Integer.parseUnsignedInt(digits, 16);
            return DataResult.success(digits.length() == 6 ? 0xFF000000 | color : color);
        }
    }

    // Dependency lines on the quest map. highlight is for the lines of the quest under the cursor.
    public record Lines(int color, int highlight) {
        static final Codec<Lines> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Fields.required("color", NodeStyle.COLOR).forGetter(Lines::color),
                        Fields.required("highlight", NodeStyle.COLOR).forGetter(Lines::highlight))
                .apply(instance, Lines::new));
    }
}
