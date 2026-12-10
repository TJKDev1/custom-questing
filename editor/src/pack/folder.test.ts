import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { changesPack, type Folder, listFolder } from "./folder.ts";
import { readChapter, readPack } from "./pack.ts";

// A folder on disk as a directory handle that records the folders it lists and the files it reads.
function folderOn(path: string, name: string, listed: string[], read: string[]): Folder {
	return {
		kind: "directory",
		name,
		getDirectoryHandle: async (child) => {
			const found = readdirSync(path, { withFileTypes: true }).find((entry) => entry.name === child);
			if (found === undefined || !found.isDirectory()) {
				throw new DOMException(`no folder ${child}`, "NotFoundError");
			}
			return folderOn(join(path, child), child, listed, read);
		},
		async *values() {
			listed.push(path);
			for (const entry of readdirSync(path, { withFileTypes: true })) {
				const file = join(path, entry.name);
				yield entry.isDirectory()
					? folderOn(file, entry.name, listed, read)
					: {
							kind: "file",
							name: entry.name,
							getFile: async () => ({
								bytes: async () => {
									read.push(file);
									return new Uint8Array(readFileSync(file));
								},
							}),
						};
			}
		},
	};
}

test("a folder lists no quest folder until a chapter opens, then lists and reads only that chapter's", async () => {
	const scale = join(import.meta.dirname, "../../../format/fixtures/scale");
	const listed: string[] = [];
	const read: string[] = [];
	const pack = await readPack(await listFolder(folderOn(scale, "scale", listed, read)));
	assert.equal(pack.chapters.length, 200);
	const quests = join(scale, "data/scalepack/customquesting/quest");
	assert.ok([...listed, ...read].every((path) => !path.startsWith(quests)));
	listed.length = 0;
	read.length = 0;
	const chapter = join(quests, "chapter_102");
	assert.equal((await readChapter(pack, "scalepack:chapter_102")).quests.length, 90);
	assert.deepEqual(listed, [chapter]);
	assert.equal(read.length, 90);
	assert.ok(read.every((path) => path.startsWith(chapter)));
});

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
