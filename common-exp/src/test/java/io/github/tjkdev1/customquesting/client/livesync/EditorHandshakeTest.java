package io.github.tjkdev1.customquesting.client.livesync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EditorHandshakeTest {
    private static final String TOKEN = "Zm9vYmFyYmF6cXV4cXV1eGNvcmdlZ3JhdWx0Z2FycGx5";
    // The example key from RFC 6455, section 1.3.
    private static final String KEY = "dGhlIHNhbXBsZSBub25jZQ==";

    private final EditorHandshake handshake = new EditorHandshake(50000, TOKEN, Set.of("https://editor.example"));

    @Test
    void validHandshakeSwitchesProtocols() {
        EditorResponse response = handshake.answer(request(Map.of()));

        assertEquals(101, response.status());
        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", response.headers().get("Sec-WebSocket-Accept"));
        assertEquals("websocket", response.headers().get("Upgrade"));
        assertEquals("Upgrade", response.headers().get("Connection"));
    }

    @Test
    void acceptsEitherLoopbackHostName() {
        assertEquals(101, status(Map.of("Host", "localhost:50000")));
        assertEquals(101, status(Map.of("Host", "127.0.0.1:50000")));
    }

    @Test
    void rejectsAnyOtherHost() {
        assertEquals(421, status(Map.of("Host", "evil.example:50000")));
        assertEquals(421, status(Map.of("Host", "127.0.0.1:50001")));
        assertEquals(421, status(Map.of("Host", "127.0.0.1")));
        assertEquals(421, status(Map.of("Host", "[::1]:50000")));
        assertEquals(421, status(Map.of("Host", "")));
    }

    @Test
    void acceptsTheServerItselfAndTheHostedEditorAsOrigin() {
        assertEquals(101, status(Map.of("Origin", "http://127.0.0.1:50000")));
        assertEquals(101, status(Map.of("Origin", "http://localhost:50000")));
        assertEquals(101, status(Map.of("Origin", "https://editor.example")));
    }

    @Test
    void rejectsAnyOtherOrigin() {
        assertEquals(403, status(Map.of("Origin", "https://evil.example")));
        assertEquals(403, status(Map.of("Origin", "http://127.0.0.1:50001")));
        assertEquals(403, status(Map.of("Origin", "http://editor.example")));
        assertEquals(403, status(Map.of("Origin", "null")));
    }

    @Test
    void rejectsAHandshakeWithoutOrigin() {
        Map<String, String> headers = headers(Map.of());
        headers.remove("Origin");

        assertEquals(
                403,
                handshake.answer(request("GET", "/?token=" + TOKEN, headers)).status());
    }

    @Test
    void rejectsAWrongOrMissingToken() {
        assertEquals(403, statusFor("/"));
        assertEquals(403, statusFor("/?"));
        assertEquals(403, statusFor("/?token="));
        assertEquals(403, statusFor("/?token=" + TOKEN.substring(1)));
        assertEquals(403, statusFor("/?token=" + TOKEN + "x"));
        assertEquals(403, statusFor("/?token=" + TOKEN.replace('Z', 'Y')));
        assertEquals(403, statusFor("/?other=" + TOKEN));
        assertEquals(403, statusFor("/" + TOKEN));
    }

    @Test
    void findsTheTokenAmongOtherParameters() {
        assertEquals(101, statusFor("/socket?v=1&token=" + TOKEN + "&x"));
    }

    @Test
    void refusesAnEmptyToken() {
        assertThrows(IllegalArgumentException.class, () -> new EditorHandshake(50000, "", Set.of()));
    }

    @Test
    void rejectsMethodsOtherThanGet() {
        assertEquals(
                405,
                handshake
                        .answer(request("POST", "/?token=" + TOKEN, headers(Map.of())))
                        .status());
    }

    @Test
    void asksForAnUpgradeWhenTheRequestIsNotOne() {
        EditorResponse response = handshake.answer(request(Map.of("Upgrade", "h2c")));

        assertEquals(426, response.status());
        assertEquals("websocket", response.headers().get("Upgrade"));
        assertEquals(426, status(Map.of("Connection", "keep-alive")));
    }

    @Test
    void acceptsUpgradeAmongOtherConnectionOptions() {
        assertEquals(101, status(Map.of("Connection", "keep-alive, Upgrade", "Upgrade", "WebSocket")));
    }

    @Test
    void asksForVersion13() {
        EditorResponse response = handshake.answer(request(Map.of("Sec-WebSocket-Version", "8")));

        assertEquals(426, response.status());
        assertEquals("13", response.headers().get("Sec-WebSocket-Version"));
    }

    @Test
    void rejectsAKeyThatIsNotSixteenBytes() {
        assertEquals(400, status(Map.of("Sec-WebSocket-Key", "not base64!")));
        assertEquals(400, status(Map.of("Sec-WebSocket-Key", "c2hvcnQ=")));
    }

    @Test
    void rejectionsCloseTheConnection() {
        EditorResponse response = handshake.answer(request(Map.of("Host", "evil.example:50000")));

        assertEquals("close", response.headers().get("Connection"));
        assertEquals("0", response.headers().get("Content-Length"));
    }

    private int status(Map<String, String> overrides) {
        return handshake.answer(request(overrides)).status();
    }

    private int statusFor(String target) {
        return handshake.answer(request("GET", target, headers(Map.of()))).status();
    }

    private static EditorRequest request(Map<String, String> overrides) {
        return request("GET", "/?token=" + TOKEN, headers(overrides));
    }

    private static EditorRequest request(String method, String target, Map<String, String> headers) {
        var lowercase = new HashMap<String, String>();
        headers.forEach((name, value) -> lowercase.put(name.toLowerCase(Locale.ROOT), value));
        return new EditorRequest(method, target, lowercase);
    }

    private static Map<String, String> headers(Map<String, String> overrides) {
        var headers = new HashMap<String, String>(Map.of(
                "Host", "127.0.0.1:50000",
                "Origin", "http://127.0.0.1:50000",
                "Upgrade", "websocket",
                "Connection", "Upgrade",
                "Sec-WebSocket-Version", "13",
                "Sec-WebSocket-Key", KEY));
        headers.putAll(overrides);
        return headers;
    }
}
