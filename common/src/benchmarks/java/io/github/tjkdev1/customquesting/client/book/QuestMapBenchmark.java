package io.github.tjkdev1.customquesting.client.book;

import io.github.tjkdev1.customquesting.Covers;
import io.github.tjkdev1.customquesting.client.render.QuestCanvas;
import io.github.tjkdev1.customquesting.client.theme.Theme;
import io.github.tjkdev1.customquesting.quest.Dependencies;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestState;
import io.github.tjkdev1.customquesting.quest.QuestText;
import io.github.tjkdev1.customquesting.quest.Visibility;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

// The CPU time of one frame of the quest map over a chapter of 10,000 quests, each depending on the quest to its left,
// with one quest hovered and one selected. The canvas only counts calls, so this is our code's share of the 2 ms
// budget in docs/DESIGN.md#budgets. A 768-pixel view shows 1,024 quests, the budget's case. A frame of it takes tens
// of microseconds, so the few kilobytes JMH allocates per iteration come to tenths of a byte per frame; the 96-pixel
// view, 16 quests, runs enough frames for the allocation check to see a single object.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@State(Scope.Benchmark)
public class QuestMapBenchmark {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // 100 by 100 quests one map unit apart, 24 pixels at zoom 1.
    private static final int SIDE = 100;

    @Param({"96", "768"})
    private int view;

    private final CountingCanvas canvas = new CountingCanvas();
    private final QuestMap map = map();

    private static ResourceLocation id(int column, int row) {
        return ResourceLocation.fromNamespaceAndPath("examplepack", "big/q" + column + "_" + row);
    }

    private static QuestMap map() {
        Map<ResourceLocation, Quest> quests = new LinkedHashMap<>();
        for (int row = 0; row < SIDE; row++) {
            for (int column = 0; column < SIDE; column++) {
                List<ResourceLocation> dependencies = column == 0 ? List.of() : List.of(id(column - 1, row));
                quests.put(
                        id(column, row),
                        new Quest(
                                new QuestText.Literal("Quest " + column + ", " + row),
                                null,
                                null,
                                new Quest.Position(column, row),
                                null,
                                0.75F,
                                new Dependencies.All(dependencies),
                                Visibility.VISIBLE,
                                null,
                                Quest.TasksRequired.ALL,
                                List.of(),
                                List.of(),
                                false,
                                null,
                                List.of(),
                                null));
            }
        }
        ResourceLocation chapter = ResourceLocation.fromNamespaceAndPath("examplepack", "big");
        return new QuestMap(chapter, ChapterMap.of(chapter, quests, List.of()), theme());
    }

    private static Theme theme() {
        var states = new EnumMap<QuestState, Theme.NodeStyle>(QuestState.class);
        for (QuestState state : QuestState.values()) {
            states.put(
                    state,
                    new Theme.NodeStyle(
                            ResourceLocation.fromNamespaceAndPath("customquesting", "theme/shape/square"),
                            ResourceLocation.fromNamespaceAndPath("customquesting", "theme/icon/lock"),
                            0xFF6B7280));
        }
        ResourceLocation click = ResourceLocation.withDefaultNamespace("ui.button.click");
        return new Theme(
                new Theme.Panel(ResourceLocation.fromNamespaceAndPath("customquesting", "theme/panel"), 1),
                states,
                Style.DEFAULT_FONT,
                new Theme.Sounds(click, click, click),
                new Theme.Lines(0xFF4B5563, 0xFFD6DBE3));
    }

    @Setup
    public void setUp() {
        map.setBounds(0, 0, view, view);
        // The quest left of and above the view's centre, (49, 49), is under the cursor and selected.
        map.render(canvas, view / 2 - 12, view / 2 - 12);
        map.mouseClicked(view / 2 - 12, view / 2 - 12);
    }

    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.client.book.QuestMap#render",
        "io.github.tjkdev1.customquesting.client.book.QuestMap#line",
        "io.github.tjkdev1.customquesting.client.book.QuestMap#drawNode",
        "io.github.tjkdev1.customquesting.client.book.QuestMap#outline",
        "io.github.tjkdev1.customquesting.client.book.ChapterMap#query"
    })
    public void frame(Blackhole blackhole) {
        map.render(canvas, view / 2 - 12, view / 2 - 12);
        blackhole.consume(canvas.calls);
    }

    private static final class CountingCanvas implements QuestCanvas {
        private int calls;

        @Override
        public void fill(int left, int top, int right, int bottom, int color) {
            calls++;
        }

        @Override
        public void text(String text, int x, int y, int color) {
            calls++;
        }

        @Override
        public void plainText(String text, int start, int end, int x, int y, int color) {
            calls++;
        }

        @Override
        public void sprite(ResourceLocation sprite, int x, int y, int width, int height, int color) {
            calls++;
        }

        @Override
        public void nineSlice(ResourceLocation sprite, int x, int y, int width, int height, int border) {
            calls++;
        }

        @Override
        public void item(ItemStack stack, int x, int y) {
            calls++;
        }

        @Override
        public void itemTooltip(ItemStack stack, int mouseX, int mouseY) {
            calls++;
        }

        @Override
        public void line(float fromX, float fromY, float toX, float toY, int color) {
            calls++;
        }

        @Override
        public void pushScissor(int left, int top, int right, int bottom) {
            calls++;
        }

        @Override
        public void popScissor() {
            calls++;
        }
    }
}
