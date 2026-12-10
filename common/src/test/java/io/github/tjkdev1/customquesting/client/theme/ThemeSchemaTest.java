package io.github.tjkdev1.customquesting.client.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ThemeSchemaTest {
    private static Schema schema;

    @BeforeAll
    static void loadSchema() throws IOException {
        try (InputStream stream = Objects.requireNonNull(ThemeSchemaTest.class.getResourceAsStream("/theme.json"))) {
            schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(stream);
        }
    }

    @Test
    void defaultThemeMatchesTheSchema() throws IOException {
        assertEquals(List.of(), schema.validate(ThemeTest.defaultTheme(), InputFormat.JSON));
    }

    @Test
    void partialThemeMatchesTheSchema() {
        assertEquals(
                List.of(), schema.validate("{\"states\":{\"locked\":{\"color\":\"#40FFFFFF\"}}}", InputFormat.JSON));
    }

    @Test
    void schemaRejectsAMalformedColorAtItsPath() {
        List<Error> errors = schema.validate("{\"states\":{\"locked\":{\"color\":\"grey\"}}}", InputFormat.JSON);

        assertEquals(
                List.of("/states/locked/color"),
                errors.stream()
                        .map(error -> error.getInstanceLocation().toString())
                        .toList());
    }

    @Test
    void schemaRejectsAFontThatIsNotAnId() {
        List<Error> errors = schema.validate("{\"font\":\"Comic Sans\"}", InputFormat.JSON);

        assertEquals(
                List.of("/font"),
                errors.stream()
                        .map(error -> error.getInstanceLocation().toString())
                        .toList());
    }

    // The codec ignores keys it doesn't know, so the schema accepts them too.
    @Test
    void schemaAcceptsUnknownKeys() {
        assertEquals(
                List.of(),
                schema.validate(
                        "{\"frame\":\"a\",\"states\":{\"hidden\":{},\"locked\":{\"glow\":true}}}", InputFormat.JSON));
    }
}
