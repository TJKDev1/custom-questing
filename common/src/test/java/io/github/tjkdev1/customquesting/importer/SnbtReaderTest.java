package io.github.tjkdev1.customquesting.importer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class SnbtReaderTest {
    @Test
    void newlinesSeparateEntriesLikeCommas() {
        CompoundTag tag = SnbtReader.read("{\n\ta: 1\n\tb: \"two\", c: 'three'\n}\n");

        assertEquals(IntTag.valueOf(1), tag.get("a"));
        assertEquals(StringTag.valueOf("two"), tag.get("b"));
        assertEquals(StringTag.valueOf("three"), tag.get("c"));
    }

    @Test
    void nestingDeeperThanVanillaNbtAllowsFails() {
        String nested = "{ a: " + "[".repeat(600) + "]".repeat(600) + " }";

        assertThrows(IllegalArgumentException.class, () -> SnbtReader.read(nested));
    }

    @Test
    void trueAndFalseAreBytes() {
        CompoundTag tag = SnbtReader.read("{ yes: true, no: false }");

        assertEquals(ByteTag.ONE, tag.get("yes"));
        assertEquals(ByteTag.ZERO, tag.get("no"));
    }

    @Test
    void suffixesPickTheNumberTypeAndOtherDecimalsAreDoubles() {
        CompoundTag tag = SnbtReader.read("{ d: 1.5d, f: 2.5f, l: 3L, plain: -0.5, big: 99999999999, word: 1.2.3 }");

        assertEquals(DoubleTag.valueOf(1.5), tag.get("d"));
        assertEquals(FloatTag.valueOf(2.5F), tag.get("f"));
        assertEquals(LongTag.valueOf(3), tag.get("l"));
        assertEquals(DoubleTag.valueOf(-0.5), tag.get("plain"));
        assertEquals(DoubleTag.valueOf(99999999999.0), tag.get("big"));
        assertEquals(StringTag.valueOf("1.2.3"), tag.get("word"));
    }

    @Test
    void commentLinesAreSkipped() {
        CompoundTag tag = SnbtReader.read("// header\n{\n\t# note\n\ta: 1\n}");

        assertEquals(1, tag.size());
    }

    @Test
    void wordKeysMayContainDots() {
        CompoundTag tag = SnbtReader.read("{ quest.0A.title: \"Iron\" }");

        assertEquals("Iron", tag.getString("quest.0A.title"));
    }

    @Test
    void arraysAndListsRead() {
        CompoundTag tag = SnbtReader.read("{ ids: [I; 1, 2], names: [\"a\"\n\"b\"], empty: [ ] }");

        assertArrayEquals(new int[] {1, 2}, tag.getIntArray("ids"));
        assertEquals(2, tag.getList("names", Tag.TAG_STRING).size());
        assertEquals(0, tag.getList("empty", Tag.TAG_STRING).size());
    }

    @Test
    void escapesInQuotedStringsRead() {
        CompoundTag tag = SnbtReader.read("{ s: \"a\\\"b\\\\c\\nd\" }");

        assertEquals("a\"b\\c\nd", tag.getString("s"));
    }

    @Test
    void errorsNameTheLineAndColumn() {
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> SnbtReader.read("{\n\ta 1\n}"));

        assertEquals("Expected : after a, found 1 at 2:4", error.getMessage());
    }

    @Test
    void listsCantMixTypes() {
        assertThrows(IllegalArgumentException.class, () -> SnbtReader.read("{ l: [1, \"a\"] }"));
    }
}
