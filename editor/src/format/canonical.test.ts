import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { canonicalText } from "./canonical.ts";

// The Java tests check that the mod's CanonicalWriter gives back the same files.
const pack = join(import.meta.dirname, "../../../format/fixtures/canonical/data/examplepack/customquesting");

for (const file of readdirSync(pack, { recursive: true, encoding: "utf8" })) {
	if (!file.endsWith(".json")) {
		continue;
	}
	const kind = file.split(/[/\\]/)[0];
	assert.ok(kind === "book" || kind === "chapter" || kind === "quest");
	test(file, () => {
		const text = readFileSync(join(pack, file), "utf8");
		assert.equal(canonicalText(JSON.parse(text), `${kind}.json`), text);
	});
}

test("keys follow the schema and defaults are left out", () => {
	const book = {
		book_item: false,
		keybind: true,
		chapter_groups: [{ title: "Basics", id: "basics" }],
		experimental: false,
		format: 1,
	};
	assert.equal(
		canonicalText(book, "book.json"),
		'{\n  "format": 1,\n  "chapter_groups": [\n    {\n      "id": "basics",\n      "title": "Basics"\n    }\n  ]\n}\n',
	);
});

test("keys the schema doesn't name keep their order after the named ones", () => {
	const quest = { unknown: 1, title: "a", another: 2 };
	assert.equal(canonicalText(quest, "quest.json"), '{\n  "title": "a",\n  "unknown": 1,\n  "another": 2\n}\n');
});

test("a __proto__ key is written like any other", () => {
	assert.equal(canonicalText(JSON.parse('{ "__proto__": 1 }'), "quest.json"), '{\n  "__proto__": 1\n}\n');
});
