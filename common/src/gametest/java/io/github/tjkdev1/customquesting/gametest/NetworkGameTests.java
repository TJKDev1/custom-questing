package io.github.tjkdev1.customquesting.gametest;

import com.mojang.authlib.GameProfile;
import io.github.tjkdev1.customquesting.network.ProtocolCheck;
import io.github.tjkdev1.customquesting.network.ProtocolVersion;
import io.github.tjkdev1.customquesting.network.ServerBoundPayloads;
import io.github.tjkdev1.customquesting.platform.Platform;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

// scripts/check_production_server.py joins a production server on each loader with a client without the mod, one with
// another protocol and one with the same protocol. These tests cover what a join can't show.
public final class NetworkGameTests {
    private static final String BATCH = "customquesting";

    private NetworkGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(
                test(
                        emptyStructure,
                        "network.refusalsreadtheserverslangfile",
                        NetworkGameTests::refusalsReadTheServersLangFile),
                test(
                        emptyStructure,
                        "network.serverboundhandlersskipplayerswholeft",
                        NetworkGameTests::serverBoundHandlersSkipPlayersWhoLeft),
                test(
                        emptyStructure,
                        "network.protocolcheckacceptsoneanswerafteritasks",
                        NetworkGameTests::protocolCheckAcceptsOneAnswerAfterItAsks));
    }

    private static TestFunction test(String emptyStructure, String name, Consumer<GameTestHelper> body) {
        return new TestFunction(BATCH, name, emptyStructure, 100, 0L, true, body);
    }

    // A client without the mod shows the fallback, so the server's lang file has to be loaded for it to read as text.
    private static void refusalsReadTheServersLangFile(GameTestHelper helper) {
        String server = Platform.CURRENT.modVersion();
        Component mismatch = new ProtocolVersion(ProtocolVersion.PROTOCOL + 1, "0.0.1")
                .refusal(ProtocolVersion.current())
                .orElseThrow(() -> new IllegalStateException("A client with another protocol wasn't refused"));
        helper.assertValueEqual(
                fallback(mismatch),
                "This server runs Custom Questing %1$s and you have %2$s. Install %1$s to join.",
                "the protocol mismatch fallback");
        helper.assertValueEqual(
                mismatch.getString(),
                "This server runs Custom Questing " + server + " and you have 0.0.1. Install " + server + " to join.",
                "the protocol mismatch message");
        Component missing = ProtocolVersion.missingModRefusal(server);
        helper.assertValueEqual(
                fallback(missing),
                "This server needs Custom Questing %s. Install it to join.",
                "the missing mod fallback");
        helper.succeed();
    }

    private static String fallback(Component message) {
        if (!(message.getContents() instanceof TranslatableContents contents) || contents.getFallback() == null) {
            throw new IllegalStateException("Expected a translatable message with a fallback: " + message);
        }
        return contents.getFallback();
    }

    private static void serverBoundHandlersSkipPlayersWhoLeft(GameTestHelper helper) {
        List<ServerPlayer> handled = new ArrayList<>();
        BiConsumer<String, ServerPlayer> handler =
                ServerBoundPayloads.onlyFromJoined((payload, player) -> handled.add(player));
        ServerPlayer player = TestPlayers.join(helper.getLevel().getServer());
        try {
            handler.accept("payload", player);
            helper.assertValueEqual(handled, List.of(player), "players handled while joined");
        } finally {
            TestPlayers.leave(player);
        }
        handler.accept("payload", player);
        helper.assertValueEqual(handled, List.of(player), "players handled after leaving");
        helper.succeed();
    }

    private static void protocolCheckAcceptsOneAnswerAfterItAsks(GameTestHelper helper) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "test-player");
        ServerConfigurationPacketListenerImpl listener = new ServerConfigurationPacketListenerImpl(
                helper.getLevel().getServer(),
                new Connection(PacketFlow.SERVERBOUND),
                CommonListenerCookie.createInitial(profile, false));
        ProtocolCheck check = new ProtocolCheck(listener);
        ProtocolVersion server = ProtocolVersion.current();
        Optional<Component> unasked = Optional.of(ProtocolVersion.unaskedRefusal());
        helper.assertValueEqual(
                ProtocolCheck.refusal(listener, server), unasked, "the refusal of an answer before the server asked");

        List<Packet<?>> sent = new ArrayList<>();
        check.start(sent::add);
        helper.assertTrue(
                sent.size() == 1
                        && sent.getFirst() instanceof ClientboundCustomPayloadPacket packet
                        && packet.payload().equals(server),
                "Expected the check to send the server's ProtocolVersion, sent " + sent);
        helper.assertValueEqual(
                ProtocolCheck.refusal(listener, server),
                Optional.empty(),
                "the refusal of the first answer after the server asked");
        helper.assertValueEqual(ProtocolCheck.refusal(listener, server), unasked, "the refusal of a second answer");

        ProtocolVersion other = new ProtocolVersion(ProtocolVersion.PROTOCOL + 1, "0.0.1");
        check.start(sent::add);
        helper.assertValueEqual(
                ProtocolCheck.refusal(listener, other),
                other.refusal(server),
                "the refusal of an answer with another protocol");
        helper.succeed();
    }
}
