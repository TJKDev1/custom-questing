package io.github.tjkdev1.customquesting.client.editor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

// The text wrapping fixtures in format/fixtures/layout/wrap.json, which the Java and TypeScript wrapping both test
// against: each case's text and width with the lines the game breaks it into, and the widths of the code points the
// cases use.
public record WrapFixtures(GlyphWidths glyphWidths, List<Case> cases) {
    public static final Codec<WrapFixtures> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    GlyphWidths.CODEC.fieldOf("glyph_widths").forGetter(WrapFixtures::glyphWidths),
                    Case.CODEC.listOf().fieldOf("cases").forGetter(WrapFixtures::cases))
            .apply(instance, WrapFixtures::new));

    // Re-measures the widths and re-wraps every case with the splitter, keeping each case's text and width.
    public WrapFixtures regenerate(StringSplitter splitter) {
        GlyphWidths widths = GlyphWidths.measure(
                splitter,
                cases.stream()
                        .flatMapToInt(wrapCase -> wrapCase.text.codePoints())
                        .sorted()
                        .distinct());
        return new WrapFixtures(
                widths,
                cases.stream()
                        .map(wrapCase ->
                                new Case(wrapCase.name, wrapCase.text, wrapCase.width, wrapCase.wrap(splitter)))
                        .toList());
    }

    // The lines are the ones Font.split returns before it reorders them for bidi. Each is a substring of the text with
    // its formatting codes, without the space or newline it broke at.
    public record Case(String name, String text, int width, List<String> lines) {
        static final Codec<Case> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.STRING.fieldOf("name").forGetter(Case::name),
                        Codec.STRING.fieldOf("text").forGetter(Case::text),
                        Codec.INT.fieldOf("width").forGetter(Case::width),
                        Codec.STRING.listOf().fieldOf("lines").forGetter(Case::lines))
                .apply(instance, Case::new));

        public List<String> wrap(StringSplitter splitter) {
            return splitter.splitLines(FormattedText.of(text), width, Style.EMPTY).stream()
                    .map(FormattedText::getString)
                    .toList();
        }
    }
}
