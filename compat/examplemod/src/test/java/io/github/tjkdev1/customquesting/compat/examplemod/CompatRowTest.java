package io.github.tjkdev1.customquesting.compat.examplemod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

// The build copies docs/COMPAT.md into the test resources as COMPAT.md.txt.
class CompatRowTest {
    @Test
    void everyDescriptorHasARowInCompatDoc() throws IOException, URISyntaxException {
        String compat;
        try (InputStream doc = Objects.requireNonNull(getClass().getResourceAsStream("/COMPAT.md.txt"))) {
            compat = new String(doc.readAllBytes(), StandardCharsets.UTF_8);
        }
        URL descriptors = Objects.requireNonNull(getClass().getResource("/customquesting/integrations"));
        try (Stream<Path> files = Files.list(Path.of(descriptors.toURI()))) {
            List<String> withoutRow = files.map(
                            file -> file.getFileName().toString().replace(".properties", ""))
                    .filter(modId -> !hasRow(compat, modId))
                    .toList();
            assertEquals(List.of(), withoutRow, "mod ids with no row in docs/COMPAT.md");
        }
    }

    @Test
    void modIdInTheFirstCellIsARow() {
        assertTrue(hasRow("| Example mod (`examplemod`) | Neither | None |", "examplemod"));
    }

    @Test
    void modIdInAnotherCellIsNotARow() {
        assertFalse(hasRow("| Example mod | `examplemod` | None |", "examplemod"));
    }

    @Test
    void modIdOutsideATableIsNotARow() {
        assertFalse(hasRow("The `examplemod` module is a template.", "examplemod"));
    }

    private static boolean hasRow(String markdown, String modId) {
        Pattern firstCell = Pattern.compile("\\|[^|]*" + Pattern.quote("`" + modId + "`") + "[^|]*\\|.*");
        return markdown.lines().anyMatch(line -> firstCell.matcher(line).matches());
    }
}
