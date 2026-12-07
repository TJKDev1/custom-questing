package io.github.tjkdev1.customquesting.client.livesync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EditorResponseTest {
    @Test
    void writesTheStatusLineHeadersAndABlankLine() throws IOException {
        var out = new ByteArrayOutputStream();

        new EditorResponse(101, "Switching Protocols", Map.of("Upgrade", "websocket")).write(out);

        assertEquals(
                "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n\r\n",
                out.toString(StandardCharsets.ISO_8859_1));
    }

    @Test
    void onlySwitchingProtocolsIsAnUpgrade() {
        assertTrue(new EditorResponse(101, "Switching Protocols", Map.of()).isUpgrade());
        assertFalse(EditorResponse.error(403, "Forbidden").isUpgrade());
    }
}
