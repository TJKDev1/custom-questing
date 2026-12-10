import assert from "node:assert/strict";
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { strFromU8, strToU8, unzipSync, zipSync } from "fflate";
import { readPack, unzipPack, zipPack } from "./pack.ts";

const FORMAT = join(import.meta.dirname, "../../../format");

function readTree(folder: string): Map<string, Uint8Array> {
	const files = new Map<string, Uint8Array>();
	for (const path of readdirSync(folder, { recursive: true, encoding: "utf8" })) {
		if (statSync(join(folder, path)).isFile()) {
			files.set(path.replaceAll("\\", "/"), new Uint8Array(readFileSync(join(folder, path))));
		}
	}
	return files;
}

const canonical = readTree(join(FORMAT, "fixtures/canonical"));

test("the canonical pack opens with every book, chapter and quest", () => {
	assert.deepEqual(readPack(canonical), {
		ids: {
			book: ["examplepack:main"],
			chapter: ["examplepack:farming", "examplepack:getting_started", "examplepack:the_nether"],
			quest: [
				"examplepack:farming/animals",
				"examplepack:farming/food",
				"examplepack:getting_started/explore",
				"examplepack:getting_started/mining",
				"examplepack:getting_started/tools",
				"examplepack:getting_started/wood",
				"examplepack:the_nether/brewing",
				"examplepack:the_nether/portal",
			],
		},
		errors: [],
		editorData: [],
	});
});

for (const kind of ["book", "chapter", "quest"]) {
	for (const name of readdirSync(join(FORMAT, "fixtures/invalid", kind))) {
		if (!name.endsWith(".expected.json")) {
			continue;
		}
		const expected = JSON.parse(readFileSync(join(FORMAT, "fixtures/invalid", kind, name), "utf8"));
		// The loader alone catches the other reasons; see docs/FORMAT.md#bad-data.
		if (expected.reason !== "missing_field" && expected.reason !== "wrong_type") {
			continue;
		}
		const broken = name.replace(".expected.json", ".json");
		const file = `data/examplepack/customquesting/${kind}/${kind === "quest" ? "farming/" : ""}${broken}`;
		test(`${kind}/${broken} is listed with ${expected.reason} at ${expected.path}`, () => {
			const files = new Map(canonical).set(file, readFileSync(join(FORMAT, "fixtures/invalid", kind, broken)));
			const pack = readPack(files);
			assert.deepEqual(pack.errors, [{ file, ...expected }]);
			assert.deepEqual(pack.ids, readPack(canonical).ids);
		});
	}
}

test("a file that isn't JSON is listed with invalid_value at the root", () => {
	const file = "data/examplepack/customquesting/quest/farming/broken.json";
	const pack = readPack(new Map(canonical).set(file, Buffer.from('{ "title": ')));
	assert.deepEqual(pack.errors, [{ file, path: "", reason: "invalid_value" }]);
});

test("a whole number past 2^53 passes the schema's integer check", () => {
	const file = "data/examplepack/customquesting/quest/farming/food.json";
	const text = strFromU8(canonical.get(file) ?? new Uint8Array()).replace('"count": 20', '"count": 9007199254740993');
	assert.match(text, /9007199254740993/);
	assert.deepEqual(readPack(new Map(canonical).set(file, strToU8(text))).errors, []);
});

test("files in editor-data/ are listed", () => {
	const pack = readPack(new Map(canonical).set("editor-data/items.json", Buffer.from("{}")));
	assert.deepEqual(pack.editorData, ["editor-data/items.json"]);
});

test("a zipped pack unzips to the same files", () => {
	assert.deepEqual(unzipPack(zipPack({ folder: "", files: canonical })), { folder: "", files: canonical });
});

test("a pack in the zip's one top-level folder opens and exports in that folder", () => {
	const nested = { folder: "My Pack/", files: canonical };
	const zip = zipPack(nested);
	assert.ok(Object.keys(unzipSync(zip)).every((path) => path.startsWith("My Pack/")));
	assert.deepEqual(unzipPack(zip), nested);
});

test("Finder's __MACOSX/ folder is dropped", () => {
	const zip = unzipSync(zipPack({ folder: "My Pack/", files: canonical }));
	zip["__MACOSX/My Pack/._pack.mcmeta"] = strToU8("");
	assert.deepEqual(unzipPack(zipSync(zip)), { folder: "My Pack/", files: canonical });
});

test("a zip with no pack at its root or in its one top-level folder fails to open", () => {
	for (const zip of [{ "readme.txt": strToU8("") }, { "a/data/x.json": strToU8(""), "b/pack.mcmeta": strToU8("") }]) {
		assert.throws(() => unzipPack(zipSync(zip)), /no pack.mcmeta or data\/ folder/);
	}
});
