package io.github.tjkdev1.customquesting.client.livesync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.random.RandomGenerator;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

// Runs the server on real sockets, with the JDK's WebSocket client as an independent implementation of RFC 6455.
class EditorServerTest {
    private static final String TOKEN = "test-token";

    @Test
    void listensOnlyOn127001() throws IOException {
        try (EditorServer server = EditorServer.start(Set.of())) {
            assertEquals("127.0.0.1", server.address().getHostAddress());
            Optional<InetAddress> lan = NetworkInterface.networkInterfaces()
                    .flatMap(NetworkInterface::inetAddresses)
                    .filter(address -> address instanceof Inet4Address && !address.isLoopbackAddress())
                    .findFirst();
            assumeTrue(lan.isPresent(), "no network address besides loopback");
            // Refused, or timed out on an adapter that is down: either way nothing answers on that address.
            try (var socket = new Socket()) {
                assertThrows(
                        IOException.class, () -> socket.connect(new InetSocketAddress(lan.get(), server.port()), 2000));
            }
        }
    }

    @Test
    void picksARandomPortInTheDynamicRange() {
        try (EditorServer first = EditorServer.start(Set.of());
                EditorServer second = EditorServer.start(Set.of())) {
            for (EditorServer server : Set.of(first, second)) {
                assertTrue(server.port() >= EditorServer.FIRST_PORT, "port " + server.port());
                assertTrue(server.port() < EditorServer.FIRST_PORT + EditorServer.PORT_COUNT, "port " + server.port());
            }
            assertNotEquals(first.token(), second.token());
            assertEquals(43, first.token().length());
        }
    }

    @Test
    void randomPortsCoverTheWholeDynamicRange() {
        assertEquals(49152, EditorServer.randomPorts(fixed(0)).getAsInt());
        assertEquals(
                65535,
                EditorServer.randomPorts(fixed(EditorServer.PORT_COUNT - 1)).getAsInt());
    }

    @Test
    void triesAnotherPortWhenOneIsTaken() throws IOException {
        try (var taken = new ServerSocket(0, 1, EditorServer.LOOPBACK)) {
            int free = freePort();
            int[] ports = new int[] {taken.getLocalPort(), free};
            int[] next = new int[] {0};
            try (EditorServer server =
                    EditorServer.start(Set.of(), TOKEN, () -> ports[next[0]++], EditorServer.HANDSHAKE_TIMEOUT)) {
                assertEquals(free, server.port());
            }
        }
    }

    @Test
    void givesUpWhenEveryPortItTriesIsTaken() throws IOException {
        try (var taken = new ServerSocket(0, 1, EditorServer.LOOPBACK)) {
            int[] attempts = new int[] {0};
            UncheckedIOException thrown = assertThrows(
                    UncheckedIOException.class,
                    () -> EditorServer.start(
                            Set.of(),
                            TOKEN,
                            () -> {
                                attempts[0]++;
                                return taken.getLocalPort();
                            },
                            EditorServer.HANDSHAKE_TIMEOUT));
            assertTrue(String.valueOf(thrown.getMessage()).contains("127.0.0.1"));
            assertEquals(EditorServer.BIND_ATTEMPTS, attempts[0]);
        }
    }

