import assert from "node:assert/strict";
import { test } from "node:test";
import { strFromU8, strToU8 } from "fflate";
import { differingFields, mergeFields, reload, resolve } from "./reload.ts";

const FOOD = "data/examplepack/customquesting/quest/farming/food.json";
const WOOD = "data/examplepack/customquesting/quest/getting_started/wood.json";

const quest = (fields: object) =>
	strToU8(`${JSON.stringify({ tasks: [{ id: "a", type: "customquesting:checkmark" }], ...fields }, null, 2)}\n`);

test("a file without unsaved changes reloads in place", () => {
	const files = new Map([[FOOD, quest({ title: "Food" })]]);
	const next = new Map([[FOOD, quest({ title: "A varied diet" })]]);
	assert.deepEqual(reload({ files, edits: new Map(), conflicts: [] }, next), {
		files: next,
		edits: new Map(),
		conflicts: [],
	});
});

test("an unsaved file that didn't change on disk keeps its edit", () => {
	const mine = quest({ title: "Mine" });
	const files = new Map([
		[FOOD, quest({ title: "Food" })],
		[WOOD, quest({ title: "Wood" })],
	]);
	const next = new Map([
		[FOOD, quest({ title: "Food" })],
		[WOOD, quest({ title: "Logs" })],
	]);
	const reloaded = reload({ files, edits: new Map([[FOOD, mine]]), conflicts: [] }, next);
	assert.deepEqual(reloaded.edits, new Map([[FOOD, mine]]));
	assert.deepEqual(reloaded.conflicts, []);
});

test("an unsaved file that changed on disk is a conflict merged field by field", () => {
	const files = new Map([[FOOD, quest({ title: "Food", visibility: "secret" })]]);
	const mine = quest({ title: "Mine", visibility: "secret", icon: { id: "minecraft:bread" } });
	const theirs = quest({ title: "Theirs", visibility: "hidden" });
	const reloaded = reload({ files, edits: new Map([[FOOD, mine]]), conflicts: [] }, new Map([[FOOD, theirs]]));
	const conflict = { file: FOOD, mine, theirs };
	assert.deepEqual(reloaded.conflicts, [conflict]);
	assert.deepEqual(differingFields(conflict), [
		{ field: "title", mine: "Mine", theirs: "Theirs" },
		{ field: "visibility", mine: "secret", theirs: "hidden" },
		{ field: "icon", mine: { id: "minecraft:bread" }, theirs: undefined },
	]);
	const merged = mergeFields(conflict, new Set(["title", "icon"]));
	assert.deepEqual(JSON.parse(strFromU8(merged)), {
		title: "Mine",
		icon: { id: "minecraft:bread" },
		visibility: "hidden",
		tasks: [{ id: "a", type: "customquesting:checkmark" }],
	});
	const resolved = resolve(reloaded, FOOD, merged);
	assert.deepEqual(resolved.edits, new Map([[FOOD, merged]]));
	assert.deepEqual(resolved.conflicts, []);
});

test("picking the disk's version drops the edit", () => {
	const theirs = quest({ title: "Theirs" });
	const reloaded = reload(
		{
			files: new Map([[FOOD, quest({ title: "Food" })]]),
			edits: new Map([[FOOD, quest({ title: "Mine" })]]),
			conflicts: [],
		},
		new Map([[FOOD, theirs]]),
	);
	assert.deepEqual(resolve(reloaded, FOOD, undefined), {
		files: new Map([[FOOD, theirs]]),
		edits: new Map(),
		conflicts: [],
	});
});

test("a disk change matching the unsaved edit isn't a conflict", () => {
	const mine = quest({ title: "Mine" });
	const reloaded = reload(
		{ files: new Map([[FOOD, quest({ title: "Food" })]]), edits: new Map([[FOOD, mine]]), conflicts: [] },
		new Map([[FOOD, mine]]),
	);
	assert.deepEqual(reloaded.edits, new Map());
	assert.deepEqual(reloaded.conflicts, []);
});

test("a deleted file drops out, and a deleted unsaved file is a conflict with no fields to merge", () => {
	const mine = quest({ title: "Mine" });
	const files = new Map([
		[FOOD, quest({ title: "Food" })],
		[WOOD, quest({ title: "Wood" })],
	]);
	const reloaded = reload({ files, edits: new Map([[FOOD, mine]]), conflicts: [] }, new Map());
	assert.deepEqual(reloaded.files, new Map());
	const conflict = { file: FOOD, mine, theirs: undefined };
	assert.deepEqual(reloaded.conflicts, [conflict]);
	assert.equal(differingFields(conflict), undefined);
	assert.deepEqual(resolve(reloaded, FOOD, mine).edits, new Map([[FOOD, mine]]));
});

test("a file that isn't a JSON object has no fields to merge", () => {
	assert.equal(differingFields({ file: FOOD, mine: strToU8("{"), theirs: quest({}) }), undefined);
	assert.equal(differingFields({ file: FOOD, mine: strToU8("1e30"), theirs: quest({}) }), undefined);
	assert.equal(
		differingFields({ file: "editor-data/items.json", mine: quest({}), theirs: quest({ title: "x" }) }),
		undefined,
	);
});
