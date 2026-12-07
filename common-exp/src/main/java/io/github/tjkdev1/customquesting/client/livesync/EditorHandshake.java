package io.github.tjkdev1.customquesting.client.livesync;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Decides how the editor server answers a request: a WebSocket upgrade, or an error. See docs/EDITORS.md#security.
final class EditorHandshake {
    // RFC 6455, section 1.3.
    private static final String ACCEPT_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final String TOKEN_PARAMETER = "token=";

    private final Set<String> hosts;
    private final Set<String> origins;
    private final byte[] token;

    EditorHandshake(int port, String token, Set<String> hostedOrigins) {
        // An empty token would let a request with an empty token parameter in.
        if (token.isEmpty()) {
            throw new IllegalArgumentException("The session token is empty");
        }
        this.hosts = Set.of("127.0.0.1:" + port, "localhost:" + port);
        Set<String> origins = new HashSet<>(hostedOrigins);
        origins.add("http://127.0.0.1:" + port);
        origins.add("http://localhost:" + port);
        this.origins = Set.copyOf(origins);
        this.token = token.getBytes(StandardCharsets.US_ASCII);
    }

    EditorResponse answer(EditorRequest request) {
        if (!request.method().equals("GET")) {
            return EditorResponse.error(405, "Method Not Allowed");
        }
        // A DNS rebinding page reaches 127.0.0.1 under its own host name, and the browser sends that name.
        if (request.header("host").filter(hosts::contains).isEmpty()) {
            return EditorResponse.error(421, "Misdirected Request");
        }
        // Browsers always send Origin with a WebSocket handshake, so a missing one is never a browser page.
        if (request.header("origin").filter(origins::contains).isEmpty()) {
            return EditorResponse.error(403, "Forbidden");
        }
        if (!hasToken(request.target())) {
            return EditorResponse.error(403, "Forbidden");
        }
        if (request.header("upgrade").filter("websocket"::equalsIgnoreCase).isEmpty()
                || request.header("connection")
                        .filter(EditorHandshake::listsUpgrade)
                        .isEmpty()) {
            return EditorResponse.error(426, "Upgrade Required", Map.of("Upgrade", "websocket"));
        }
        if (request.header("sec-websocket-version").filter("13"::equals).isEmpty()) {
            return EditorResponse.error(426, "Upgrade Required", Map.of("Sec-WebSocket-Version", "13"));
        }
        Optional<String> key = request.header("sec-websocket-key").filter(EditorHandshake::isKey);
        if (key.isEmpty()) {
            return EditorResponse.error(400, "Bad Request");
        }
        return new EditorResponse(
                101,
                "Switching Protocols",
                Map.of("Upgrade", "websocket", "Connection", "Upgrade", "Sec-WebSocket-Accept", accept(key.get())));
    }

    // The editor page reads the token from its URL fragment and passes it here, because a browser's WebSocket
    // constructor can't set headers.
    private boolean hasToken(String target) {
        int query = target.indexOf('?');
        if (query < 0) {
            return false;
        }
        for (String parameter : target.substring(query + 1).split("&", -1)) {
            if (parameter.startsWith(TOKEN_PARAMETER)) {
                byte[] given = parameter.substring(TOKEN_PARAMETER.length()).getBytes(StandardCharsets.US_ASCII);
                // Takes the same time wherever the first differing byte is, so timing doesn't reveal the token.
                return MessageDigest.isEqual(token, given);
            }
        }
        return false;
    }

    private static boolean listsUpgrade(String connection) {
        return Arrays.stream(connection.split(",", -1))
                .anyMatch(option -> option.strip().toLowerCase(Locale.ROOT).equals("upgrade"));
    }

    private static boolean isKey(String key) {
        try {
            return Base64.getDecoder().decode(key).length == 16;
        } catch (IllegalArgumentException notBase64) {
            return false;
        }
    }

    static String accept(String key) {
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-1").digest((key + ACCEPT_GUID).getBytes(StandardCharsets.US_ASCII));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime must provide SHA-1", e);
        }
    }
}
