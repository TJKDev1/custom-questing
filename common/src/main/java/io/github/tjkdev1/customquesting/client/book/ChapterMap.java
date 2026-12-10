package io.github.tjkdev1.customquesting.client.book;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.network.ChapterManifest;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Dependencies;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// One chapter's nodes and dependency edges, with a grid over their positions. Built once when the chapter arrives.
// Positions and sizes are in map units, the default theme's node size at zoom 1. See docs/DESIGN.md#client.
final class ChapterMap {
    private static final Logger LOGGER = LoggerFactory.getLogger(ChapterMap.class);
    // A grid this wide keeps the cells of a 10,000-quest chapter at a few nodes each, and a query over the whole
    // chapter at 65,536 cells at most.
    private static final int MAX_GRID = 256;
    private static final Codec<Map<ResourceLocation, Dynamic<?>>> PART =
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.PASSTHROUGH);

    final int size;
    final ResourceLocation[] ids;
    final @Nullable Quest[] quests;
    final float[] x;
    final float[] y;
    final float[] half;
    final String[] titles;
    // The loader's message for an operator: an error node's error, or the first warning on a quest.
    final @Nullable String[] problems;
    // Dependencies of node i are dependencies[dependencyStart[i]] up to dependencyStart[i + 1]; dependents likewise.
    final int[] dependencyStart;
    final int[] dependencies;
    final int[] dependentStart;
    final int[] dependents;
    final float minX;
    final float minY;
    final float maxX;
    final float maxY;
    private final float maxHalf;
    private final int grid;
    private final float cell;
    private final int[] cellStart;
    private final int[] cellNodes;
    private final Object2IntOpenHashMap<ResourceLocation> indices;

    private ChapterMap(List<Node> nodes) {
        size = nodes.size();
        ids = new ResourceLocation[size];
        quests = new Quest[size];
        x = new float[size];
        y = new float[size];
        half = new float[size];
        titles = new String[size];
        problems = new String[size];
        indices = new Object2IntOpenHashMap<>(size);
        indices.defaultReturnValue(-1);
        float left = Float.MAX_VALUE;
        float top = Float.MAX_VALUE;
        float right = -Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;
        float largest = 0;
        for (int i = 0; i < size; i++) {
            Node node = nodes.get(i);
            ids[i] = node.id();
            quests[i] = node.quest();
            x[i] = (float) node.position().x();
            y[i] = (float) node.position().y();
            half[i] = node.size() / 2;
            titles[i] = node.title();
            problems[i] = node.problem();
            indices.put(node.id(), i);
            left = Math.min(left, x[i]);
            top = Math.min(top, y[i]);
            right = Math.max(right, x[i]);
            bottom = Math.max(bottom, y[i]);
            largest = Math.max(largest, half[i]);
        }
        if (size == 0) {
            left = top = right = bottom = 0;
        }
        minX = left;
        minY = top;
        maxX = right;
        maxY = bottom;
        maxHalf = largest;

        List<List<ResourceLocation>> required = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            Quest quest = quests[i];
            required.add(quest == null ? List.of() : dependencyIds(quest.dependencies()));
        }
        int[] dependentCount = new int[size];
        dependencyStart = new int[size + 1];
        int edges = 0;
        for (int i = 0; i < size; i++) {
            dependencyStart[i] = edges;
            for (ResourceLocation id : required.get(i)) {
                int dependency = indices.getInt(id);
                if (dependency >= 0) {
                    edges++;
                    dependentCount[dependency]++;
                }
            }
        }
        dependencyStart[size] = edges;
        dependencies = new int[edges];
        dependentStart = new int[size + 1];
        for (int i = 0; i < size; i++) {
            dependentStart[i + 1] = dependentStart[i] + dependentCount[i];
        }
        dependents = new int[edges];
        int[] dependentFill = new int[size];
        int edge = 0;
        for (int i = 0; i < size; i++) {
            for (ResourceLocation id : required.get(i)) {
                int dependency = indices.getInt(id);
                if (dependency >= 0) {
                    dependencies[edge++] = dependency;
                    dependents[dependentStart[dependency] + dependentFill[dependency]++] = i;
                }
            }
        }

        grid = Math.clamp((int) Math.ceil(Math.sqrt(size)), 1, MAX_GRID);
        cell = Math.max(Math.max(maxX - minX, maxY - minY) / grid, 1e-3F);
        int[] cellCount = new int[grid * grid];
        int[] cellOf = new int[size];
        for (int i = 0; i < size; i++) {
            cellOf[i] = column(y[i] - minY) * grid + column(x[i] - minX);
            cellCount[cellOf[i]]++;
        }
        cellStart = new int[grid * grid + 1];
        for (int c = 0; c < grid * grid; c++) {
            cellStart[c + 1] = cellStart[c] + cellCount[c];
        }
        cellNodes = new int[size];
        int[] cellFill = new int[grid * grid];
        for (int i = 0; i < size; i++) {
            cellNodes[cellStart[cellOf[i]] + cellFill[cellOf[i]]++] = i;
        }
    }

    private record Node(
            ResourceLocation id,
            @Nullable Quest quest,
            Quest.Position position,
            float size,
            String title,
            @Nullable String problem) {}

    static ChapterMap of(
            ResourceLocation chapter, Map<ResourceLocation, Quest> quests, List<ChapterManifest.Problem> problems) {
        Map<ResourceLocation, String> messages = new LinkedHashMap<>();
        Map<ResourceLocation, Quest.Position> errors = new LinkedHashMap<>();
        for (ChapterManifest.Problem problem : problems) {
            Quest.Position position = problem.position();
            if (position == null || !QuestIndex.chapterOf(problem.quest()).equals(chapter)) {
                continue;
            }
            messages.putIfAbsent(problem.quest(), message(problem));
            // Only a skipped quest gets a node of its own. The others loaded, and the client lacks them only when
            // they're hidden or secret.
            if (!quests.containsKey(problem.quest())
                    && isSkipped(problem.error().reason())) {
                errors.putIfAbsent(problem.quest(), position);
            }
        }
        List<Node> nodes = new ArrayList<>(quests.size() + errors.size());
        quests.forEach((id, quest) -> nodes.add(new Node(
                id,
                quest,
                quest.position(),
                (float) quest.size(),
                quest.title().toComponent().getString(),
                messages.get(id))));
        errors.forEach((id, position) -> nodes.add(new Node(id, null, position, 1, id.toString(), messages.get(id))));
        return new ChapterMap(nodes);
    }

    // A quest that fails to decode here would have failed on the server too, which skips it; the client skips it the
    // same way instead of dropping the chapter.
    static ChapterMap decode(
            ResourceLocation chapter, String json, Codec<Quest> questCodec, List<ChapterManifest.Problem> problems) {
        Map<ResourceLocation, Quest> quests = new LinkedHashMap<>();
        Map<ResourceLocation, Dynamic<?>> entries = PART.parse(new Dynamic<>(JsonOps.INSTANCE, GsonHelper.parse(json)))
                .resultOrPartial(error -> LOGGER.warn("Can't read chapter {}: {}", chapter, error))
                .orElse(Map.of());
        entries.forEach((id, value) -> {
            DataResult<Quest> quest = questCodec.parse(value);
            quest.resultOrPartial(error -> LOGGER.warn("Skipped quest {} on the client: {}", id, error))
                    .ifPresent(decoded -> quests.put(id, decoded));
        });
        return of(chapter, quests, problems);
    }

    private static boolean isSkipped(DecodeError.Reason reason) {
        return switch (reason) {
            case UNKNOWN_DEPENDENCY, SKIPPED_DEPENDENCY, DEPENDENCY_CYCLE, CHAPTER_TOO_LARGE -> false;
            case MISSING_FIELD,
                    UNKNOWN_TYPE,
                    DUPLICATE_ID,
                    NEWER_FORMAT,
                    EXPERIMENTAL_TYPE,
                    EXPERIMENTAL_FIELD,
                    UNKNOWN_CHAPTER,
                    INVALID_VALUE -> true;
        };
    }

    private static String message(ChapterManifest.Problem problem) {
        DecodeError error = problem.error();
        return Component.translatable(error.translationKey(), problem.quest().toString(), error.path(), error.value())
                .getString();
    }

    private static List<ResourceLocation> dependencyIds(Dependencies dependencies) {
        return switch (dependencies) {
            case Dependencies.All all -> all.quests();
            case Dependencies.Any any -> any.quests();
            case Dependencies.CountOf countOf -> countOf.quests();
        };
    }

    private int column(float offset) {
        return Math.clamp((int) (offset / cell), 0, grid - 1);
    }

    // -1 if the chapter has no such node.
    int indexOf(ResourceLocation id) {
        return indices.getInt(id);
    }

    boolean isError(int node) {
        return quests[node] == null;
    }

    // Writes the nodes whose square overlaps the rectangle into found and returns how many there are. Visits only the
    // cells the rectangle covers.
    @HotPath
    int query(float left, float top, float right, float bottom, int[] found) {
        if (size == 0) {
            return 0;
        }
        int firstColumn = column(left - maxHalf - minX);
        int lastColumn = column(right + maxHalf - minX);
        int firstRow = column(top - maxHalf - minY);
        int lastRow = column(bottom + maxHalf - minY);
        int count = 0;
        for (int row = firstRow; row <= lastRow; row++) {
            for (int c = row * grid + firstColumn; c <= row * grid + lastColumn; c++) {
                for (int k = cellStart[c]; k < cellStart[c + 1]; k++) {
                    int node = cellNodes[k];
                    if (x[node] + half[node] > left
                            && x[node] - half[node] < right
                            && y[node] + half[node] > top
                            && y[node] - half[node] < bottom) {
                        found[count++] = node;
                    }
                }
            }
        }
        return count;
    }
}
