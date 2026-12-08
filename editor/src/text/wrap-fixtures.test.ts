import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { parseGlyphWidths, wrap } from "./wrap.ts";

// The lines in format/fixtures/layout/wrap.json come from the game's own font. The Java tests check the same file.
const fixtures: unknown = JSON.parse(
	readFileSync(join(import.meta.dirname, "../../../format/fixtures/layout/wrap.json"), "utf8"),
);
assert.ok(typeof fixtures === "object" && fixtures !== null && "glyph_widths" in fixtures && "cases" in fixtures);
assert.ok(Array.isArray(fixtures.cases));
const glyphs = parseGlyphWidths(fixtures.glyph_widths);

const cases: unknown[] = fixtures.cases;
for (const wrapCase of cases) {
	assert.ok(
		typeof wrapCase === "object" &&
			wrapCase !== null &&
			"name" in wrapCase &&
			"text" in wrapCase &&
			"width" in wrapCase &&
			"lines" in wrapCase,
	);
	const { name, text, width, lines } = wrapCase;
	assert.ok(typeof name === "string" && typeof text === "string" && typeof width === "number");
	assert.ok(Array.isArray(lines) && lines.every((line: unknown) => typeof line === "string"));
	test(name, () => {
		assert.deepEqual(wrap(text, width, glyphs), lines);
	});
}
