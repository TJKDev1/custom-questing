import assert from "node:assert/strict";
import { test } from "node:test";
import type { Chapter, Pack } from "../pack/pack.ts";
import { chapterRows, rowWindow, shownChapter } from "./rows.ts";

function packWith(chapters: Chapter[]): Pack {
	return {
		files: { paths: [], listQuests: async () => [], read: () => Promise.reject(new Error("no files")) },
		book: "examplepack:main",
		groups: [
			{ id: "basics", title: "Basics" },
			{ id: "empty", title: "Empty" },
			{ id: "beyond", title: "Beyond" },
		],
		chapters,
		errors: [],
		editorData: [],
	};
}

const chapter = (id: string, order: number, group?: string): Chapter => ({ id, title: id, order, group });

test("chapters without a group come first, then each group in the book's order, each sorted by order, path and namespace", () => {
	const rows = chapterRows(
		packWith([
			chapter("a:nether", 2, "beyond"),
			chapter("a:farming", 1, "basics"),
			chapter("a:start", 0, "basics"),
			chapter("b:a", 5),
			chapter("a:b", 5),
			chapter("c:a", 5),
			chapter("a:stray", -1, "unknown"),
		]),
	);
	assert.deepEqual(
		rows.map((row) => (row.kind === "group" ? `# ${row.title}` : row.id)),
		["a:stray", "b:a", "c:a", "a:b", "# Basics", "a:start", "a:farming", "# Beyond", "a:nether"],
	);
});

test("a group id the book lists twice shows its chapters once, under the first entry", () => {
	const pack = packWith([chapter("a:start", 0, "basics"), chapter("a:farming", 1, "basics")]);
	pack.groups = [
		{ id: "basics", title: "Basics" },
		{ id: "beyond", title: "Beyond" },
		{ id: "basics", title: "Basics again" },
	];
	assert.deepEqual(
		chapterRows(pack).map((row) => (row.kind === "group" ? `# ${row.title}` : row.id)),
		["# Basics", "a:start", "a:farming"],
	);
});

test("the shown chapter is the selected one, else the first chapter row", () => {
	const rows = chapterRows(packWith([chapter("a:start", 0, "basics"), chapter("a:farming", 1, "basics")]));
	assert.equal(shownChapter(rows, undefined), "a:start");
	assert.equal(shownChapter(rows, "a:farming"), "a:farming");
	assert.equal(shownChapter([], undefined), undefined);
});

test("after a reread drops the selected chapter, the first chapter row is shown", () => {
	const reread = chapterRows(packWith([chapter("a:start", 0, "basics")]));
	assert.equal(shownChapter(reread, "a:farming"), "a:start");
});

const size = { rowHeight: 24, height: 600, overscan: 10 };

test("at the top of the list, the window starts at the first row and ends overscan rows past the view", () => {
	assert.deepEqual(rowWindow(0, 200, size), { first: 0, last: 35 });
});

test("in the middle of the list, the window spans overscan rows past each edge of the view", () => {
	assert.deepEqual(rowWindow(100 * 24, 200, size), { first: 90, last: 135 });
	assert.deepEqual(rowWindow(100 * 24 + 12, 200, size), { first: 90, last: 136 });
});

test("at the end of the list, the window stops at the last row", () => {
	assert.deepEqual(rowWindow(200 * 24 - 600, 200, size), { first: 165, last: 200 });
});

test("with fewer rows than fit, the window holds every row", () => {
	assert.deepEqual(rowWindow(0, 5, size), { first: 0, last: 5 });
	assert.deepEqual(rowWindow(0, 0, size), { first: 0, last: 0 });
});
