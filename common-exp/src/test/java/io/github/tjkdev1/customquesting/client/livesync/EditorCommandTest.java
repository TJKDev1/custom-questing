package io.github.tjkdev1.customquesting.client.livesync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class EditorCommandTest {
    private final CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
    private final List<Component> feedback = new ArrayList<>();

    EditorCommandTest() {
        EditorCommand.register(dispatcher, (source, message) -> feedback.add(message));
    }

    @AfterEach
    void closeLeftoverSession() throws CommandSyntaxException {
        run("customquesting-editor close");
    }

    @Test
    void openStartsOneSessionAndCloseEndsIt() throws CommandSyntaxException, IOException {
        int port = run("customquesting-editor open");
        assertEquals(port, run("customquesting-editor open"));
        new Socket(EditorServer.LOOPBACK, port).close();

        assertEquals(1, run("customquesting-editor close"));

        assertThrows(IOException.class, () -> new Socket(EditorServer.LOOPBACK, port).close());
        TranslatableContents opened = contents(feedback.get(0));
        assertEquals("customquesting.command.editor_server.open", opened.getKey());
        assertEquals(port, opened.getArgs()[0]);
        assertEquals(43, ((String) opened.getArgs()[1]).length());
        assertEquals(
                "customquesting.command.editor_server.close",
                contents(feedback.get(2)).getKey());
    }

    @Test
    void openTrustsTheHostedEditorOnly() throws CommandSyntaxException, IOException {
        int port = run("customquesting-editor open");
        String token = (String) contents(feedback.get(0)).getArgs()[1];

        assertTrue(handshake(port, token, "https://tjkdev1.github.io").startsWith("HTTP/1.1 101 "));
        assertTrue(handshake(port, token, "https://evil.example").startsWith("HTTP/1.1 403 "));
    }

    @Test
    void closeWithoutASessionSaysSo() throws CommandSyntaxException {
        assertEquals(0, run("customquesting-editor close"));

        assertEquals(
                "customquesting.command.editor_server.not_open",
                contents(feedback.get(0)).getKey());
    }

    private int run(String command) throws CommandSyntaxException {
        return dispatcher.execute(command, new Object());
    }

    private static String handshake(int port, String token, String origin) throws IOException {
        String request = "GET /?token=" + token + " HTTP/1.1\r\nHost: 127.0.0.1:" + port + "\r\nOrigin: " + origin
                + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13"
                + "\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n";
        try (var socket = new Socket(EditorServer.LOOPBACK, port)) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
            byte[] status = new byte[13];
            socket.getInputStream().readNBytes(status, 0, status.length);
            return new String(status, StandardCharsets.ISO_8859_1);
        }
    }

    private static TranslatableContents contents(Component component) {
        return assertInstanceOf(TranslatableContents.class, component.getContents());
    }
}
