package io.github.tjkdev1.customquesting.client.livesync;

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
}
