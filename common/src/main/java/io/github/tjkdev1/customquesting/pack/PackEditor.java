package io.github.tjkdev1.customquesting.pack;

import com.mojang.datafixers.util.Either;
import io.github.tjkdev1.customquesting.network.FileEdit;
import io.github.tjkdev1.customquesting.network.FileEditResult;
import io.github.tjkdev1.customquesting.network.FileEditResult.Outcome;
import io.github.tjkdev1.customquesting.network.ServerBoundPayloads;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import io.github.tjkdev1.customquesting.quest.CanonicalWriter;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import net.minecraft.FileUtil;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.thread.ProcessorMailbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Applies in-game edits to the pack folder: checks each FileEdit, writes it in canonical form, logs it and runs the
// quest-only reload. See docs/EDITORS.md#security.
public final class PackEditor {
    private static final Logger LOGGER = LoggerFactory.getLogger(PackEditor.class);
    public static final int MAX_EDITS = 20;
    private static final long WINDOW_NANOS = TimeUnit.SECONDS.toNanos(10);
    private static final String LOG = "logs/customquesting-edits.log";

    private final QuestLoader loader;
    private final BiConsumer<ServerPlayer, FileEditResult> reply;
    // One write at a time, so an edit's hash check never runs while another edit is writing the same file.
    private final ProcessorMailbox<Runnable> writes = ProcessorMailbox.create(Util.ioPool(), "customquesting-edits");
    private final Map<UUID, Window> windows = new HashMap<>();

    public PackEditor(QuestLoader loader, BiConsumer<ServerPlayer, FileEditResult> reply) {
        this.loader = loader;
        this.reply = reply;
    }

    public static void register(QuestLoader loader) {
        Platform.CURRENT.registerClientBound(FileEditResult.TYPE, FileEditResult.STREAM_CODEC);
        PackEditor editor = new PackEditor(loader, Platform.CURRENT::send);
        ServerBoundPayloads.register(FileEdit.TYPE, FileEdit.STREAM_CODEC, editor::edit);
    }

    public static Path log(MinecraftServer server) {
        return server.getServerDirectory().resolve(LOG);
    }

    // Lowercase hex SHA-256 of a file's bytes, the base hash an edit carries.
    public static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime has SHA-256", e);
        }
    }

    // Runs on the server thread. The file is checked against its base hash and written on an IO thread, then the
    // reload and the reply run on the server thread again.
    public void edit(FileEdit edit, ServerPlayer player) {
        ResourceLocation file = edit.file();
        if (!Platform.CURRENT.hasPermission(player.createCommandSourceStack(), QuestPermission.EDIT)) {
            reject(player, file, Outcome.NO_PERMISSION);
            return;
        }
        if (isRateLimited(player.getUUID())) {
            reject(player, file, Outcome.RATE_LIMITED);
            return;
        }
        Optional<Path> path = loader.folderFile(file);
        if (path.isEmpty()) {
            reject(player, file, Outcome.NOT_A_QUEST_FILE);
            return;
        }
        Either<String, DecodeError> canonical = loader.canonical(file, edit.content(), player.server.registryAccess());
        Optional<DecodeError> error = canonical.right();
        if (error.isPresent()) {
            DecodeError invalid = error.get();
            Component reason =
                    Component.translatable(invalid.translationKey(), file.toString(), invalid.path(), invalid.value());
            reply.accept(
                    player,
                    new FileEditResult(
                            file,
                            Outcome.INVALID,
                            Component.translatable("customquesting.error.edit_invalid", file.toString(), reason),
                            ""));
            return;
        }
        String text = canonical.left().orElseThrow();
        // Canonical form can be longer than what the player sent, and a file over the limit can't be edited again.
        if (text.getBytes(StandardCharsets.UTF_8).length > FileEdit.MAX_BYTES) {
            reject(player, file, Outcome.TOO_LARGE);
            return;
        }
        MinecraftServer server = player.server;
        UUID id = player.getUUID();
        String name = player.getGameProfile().getName();
        writes.tell(() -> {
            FileEditResult result = write(log(server), name, id, edit, path.get(), text);
            server.execute(() -> {
                if (result.outcome() == Outcome.ACCEPTED) {
                    loader.reloadChanged(server);
                }
                ServerPlayer online = server.getPlayerList().getPlayer(id);
                if (online != null) {
                    reply.accept(online, result);
                }
            });
        });
    }

    static FileEditResult write(Path log, String name, UUID id, FileEdit edit, Path path, String text) {
        ResourceLocation file = edit.file();
        try {
            boolean exists = Files.exists(path);
            byte[] current = exists ? Files.readAllBytes(path) : new byte[0];
            if (current.length > FileEdit.MAX_BYTES) {
                return result(file, Outcome.TOO_LARGE, "");
            }
            String hash = exists ? hash(current) : "";
            if (!hash.equals(edit.baseHash())) {
                return result(file, Outcome.STALE, new String(current, StandardCharsets.UTF_8));
            }
            FileUtil.createDirectoriesSafe(path.getParent());
            CanonicalWriter.write(path, text);
        } catch (IOException | UncheckedIOException e) {
            LOGGER.error("Can't write {}, edited by {}", path, name, e);
            return result(file, Outcome.WRITE_FAILED, "");
        }
        try {
            FileUtil.createDirectoriesSafe(log.getParent());
            Files.writeString(
                    log,
                    Instant.now() + " " + name + " " + id + " " + file + "\n",
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOGGER.error("Wrote {}, edited by {}, but can't log the edit in {}", path, name, log, e);
        }
        return new FileEditResult(
                file, Outcome.ACCEPTED, Component.translatable("customquesting.editor.saved", file.toString()), "");
    }

    private void reject(ServerPlayer player, ResourceLocation file, Outcome outcome) {
        reply.accept(player, result(file, outcome, ""));
    }

    private static FileEditResult result(ResourceLocation file, Outcome outcome, String current) {
        String key = "customquesting.error.edit_" + outcome.name().toLowerCase(Locale.ROOT);
        return new FileEditResult(file, outcome, Component.translatable(key, file.toString()), current);
    }

    // Every edit from a player with permission counts, rejected or not.
    boolean isRateLimited(UUID player) {
        long now = Util.getNanos();
        Window window = windows.get(player);
        if (window == null || now - window.start() >= WINDOW_NANOS) {
            window = new Window(now, 0);
        }
        windows.put(player, new Window(window.start(), window.edits() + 1));
        return window.edits() >= MAX_EDITS;
    }

    private record Window(long start, int edits) {}
}
