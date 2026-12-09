import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { canonicalText, parseJson, schemas } from "./canonical.ts";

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
		assert.equal(canonicalText(parseJson(text), `${kind}.json`), text);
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

test("whole numbers past 2^53 keep every digit", () => {
	const text =
		'{\n  "title": "a",\n  "unknown": [\n    9007199254740993,\n    -123456789012345678901,\n    1.234567890123456789012e+24,\n    1e+999999999,\n    0.5\n  ]\n}\n';
	assert.equal(canonicalText(parseJson(text), "quest.json"), text);
	assert.equal(
		canonicalText(
			parseJson('{ "unknown": [1234567890123456789012345, 1E21, 0.00012345678901234567e20, 1.5] }'),
			"quest.json",
		),
		'{\n  "unknown": [\n    1.234567890123456789012345e+24,\n    1e+21,\n    12345678901234567,\n    1.5\n  ]\n}\n',
	);
});

test("a value equal to its default with keys in another order is left out", () => {
	const properties: unknown = Reflect.get(schemas["book.json"] ?? {}, "properties");
	assert.ok(typeof properties === "object" && properties !== null);
	const saved: unknown = Reflect.get(properties, "chapter_groups");
	Reflect.set(properties, "chapter_groups", { type: "object", default: { a: 1, b: [2] } });
	try {
		assert.equal(canonicalText({ format: 1, chapter_groups: { b: [2], a: 1 } }, "book.json"), '{\n  "format": 1\n}\n');
	} finally {
		Reflect.set(properties, "chapter_groups", saved);
	}
});
