package io.github.tjkdev1.customquesting.client.livesync;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class EditorSocketTest {
    private static final byte[] MASK = {0x12, 0x34, 0x56, 0x78};

    private static final class Frame {
        final int opcode;
        final byte[] payload;

        Frame(int opcode, byte[] payload) {
            this.opcode = opcode;
            this.payload = payload;
        }

        int closeCode() {
            return (payload[0] & 0xFF) << 8 | (payload[1] & 0xFF);
        }

        String text() {
            return new String(payload, StandardCharsets.UTF_8);
        }
    }

    @Test
    void echoesTextMessagesUntilTheClientCloses() throws IOException {
        List<Frame> frames = serve(
                frame(0x80 | EditorSocket.TEXT, utf8("hello")),
                frame(0x80 | EditorSocket.TEXT, utf8("ünïcode")),
                frame(0x80 | EditorSocket.CLOSE, new byte[] {0x03, (byte) 0xE8}));

        assertEquals(3, frames.size());
        assertEquals("hello", frames.get(0).text());
        assertEquals("ünïcode", frames.get(1).text());
        assertEquals(EditorSocket.CLOSE, frames.get(2).opcode);
        assertEquals(EditorSocket.NORMAL_CLOSURE, frames.get(2).closeCode());
    }

    @Test
    void echoesMessagesThatNeedLongerLengthFields() throws IOException {
        byte[] medium = new byte[200];
        byte[] large = new byte[70_000];
        Arrays.fill(medium, (byte) 'm');
        Arrays.fill(large, (byte) 'l');

        List<Frame> frames = serve(
                frame(0x80 | EditorSocket.TEXT, medium),
                frame(0x80 | EditorSocket.TEXT, large),
                frame(0x80 | EditorSocket.CLOSE, new byte[0]));

        assertArrayEquals(medium, frames.get(0).payload);
        assertArrayEquals(large, frames.get(1).payload);
    }

    @Test
    void writesTheShortestLengthField() throws IOException {
        assertEquals(2 + 125, written(125).length);
        assertEquals(4 + 126, written(126).length);
        assertEquals(4 + 0xFFFF, written(0xFFFF).length);
        assertEquals(10 + 0x10000, written(0x10000).length);
        assertEquals(0xFFFF, parse(written(0xFFFF)).get(0).payload.length);
        assertEquals(0x10000, parse(written(0x10000)).get(0).payload.length);
    }

    @Test
    void answersPingWithPongAndIgnoresPong() throws IOException {
        List<Frame> frames = serve(
                frame(0x80 | EditorSocket.PONG, utf8("ignored")),
                frame(0x80 | EditorSocket.PING, utf8("p")),
                frame(0x80 | EditorSocket.CLOSE, new byte[0]));

        assertEquals(EditorSocket.PONG, frames.get(0).opcode);
        assertEquals("p", frames.get(0).text());
        assertEquals(EditorSocket.CLOSE, frames.get(1).opcode);
    }

    @Test
    void closesOnAnUnmaskedFrame() throws IOException {
        byte[] unmasked = {(byte) (0x80 | EditorSocket.TEXT), 1, 'a'};

        assertClosedWith(EditorSocket.PROTOCOL_ERROR, unmasked);
    }

    @Test
    void closesOnReservedBits() throws IOException {
        assertClosedWith(EditorSocket.PROTOCOL_ERROR, frame(0x80 | 0x40 | EditorSocket.TEXT, utf8("a")));
        assertClosedWith(EditorSocket.PROTOCOL_ERROR, frame(0x80 | 0x10 | EditorSocket.TEXT, utf8("a")));
    }

    @Test
    void closesOnUnknownOpcodes() throws IOException {
        assertClosedWith(EditorSocket.PROTOCOL_ERROR, frame(0x80 | 0x3, utf8("a")));
        assertClosedWith(EditorSocket.PROTOCOL_ERROR, frame(0x80 | 0xB, utf8("a")));
    }

    @Test
    void closesOnInvalidControlFrames() throws IOException {
        assertClosedWith(EditorSocket.PROTOCOL_ERROR, frame(EditorSocket.PING, utf8("not final")));
        assertClosedWith(EditorSocket.PROTOCOL_ERROR, frame(EditorSocket.CLOSE, new byte[0]));
        assertClosedWith(EditorSocket.PROTOCOL_ERROR, frame(0x80 | EditorSocket.PING, new byte[126]));
    }

    @Test
    void acceptsAControlFrameOfExactlyTheLimit() throws IOException {
        List<Frame> frames =
                serve(frame(0x80 | EditorSocket.PING, new byte[125]), frame(0x80 | EditorSocket.CLOSE, new byte[0]));

        assertEquals(125, frames.get(0).payload.length);
    }

    @Test
    void joinsFragmentsWithControlFramesBetweenThem() throws IOException {
        List<Frame> frames = serve(
                frame(EditorSocket.TEXT, utf8("frag")),
                frame(0x80 | EditorSocket.PING, utf8("p")),
                frame(EditorSocket.CONTINUATION, utf8("men")),
                frame(0x80 | EditorSocket.CONTINUATION, utf8("ted")),
                frame(0x80 | EditorSocket.TEXT, utf8("whole")),
                frame(0x80 | EditorSocket.CLOSE, new byte[0]));

        assertEquals(EditorSocket.PONG, frames.get(0).opcode);
        assertEquals("fragmented", frames.get(1).text());
        assertEquals("whole", frames.get(2).text());
        assertEquals(EditorSocket.CLOSE, frames.get(3).opcode);
    }

    @Test
    void closesOnAContinuationWithoutAMessageOrAMessageInsideAnother() throws IOException {
        assertClosedWith(EditorSocket.PROTOCOL_ERROR, frame(0x80 | EditorSocket.CONTINUATION, utf8("a")));
        assertClosedWith(
                EditorSocket.PROTOCOL_ERROR,
                frame(EditorSocket.TEXT, utf8("a")),
                frame(0x80 | EditorSocket.TEXT, utf8("b")));
    }

    @Test
    void closesWhenAContinuationWouldCrossTheLimitBeforeReadingIt() throws IOException {
        assertClosedWith(
                EditorSocket.MESSAGE_TOO_BIG,
                frame(EditorSocket.TEXT, new byte[10]),
                header(0x80 | EditorSocket.CONTINUATION, EditorSocket.MAX_PAYLOAD - 9L));
    }

    @Test
    void closesOnACloseFrameWithAOneBytePayload() throws IOException {
        assertClosedWith(EditorSocket.PROTOCOL_ERROR, frame(0x80 | EditorSocket.CLOSE, new byte[] {0x03}));
    }

    @Test
    void closesOnBinaryMessages() throws IOException {
        assertClosedWith(EditorSocket.UNSUPPORTED_DATA, frame(0x80 | EditorSocket.BINARY, new byte[] {1}));
    }

    @Test
    void closesWhenFragmentsAddUpToMoreThanTheLimit() throws IOException {
        assertClosedWith(
                EditorSocket.MESSAGE_TOO_BIG,
                frame(EditorSocket.TEXT, new byte[EditorSocket.MAX_PAYLOAD]),
                frame(0x80 | EditorSocket.CONTINUATION, new byte[1]));
    }

    @Test
    void closesOnAMessageOverTheLimitBeforeReadingIt() throws IOException {
        assertClosedWith(EditorSocket.MESSAGE_TOO_BIG, header(EditorSocket.TEXT, EditorSocket.MAX_PAYLOAD + 1L));
    }

    @Test
    void acceptsAMessageOfExactlyTheLimit() throws IOException {
        List<Frame> frames = serve(
                frame(0x80 | EditorSocket.TEXT, new byte[EditorSocket.MAX_PAYLOAD]),
                frame(0x80 | EditorSocket.CLOSE, new byte[0]));

        assertEquals(EditorSocket.MAX_PAYLOAD, frames.get(0).payload.length);
    }

    @Test
    void closesOnALengthWithTheTopBitSet() throws IOException {
        assertClosedWith(EditorSocket.PROTOCOL_ERROR, header(EditorSocket.TEXT, Long.MIN_VALUE));
    }

    @Test
    void failsWhenTheConnectionEndsInsideAFrame() {
        byte[] whole = frame(0x80 | EditorSocket.TEXT, utf8("hello"));

        assertThrows(EOFException.class, () -> serve(Arrays.copyOf(whole, whole.length - 1)));
        assertThrows(EOFException.class, () -> serve(Arrays.copyOf(whole, 4)));
        assertThrows(EOFException.class, () -> serve(Arrays.copyOf(whole, 1)));
        assertThrows(EOFException.class, () -> serve(Arrays.copyOf(header(EditorSocket.TEXT, 70_000), 5)));
    }

    private static void assertClosedWith(int code, byte[]... input) throws IOException {
        List<Frame> frames = serve(input);

        assertEquals(1, frames.size());
        assertEquals(EditorSocket.CLOSE, frames.get(0).opcode);
        assertEquals(code, frames.get(0).closeCode());
    }

    private static byte[] written(int length) throws IOException {
        var out = new ByteArrayOutputStream();
        EditorSocket.write(out, EditorSocket.TEXT, new byte[length]);
        return out.toByteArray();
    }

    private static List<Frame> serve(byte[]... frames) throws IOException {
        var in = new ByteArrayOutputStream();
        for (byte[] frame : frames) {
            in.write(frame);
        }
        var out = new ByteArrayOutputStream();
        EditorSocket.serve(new ByteArrayInputStream(in.toByteArray()), out);
        return parse(out.toByteArray());
    }

    private static List<Frame> parse(byte[] bytes) throws IOException {
        var in = new DataInputStream(new ByteArrayInputStream(bytes));
        var frames = new ArrayList<Frame>();
        while (in.available() > 0) {
            int first = in.readUnsignedByte();
            long length = in.readUnsignedByte();
            if (length == 126) {
                length = in.readUnsignedShort();
            } else if (length == 127) {
                length = in.readLong();
            }
            assertEquals(0x80, first & 0xF0, "server frames are final, with no reserved bits");
            frames.add(new Frame(first & 0x0F, in.readNBytes((int) length)));
        }
        return frames;
    }

    private static byte[] frame(int first, byte[] payload) {
        var out = new ByteArrayOutputStream();
        out.writeBytes(header(first, payload.length));
        for (int i = 0; i < payload.length; i++) {
            out.write(payload[i] ^ MASK[i % 4]);
        }
        return out.toByteArray();
    }

    // A masked frame header with the mask key and no payload.
    private static byte[] header(int first, long length) {
        var out = new ByteArrayOutputStream();
        out.write(first);
        if (length < 126 && length >= 0) {
            out.write(0x80 | (int) length);
        } else if (length >= 0 && length <= 0xFFFF) {
            out.write(0x80 | 126);
            out.write((int) (length >>> 8));
            out.write((int) length & 0xFF);
        } else {
            out.write(0x80 | 127);
            for (int shift = 56; shift >= 0; shift -= 8) {
                out.write((int) (length >>> shift) & 0xFF);
            }
        }
        out.writeBytes(MASK);
        return out.toByteArray();
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
