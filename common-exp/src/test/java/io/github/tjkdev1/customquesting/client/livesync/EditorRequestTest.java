package io.github.tjkdev1.customquesting.client.livesync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.ProtocolException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EditorRequestTest {
    @Test
    void readsRequestLineAndHeadersWithLowercaseNames() throws IOException {
        EditorRequest request =
                read("GET /socket?token=abc HTTP/1.1\r\nHost: 127.0.0.1:50000\r\nOrigin:  http://x \r\n\r\n");

        assertEquals("GET", request.method());
        assertEquals("/socket?token=abc", request.target());
        assertEquals(Map.of("host", "127.0.0.1:50000", "origin", "http://x"), request.headers());
        assertEquals(Optional.empty(), request.header("upgrade"));
    }

    @Test
    void leavesBytesAfterTheHeadUnread() throws IOException {
        ByteArrayInputStream in = stream("GET / HTTP/1.1\r\nHost: a\r\n\r\nframe");

        EditorRequest.read(in);

        assertEquals("frame", new String(in.readAllBytes(), StandardCharsets.ISO_8859_1));
    }

    @Test
    void findsTheBlankLineAfterAStrayCarriageReturn() throws IOException {
        EditorRequest request = read("GET / HTTP/1.1\r\nA: b\r\r\n\r\n");

        assertEquals("b", request.headers().get("a"));
    }

    @Test
    void readsANulByteAsData() throws IOException {
        assertEquals("a\0b", read("GET / HTTP/1.1\r\nX: a\0b\r\n\r\n").headers().get("x"));
    }

    @Test
    void rejectsARepeatedHeader() {
        assertMalformed("GET / HTTP/1.1\r\nHost: 127.0.0.1:50000\r\nhost: evil.example\r\n\r\n");
    }

    @Test
    void rejectsMalformedHeaderLines() {
        assertMalformed("GET / HTTP/1.1\r\nNo colon here\r\n\r\n");
        assertMalformed("GET / HTTP/1.1\r\n: empty name\r\n\r\n");
        assertMalformed("GET / HTTP/1.1\r\n Folded: value\r\n\r\n");
        assertMalformed("GET / HTTP/1.1\r\nSpace : value\r\n\r\n");
    }

    @Test
    void rejectsAnythingButHttp11() {
        assertMalformed("GET / HTTP/1.0\r\n\r\n");
        assertMalformed("GET /\r\n\r\n");
        assertMalformed("GET  / HTTP/1.1\r\n\r\n");
    }

    @Test
    void rejectsAHeadLongerThanTheLimit() {
        String header = "X: " + "a".repeat(EditorRequest.MAX_HEAD_BYTES) + "\r\n";
        assertMalformed("GET / HTTP/1.1\r\n" + header + "\r\n");
    }

    @Test
    void acceptsAHeadOfExactlyTheLimit() throws IOException {
        String start = "GET / HTTP/1.1\r\nX: ";
        String head = start + "a".repeat(EditorRequest.MAX_HEAD_BYTES - start.length() - 4) + "\r\n\r\n";

        assertEquals(EditorRequest.MAX_HEAD_BYTES, head.length());
        assertEquals(1, read(head).headers().size());
    }

    @Test
    void rejectsAConnectionClosedInsideTheHead() {
        assertMalformed("GET / HTTP/1.1\r\nHost: a\r\n");
    }

    private static EditorRequest read(String head) throws IOException {
        return EditorRequest.read(stream(head));
    }

    private static ByteArrayInputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.ISO_8859_1));
    }

    private static void assertMalformed(String head) {
        assertThrows(ProtocolException.class, () -> read(head));
    }
}