    @Test
    void echoesMessagesForAnAllowedOrigin() throws Exception {
        try (EditorServer server = EditorServer.start(
                Set.of("https://editor.example"), TOKEN, EditorServerTest::freePort, EditorServer.HANDSHAKE_TIMEOUT)) {
            Collector listener = new Collector();
            WebSocket socket =
                    connect(server, "https://editor.example", TOKEN, listener).get(10, TimeUnit.SECONDS);
            socket.sendText("hello", true).get(10, TimeUnit.SECONDS);

            assertEquals("hello", listener.message.get(10, TimeUnit.SECONDS));
            socket.sendClose(WebSocket.NORMAL_CLOSURE, "").get(10, TimeUnit.SECONDS);
            assertEquals(WebSocket.NORMAL_CLOSURE, listener.closed.get(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void refusesAnotherOriginOrToken() throws Exception {
        try (EditorServer server =
                EditorServer.start(Set.of(), TOKEN, EditorServerTest::freePort, EditorServer.HANDSHAKE_TIMEOUT)) {
            String self = "http://127.0.0.1:" + server.port();

            assertEquals(403, handshakeStatus(connect(server, "https://evil.example", TOKEN, new Collector())));
            assertEquals(403, handshakeStatus(connect(server, self, "wrong", new Collector())));
        }
    }

    @Test
    void refusesAnotherHost() throws IOException {
        try (EditorServer server =
                EditorServer.start(Set.of(), TOKEN, EditorServerTest::freePort, EditorServer.HANDSHAKE_TIMEOUT)) {
            String request = "GET /?token=" + TOKEN + " HTTP/1.1\r\nHost: evil.example:" + server.port()
                    + "\r\nOrigin: http://127.0.0.1:" + server.port()
                    + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13"
                    + "\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n";

            assertTrue(exchange(server, request).startsWith("HTTP/1.1 421 "));
        }
    }

    @Test
    void dropsAConnectionThatTakesTooLongForItsHandshake() throws Exception {
        try (EditorServer server =
                        EditorServer.start(Set.of(), TOKEN, EditorServerTest::freePort, Duration.ofMillis(300));
                Socket socket = new Socket(EditorServer.LOOPBACK, server.port())) {
            socket.setSoTimeout(5000);
            // One byte every 50 ms for a second, as a slow client would send its handshake.
            for (int i = 0; i < 20; i++) {
                try {
                    socket.getOutputStream().write('G');
                } catch (IOException closed) {
                    break;
                }
                Thread.sleep(50);
            }

            // The server closed the connection: an end of stream, or a reset because it left our bytes unread. A
            // per-read timeout would still be waiting, and this read would time out instead.
            int next;
            try {
                next = socket.getInputStream().read();
            } catch (SocketException reset) {
                next = -1;
            }
            assertEquals(-1, next);
        }
    }

    @Test
    void closesTheConnectionAfterAMalformedRequest() throws IOException {
        try (EditorServer server =
                EditorServer.start(Set.of(), TOKEN, EditorServerTest::freePort, EditorServer.HANDSHAKE_TIMEOUT)) {
            assertEquals("", exchange(server, "not http\r\n\r\n"));
        }
    }

    @Test
    void closingTheSessionEndsOpenConnectionsAndStopsListening() throws Exception {
        EditorServer server =
                EditorServer.start(Set.of(), TOKEN, EditorServerTest::freePort, EditorServer.HANDSHAKE_TIMEOUT);
        Collector listener = new Collector();
        connect(server, "http://localhost:" + server.port(), TOKEN, listener).get(10, TimeUnit.SECONDS);

        server.close();

        listener.closed.get(10, TimeUnit.SECONDS);
        // Refused, or on a slow machine timed out: either way nothing listens any more.
        try (var socket = new Socket()) {
            assertThrows(
                    IOException.class,
                    () -> socket.connect(new InetSocketAddress(EditorServer.LOOPBACK, server.port()), 5000));
        }
    }

    private static CompletableFuture<WebSocket> connect(
            EditorServer server, String origin, String token, WebSocket.Listener listener) {
        return HttpClient.newHttpClient()
                .newWebSocketBuilder()
                .header("Origin", origin)
                .buildAsync(URI.create("ws://127.0.0.1:" + server.port() + "/?token=" + token), listener);
    }

    private static int handshakeStatus(CompletableFuture<WebSocket> connecting) throws Exception {
        ExecutionException failure = assertThrows(ExecutionException.class, () -> connecting.get(10, TimeUnit.SECONDS));
        return assertInstanceOf(WebSocketHandshakeException.class, failure.getCause())
                .getResponse()
                .statusCode();
    }

    private static String exchange(EditorServer server, String request) throws IOException {
        try (var socket = new Socket(EditorServer.LOOPBACK, server.port())) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    // A generator whose bounded draws always return the given value.
    private static RandomGenerator fixed(int value) {
        return new RandomGenerator() {
            @Override
            public long nextLong() {
                throw new UnsupportedOperationException("only nextInt(bound) is drawn");
            }

            @Override
            public int nextInt(int bound) {
                assertEquals(EditorServer.PORT_COUNT, bound);
                return value;
            }
        };
    }

    private static int freePort() {
        try (var socket = new ServerSocket(0, 1, EditorServer.LOOPBACK)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final class Collector implements WebSocket.Listener {
        final CompletableFuture<String> message = new CompletableFuture<>();
        final CompletableFuture<Integer> closed = new CompletableFuture<>();

        @Override
        public @Nullable CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            message.complete(data.toString());
            socket.request(1);
            return null;
        }

        @Override
        public @Nullable CompletionStage<?> onClose(WebSocket socket, int statusCode, String reason) {
            closed.complete(statusCode);
            return null;
        }

        @Override
        public void onError(WebSocket socket, Throwable error) {
            closed.complete(-1);
        }
    }
}
