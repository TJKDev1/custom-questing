import assert from "node:assert/strict";
import { test } from "node:test";
import { changesPack } from "./folder.ts";

const record = (type: FileSystemChangeRecord["type"], path: string, movedFrom?: string): FileSystemChangeRecord => ({
	type,
	relativePathComponents: path.split("/"),
	relativePathMovedFrom: movedFrom?.split("/") ?? null,
});

test("a changed, added or deleted pack file rereads the pack", () => {
	for (const type of ["modified", "appeared", "disappeared"] as const) {
		assert.ok(changesPack([record(type, "data/examplepack/customquesting/quest/farming/food.json")]));
	}
	assert.ok(changesPack([record("modified", "editor-data/items.json")]));
});

test("a file moved out of the pack rereads the pack", () => {
	assert.ok(changesPack([record("moved", "old/food.json", "data/examplepack/customquesting/quest/food.json")]));
});

test("missed changes reread the pack", () => {
	assert.ok(changesPack([record("unknown", "")]));
});

test("changes outside data/ and editor-data/ don't reread the pack", () => {
	assert.ok(!changesPack([record("modified", ".git/index"), record("appeared", "assets/examplepack/lang/en_us.json")]));
});
