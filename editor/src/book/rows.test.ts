import assert from "node:assert/strict";
import { test } from "node:test";
import type { Chapter, Pack } from "../pack/pack.ts";
import { chapterRows } from "./rows.ts";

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
