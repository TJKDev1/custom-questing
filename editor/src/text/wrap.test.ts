import assert from "node:assert/strict";
import { test } from "node:test";
import { type GlyphRange, parseGlyphWidths, wrap } from "./wrap.ts";

// Letters and digits are 6 wide and 7 in bold, the space 4 and 5. U+200C is zero wide; U+FFFD and the emoji are wider.
const GLYPHS: GlyphRange[] = [
	{ first: 0x20, last: 0x20, advance: 4, boldAdvance: 5 },
	{ first: 0x30, last: 0x7a, advance: 6, boldAdvance: 7 },
	{ first: 0x200c, last: 0x200c, advance: 0, boldAdvance: 1 },
	{ first: 0xfffd, last: 0xfffd, advance: 8, boldAdvance: 9 },
	{ first: 0x1f600, last: 0x1f600, advance: 9, boldAdvance: 9.5 },
];

test("breaks at the last space before the line overflows", () => {
	assert.deepEqual(wrap("ab cd ef", 30, GLYPHS), ["ab cd", "ef"]);
});

test("a line exactly as wide as the width fits", () => {
	assert.deepEqual(wrap("abcde", 30, GLYPHS), ["abcde"]);
	assert.deepEqual(wrap("abcde", 29, GLYPHS), ["abcd", "e"]);
});

test("a word wider than the width breaks inside the word", () => {
	assert.deepEqual(wrap("abcdefgh", 20, GLYPHS), ["abc", "def", "gh"]);
});

test("newlines always break, and a trailing one adds an empty line", () => {
	assert.deepEqual(wrap("ab\ncd", 100, GLYPHS), ["ab", "cd"]);
	assert.deepEqual(wrap("ab\n", 100, GLYPHS), ["ab", ""]);
	assert.deepEqual(wrap("\n", 100, GLYPHS), ["", ""]);
	assert.deepEqual(wrap("", 100, GLYPHS), []);
});

test("bold widens glyphs and carries over to the next line", () => {
	assert.deepEqual(wrap("§lab cd", 20, GLYPHS), ["§lab", "cd"]);
	assert.deepEqual(wrap("§lab cd", 13, GLYPHS), ["§la", "b", "c", "d"]);
	assert.deepEqual(wrap("§Lab", 13, GLYPHS), ["§La", "b"]);
});

test("a color code turns bold off", () => {
	assert.deepEqual(wrap("§lab §ccd", 13, GLYPHS), ["§la", "b", "§ccd"]);
});

test("other codes and a trailing section sign take no width", () => {
	assert.deepEqual(wrap("§zab", 12, GLYPHS), ["§zab"]);
	assert.deepEqual(wrap("\u00a7\u212aab", 12, GLYPHS), ["\u00a7\u212aab"]);
	assert.deepEqual(wrap("ab§", 12, GLYPHS), ["ab§"]);
});

test("each line takes at least one glyph that has width", () => {
	assert.deepEqual(wrap("ab", 0, GLYPHS), ["a", "b"]);
	assert.deepEqual(wrap("\u200c\u200cab", 1, GLYPHS), ["\u200c\u200ca", "b"]);
});

test("a surrogate pair is one glyph and an unpaired surrogate reads as U+FFFD", () => {
	assert.deepEqual(wrap("\u{1f600}\u{1f600}", 10, GLYPHS), ["\u{1f600}", "\u{1f600}"]);
	assert.deepEqual(wrap("\ud800\ud800", 10, GLYPHS), ["\ud800", "\ud800"]);
});

test("a code point without a measured width fails loudly", () => {
	assert.throws(() => wrap("é", 100, GLYPHS), /No glyph width for U\+00E9/);
});

test("parseGlyphWidths reads the exported ranges", () => {
	assert.deepEqual(
		parseGlyphWidths({
			ranges: [{ first: 32, last: 33, advance: 4, bold_advance: 5 }],
		}),
		[{ first: 32, last: 33, advance: 4, boldAdvance: 5 }],
	);
});

test("parseGlyphWidths rounds advances to floats, as Java stores them", () => {
	const [range] = parseGlyphWidths({ ranges: [{ first: 32, last: 32, advance: 0.1, bold_advance: 1.1 }] });
	assert.equal(range?.advance, Math.fround(0.1));
	assert.equal(range?.boldAdvance, Math.fround(1.1));
});

test("parseGlyphWidths rejects malformed or overlapping ranges", () => {
	assert.throws(() => parseGlyphWidths([]), /need a `ranges` list/);
	assert.throws(
		() =>
			parseGlyphWidths({
				ranges: [{ first: 1.5, last: 2, advance: 4, bold_advance: 5 }],
			}),
		/range 0/,
	);
	assert.throws(() => parseGlyphWidths({ ranges: [{ first: 1, last: 2, advance: 4 }] }), /range 0/);
	assert.throws(
		() =>
			parseGlyphWidths({
				ranges: [
					{ first: 1, last: 5, advance: 4, bold_advance: 5 },
					{ first: 5, last: 6, advance: 4, bold_advance: 5 },
				],
			}),
		/range 1 overlaps/,
	);
	assert.throws(
		() =>
			parseGlyphWidths({
				ranges: [{ first: 3, last: 2, advance: 4, bold_advance: 5 }],
			}),
		/range 0/,
	);
});
