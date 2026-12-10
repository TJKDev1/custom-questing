import assert from "node:assert/strict";
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { strFromU8, strToU8, unzipSync, zipSync } from "fflate";
import {
	filesOf,
	type PackFiles,
	readChapter,
	readChapters,
	readPack,
	unreadChapters,
	unzipPack,
	zipPack,
} from "./pack.ts";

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

test("the canonical pack opens with its book's groups and every chapter, and lists a chapter's quest files", async () => {
	const pack = await readPack(filesOf(canonical));
	assert.equal(pack.book, "examplepack:main");
	assert.deepEqual(pack.groups, [
		{ id: "basics", title: "Basics" },
		{ id: "beyond", title: "Beyond the Overworld" },
	]);
	assert.deepEqual(pack.chapters, [
		{ id: "examplepack:farming", title: "examplepack.chapter.farming", order: 1, group: "basics" },
		{ id: "examplepack:getting_started", title: "Getting Started", order: 0, group: "basics" },
		{ id: "examplepack:the_nether", title: "The Nether", order: 2, group: "beyond" },
	]);
	assert.deepEqual(await pack.files.listQuests("examplepack:farming"), [
		"data/examplepack/customquesting/quest/farming/animals.json",
		"data/examplepack/customquesting/quest/farming/food.json",
	]);
	assert.deepEqual(pack.errors, []);
	assert.deepEqual(pack.editorData, []);
});

// Counts the files a pack reads.
function counted(files: ReadonlyMap<string, Uint8Array>): PackFiles & { reads: string[] } {
	const inner = filesOf(files);
	const reads: string[] = [];
	return {
		paths: inner.paths,
		listQuests: inner.listQuests,
		reads,
		read: (path) => {
			reads.push(path);
			return inner.read(path);
		},
	};
}

test("the book is the first by id, path before namespace", async () => {
	const book = Buffer.from('{ "format": 1 }');
	const files = new Map([
		["data/a/customquesting/book/zeta.json", book],
		["data/b/customquesting/book/alpha.json", book],
	]);
	assert.equal((await readPack(filesOf(files))).book, "b:alpha");
});

test("opening a pack reads no quest file, and opening a chapter reads only that chapter's", async () => {
	const files = counted(canonical);
	const pack = await readPack(files);
	assert.ok(files.reads.every((path) => !path.includes("/quest/")));
	files.reads.length = 0;
	const { quests, errors } = await readChapter(pack, "examplepack:the_nether");
	assert.deepEqual(files.reads, [
		"data/examplepack/customquesting/quest/the_nether/brewing.json",
		"data/examplepack/customquesting/quest/the_nether/portal.json",
	]);
	assert.deepEqual(
		quests.map((quest) => quest.id),
		["examplepack:the_nether/brewing", "examplepack:the_nether/portal"],
	);
	assert.deepEqual(errors, []);
});

test("opening a chapter of the scale fixture reads the book, the chapters and that chapter's quests", async () => {
	const files = counted(readTree(join(FORMAT, "fixtures/scale")));
	const pack = await readPack(files);
	assert.equal(pack.chapters.length, 200);
	const { quests } = await readChapter(pack, "scalepack:chapter_102");
	assert.equal(quests.length, 90);
	assert.equal(files.reads.length, 1 + 200 + 90);
	assert.ok(
		files.reads
			.filter((path) => path.includes("/quest/"))
			.every((path) => path.startsWith("data/scalepack/customquesting/quest/chapter_102/")),
	);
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
		test(`${kind}/${broken} is listed with ${expected.reason} at ${expected.path}`, async () => {
			const files = new Map(canonical).set(file, readFileSync(join(FORMAT, "fixtures/invalid", kind, broken)));
			const pack = await readPack(filesOf(files));
			const errors = kind === "quest" ? (await readChapter(pack, "examplepack:farming")).errors : pack.errors;
			assert.deepEqual(errors, [{ file, ...expected }]);
			assert.deepEqual(pack.chapters, (await readPack(filesOf(canonical))).chapters);
		});
	}
}

test("reading a pack again reads its opened chapters again, with the quest file errors as they are now", async () => {
	const file = "data/examplepack/customquesting/quest/farming/food.json";
	const broken = await readPack(filesOf(new Map(canonical).set(file, Buffer.from("{}"))));
	const chapters = ["examplepack:farming", "examplepack:the_nether"];
	assert.deepEqual(
		[...(await readChapters(broken, chapters))].map(([chapter, { errors }]) => [chapter, errors.length]),
		[
			["examplepack:farming", 1],
			["examplepack:the_nether", 0],
		],
	);
	const fixed = await readPack(filesOf(canonical));
	assert.deepEqual(
		[...(await readChapters(fixed, chapters))].map(([chapter, { quests, errors }]) => [
			chapter,
			quests.length,
			errors.length,
		]),
		[
			["examplepack:farming", 2, 0],
			["examplepack:the_nether", 2, 0],
		],
	);
});

test("opening a chapter reads only that chapter, and a new pack reads every opened chapter again", () => {
	const read = new Map([
		["a:one", {}],
		["a:two", {}],
	]);
	assert.deepEqual(unreadChapters(["a:one", "a:two", "a:three"], read), ["a:three"]);
	assert.deepEqual(unreadChapters(["a:one", "a:two"], read), []);
	assert.deepEqual(unreadChapters(["a:one", "a:two", "a:one"], undefined), ["a:one", "a:two"]);
});

test("a file that isn't JSON is listed with invalid_value at the root", async () => {
	const file = "data/examplepack/customquesting/quest/farming/broken.json";
	const pack = await readPack(filesOf(new Map(canonical).set(file, Buffer.from('{ "title": '))));
	assert.deepEqual((await readChapter(pack, "examplepack:farming")).errors, [
		{ file, path: "", reason: "invalid_value" },
	]);
});

test("a whole number past 2^53 passes the schema's integer check", async () => {
	const file = "data/examplepack/customquesting/quest/farming/food.json";
	const text = strFromU8(canonical.get(file) ?? new Uint8Array()).replace('"count": 20', '"count": 9007199254740993');
	assert.match(text, /9007199254740993/);
	const pack = await readPack(filesOf(new Map(canonical).set(file, strToU8(text))));
	assert.deepEqual((await readChapter(pack, "examplepack:farming")).errors, []);
});

test("files in editor-data/ are listed", async () => {
	const pack = await readPack(filesOf(new Map(canonical).set("editor-data/items.json", Buffer.from("{}"))));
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
