package io.github.tjkdev1.customquesting.client.livesync;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

// One WebSocket connection after the handshake (RFC 6455). The spike echoes text messages back.
final class EditorSocket {
    static final int CONTINUATION = 0x0;
    static final int TEXT = 0x1;
    static final int BINARY = 0x2;
    static final int CLOSE = 0x8;
    static final int PING = 0x9;
    static final int PONG = 0xA;

    static final int NORMAL_CLOSURE = 1000;
    static final int PROTOCOL_ERROR = 1002;
    static final int UNSUPPORTED_DATA = 1003;
    static final int MESSAGE_TOO_BIG = 1009;

    // A message carries one edit or one quest file, which stays far below this.
    static final int MAX_PAYLOAD = 1 << 20;

    // Control frames carry at most 125 bytes; RFC 6455, section 5.5.
    private static final int MAX_CONTROL_PAYLOAD = 125;

    private EditorSocket() {}

    // Returns when either side closes the connection.
    static void serve(InputStream in, OutputStream out) throws IOException {
        // The fragments of a text message received so far, or null between messages.
        ByteArrayOutputStream message = null;
        while (true) {
            int first = readByte(in);
            int second = readByte(in);
            boolean fin = (first & 0x80) != 0;
            int opcode = first & 0x0F;
            long length = second & 0x7F;
            if (length == 126) {
                length = readUnsigned(in, 2);
            } else if (length == 127) {
                length = readUnsigned(in, 8);
            }
            boolean control = opcode >= CLOSE;
            // Clients must mask every frame, the reserved bits mean extensions and none were negotiated, and a 64-bit
            // length must leave its top bit clear.
            if ((second & 0x80) == 0
                    || (first & 0x70) != 0
                    || length < 0
                    || (control && (!fin || length > MAX_CONTROL_PAYLOAD))) {
                close(out, PROTOCOL_ERROR);
                return;
            }
            // Checked before reading the payload, so a message over the limit is never buffered.
            long buffered = opcode == CONTINUATION && message != null ? message.size() : 0;
            if (buffered + length > MAX_PAYLOAD) {
                close(out, MESSAGE_TOO_BIG);
                return;
            }
            byte[] mask = in.readNBytes(4);
            byte[] payload = in.readNBytes((int) length);
            if (mask.length < 4 || payload.length < length) {
                throw new EOFException("Connection closed inside a frame");
            }
            for (int i = 0; i < payload.length; i++) {
                payload[i] ^= mask[i % 4];
            }
            switch (opcode) {
                case TEXT, CONTINUATION -> {
                    // A continuation needs a message to continue, and a new message can't start inside another.
                    if ((opcode == CONTINUATION) != (message != null)) {
                        close(out, PROTOCOL_ERROR);
                        return;
                    }
                    if (message == null) {
                        message = new ByteArrayOutputStream();
                    }
                    message.write(payload);
                    if (fin) {
                        write(out, TEXT, message.toByteArray());
                        message = null;
                    }
                }
                case PING -> write(out, PONG, payload);
                case PONG -> {}
                // A close payload is empty or starts with a two-byte status code; RFC 6455, section 5.5.1.
                case CLOSE -> {
                    close(out, payload.length == 1 ? PROTOCOL_ERROR : NORMAL_CLOSURE);
                    return;
                }
                // The editor protocol is JSON text.
                case BINARY -> {
                    close(out, UNSUPPORTED_DATA);
                    return;
                }
                default -> {
                    close(out, PROTOCOL_ERROR);
                    return;
                }
            }
        }
    }

    static void write(OutputStream out, int opcode, byte[] payload) throws IOException {
        out.write(0x80 | opcode);
        if (payload.length < 126) {
            out.write(payload.length);
        } else if (payload.length <= 0xFFFF) {
            out.write(126);
            out.write(payload.length >>> 8);
            out.write(payload.length & 0xFF);
        } else {
            out.write(127);
            for (int shift = 56; shift >= 0; shift -= 8) {
                out.write((int) ((long) payload.length >>> shift) & 0xFF);
            }
        }
        out.write(payload);
        out.flush();
    }

    private static void close(OutputStream out, int code) throws IOException {
        write(out, CLOSE, new byte[] {(byte) (code >>> 8), (byte) code});
    }

    private static int readByte(InputStream in) throws IOException {
        int next = in.read();
        if (next < 0) {
            throw new EOFException("Connection closed");
        }
        return next;
    }

    private static long readUnsigned(InputStream in, int bytes) throws IOException {
        long value = 0;
        for (int i = 0; i < bytes; i++) {
            value = value << 8 | readByte(in);
        }
        return value;
    }
}
