package io.github.tjkdev1.customquesting.client.livesync;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ProtocolException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

// The request line and headers of one HTTP/1.1 request. The server reads no bodies.
record EditorRequest(String method, String target, Map<String, String> headers) {
    // A browser's WebSocket handshake is under 1 KiB; 8 KiB is the common default limit for a request head.
    static final int MAX_HEAD_BYTES = 8192;

    static EditorRequest read(InputStream in) throws IOException {
        var head = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < 4) {
            int next = in.read();
            if (next < 0) {
                throw new ProtocolException("Connection closed inside the request head");
            }
            if (head.size() == MAX_HEAD_BYTES) {
                throw new ProtocolException("Request head is longer than " + MAX_HEAD_BYTES + " bytes");
            }
            head.write(next);
            matched = next == "\r\n\r\n".charAt(matched) ? matched + 1 : next == '\r' ? 1 : 0;
        }
        return parse(head.toString(StandardCharsets.ISO_8859_1));
    }

    private static EditorRequest parse(String head) throws ProtocolException {
        String[] lines = head.substring(0, head.length() - 4).split("\r\n", -1);
        String[] requestLine = lines[0].split(" ", -1);
        if (requestLine.length != 3 || !requestLine[2].equals("HTTP/1.1")) {
            throw new ProtocolException("Not an HTTP/1.1 request line: " + lines[0]);
        }
        var headers = new HashMap<String, String>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            String name = colon > 0 ? lines[i].substring(0, colon) : "";
            if (name.isEmpty() || !name.strip().equals(name)) {
                throw new ProtocolException("Malformed header line: " + lines[i]);
            }
            // Two Host or Origin headers would let a check read one and a later reader the other.
            if (headers.put(
                            name.toLowerCase(Locale.ROOT),
                            lines[i].substring(colon + 1).strip())
                    != null) {
                throw new ProtocolException("Repeated header: " + name);
            }
        }
        return new EditorRequest(requestLine[0], requestLine[1], Map.copyOf(headers));
    }

    Optional<String> header(String lowercaseName) {
        return Optional.ofNullable(headers.get(lowercaseName));
    }
}
