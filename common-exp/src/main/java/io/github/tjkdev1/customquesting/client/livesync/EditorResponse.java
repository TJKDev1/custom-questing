package io.github.tjkdev1.customquesting.client.livesync;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

record EditorResponse(int status, String reason, Map<String, String> headers) {
    static EditorResponse error(int status, String reason) {
        return error(status, reason, Map.of());
    }

    static EditorResponse error(int status, String reason, Map<String, String> headers) {
        Map<String, String> closing = new HashMap<>(headers);
        closing.put("Connection", "close");
        closing.put("Content-Length", "0");
        return new EditorResponse(status, reason, Map.copyOf(closing));
    }

    boolean isUpgrade() {
        return status == 101;
    }

    void write(OutputStream out) throws IOException {
        StringBuilder head = new StringBuilder("HTTP/1.1 ")
                .append(status)
                .append(' ')
                .append(reason)
                .append("\r\n");
        headers.forEach(
                (name, value) -> head.append(name).append(": ").append(value).append("\r\n"));
        out.write(head.append("\r\n").toString().getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
    }
}
