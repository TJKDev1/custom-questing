// Breaks text into lines where Minecraft 1.21.1 does: a port of Font.split, which is StringSplitter.splitLines with
// its LineBreakFinder, over StringDecomposer.iterateFormatted. Lines are returned in logical order; the game reorders
// each line for bidi only after it has broken them.

export interface GlyphRange {
	readonly first: number;
	readonly last: number;
	readonly advance: number;
	readonly boldAdvance: number;
}

// Reads editor-data/glyph-widths.json, which /customquesting editor export writes with GlyphWidths.CODEC.
export function parseGlyphWidths(json: unknown): GlyphRange[] {
	const ranges = isRecord(json) ? json.ranges : undefined;
	if (!Array.isArray(ranges)) {
		throw new Error("Glyph widths need a `ranges` list");
	}
	let previousLast = -1;
	return ranges.map((range: unknown, index) => {
		if (
			!isRecord(range) ||
			!Number.isInteger(range.first) ||
			!Number.isInteger(range.last) ||
			typeof range.first !== "number" ||
			typeof range.last !== "number" ||
			typeof range.advance !== "number" ||
			typeof range.bold_advance !== "number"
		) {
			throw new Error(`Glyph width range ${index} needs integer first and last, and numeric advance and bold_advance`);
		}
		if (range.first <= previousLast || range.last < range.first) {
			throw new Error(`Glyph width range ${index} overlaps the one before it or ends before it starts`);
		}
		previousLast = range.last;
		// The game stores advances as floats, so wrap's float sums need float inputs.
		return {
			first: range.first,
			last: range.last,
			advance: Math.fround(range.advance),
			boldAdvance: Math.fround(range.bold_advance),
		};
	});
}

function isRecord(value: unknown): value is Record<string, unknown> {
	return typeof value === "object" && value !== null;
}

const SECTION_SIGN = 0xa7;
const SPACE = 0x20;
const NEWLINE = 0x0a;
const REPLACEMENT_CHARACTER = 0xfffd;
// Formatting codes that change bold: l turns it on, colors and reset turn it off. Every other code, known or not,
// leaves it alone and is skipped with its section sign.
const BOLD_CODE = "l";
const BOLD_OFF_CODES = new Set("0123456789abcdefr");

export function wrap(text: string, width: number, glyphs: readonly GlyphRange[]): string[] {
	const maxWidth = Math.max(width, 1);
	const lines: string[] = [];
	let start = 0;
	let bold = false;
	let brokeAtNewline = false;
	while (start < text.length) {
		const lineBreak = findLineBreak(text, start, bold, maxWidth, glyphs);
		if (lineBreak === undefined) {
			break;
		}
		lines.push(text.slice(start, lineBreak.index));
		const breakChar = text.charCodeAt(lineBreak.index);
		brokeAtNewline = breakChar === NEWLINE;
		start = lineBreak.index + (brokeAtNewline || breakChar === SPACE ? 1 : 0);
		bold = lineBreak.bold;
	}
	if (start < text.length) {
		lines.push(text.slice(start));
	} else if (brokeAtNewline) {
		lines.push("");
	}
	return lines;
}

interface LineBreak {
	readonly index: number;
	readonly bold: boolean;
}

function findLineBreak(
	text: string,
	start: number,
	startBold: boolean,
	maxWidth: number,
	glyphs: readonly GlyphRange[],
): LineBreak | undefined {
	let bold = startBold;
	// Java adds the advances as floats; Math.fround keeps the sum the same.
	let lineWidth = 0;
	let hadNonZeroWidth = false;
	let lastSpace: LineBreak | undefined;
	for (let index = start; index < text.length; index++) {
		const char = text.charCodeAt(index);
		if (char === SECTION_SIGN) {
			if (index + 1 >= text.length) {
				break;
			}
			// Java's Character.toLowerCase; for these codes JavaScript's toLowerCase agrees, including U+212A KELVIN SIGN.
			const code = text.charAt(index + 1).toLowerCase();
			if (code === BOLD_CODE) {
				bold = true;
			} else if (BOLD_OFF_CODES.has(code)) {
				bold = false;
			}
			index++;
			continue;
		}
		const charIndex = index;
		const codePoint = readCodePoint(text, index);
		if (codePoint > 0xffff) {
			index++;
		}
		if (codePoint === NEWLINE) {
			return { index: charIndex, bold };
		}
		if (codePoint === SPACE) {
			lastSpace = { index: charIndex, bold };
		}
		const advance = glyphWidth(glyphs, codePoint, bold);
		lineWidth = Math.fround(lineWidth + advance);
		if (hadNonZeroWidth && lineWidth > maxWidth) {
			return lastSpace ?? { index: charIndex, bold };
		}
		hadNonZeroWidth ||= advance !== 0;
	}
	return undefined;
}

// Unpaired surrogates read as U+FFFD, as StringDecomposer reads them.
function readCodePoint(text: string, index: number): number {
	const codePoint = text.codePointAt(index) ?? REPLACEMENT_CHARACTER;
	return codePoint >= 0xd800 && codePoint <= 0xdfff ? REPLACEMENT_CHARACTER : codePoint;
}

function glyphWidth(glyphs: readonly GlyphRange[], codePoint: number, bold: boolean): number {
	let low = 0;
	let high = glyphs.length - 1;
	while (low <= high) {
		const middle = (low + high) >>> 1;
		const range = glyphs[middle];
		if (range === undefined) {
			break;
		}
		if (codePoint < range.first) {
			high = middle - 1;
		} else if (codePoint > range.last) {
			low = middle + 1;
		} else {
			return bold ? range.boldAdvance : range.advance;
		}
	}
	throw new Error(`No glyph width for U+${codePoint.toString(16).toUpperCase().padStart(4, "0")}`);
}
