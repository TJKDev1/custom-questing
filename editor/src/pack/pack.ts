import { strFromU8, unzipSync, zipSync } from "fflate";
import { parseJson } from "../format/canonical.ts";
import { type FileError, KINDS, type Kind, validate } from "./validate.ts";

// A pack's files, with forward slashes. Opening a pack reads its book and chapter files, and opening a chapter lists
// and reads that chapter's quest files.
export interface PackFiles {
	// Every file except the quest files.
	paths: readonly string[];
	// The quest files of a chapter: the files directly inside data/<namespace>/customquesting/quest/<path>/, sorted.
	listQuests(chapter: string): Promise<string[]>;
	read(path: string): Promise<Uint8Array>;
}

export function filesOf(files: ReadonlyMap<string, Uint8Array>): PackFiles {
	const paths = [...files.keys()];
	return {
		paths: paths.filter((path) => fileId(path)?.kind !== "quest"),
		listQuests: async (chapter) =>
			paths
				.filter((path) => {
					const found = fileId(path);
					return found?.kind === "quest" && chapterOf(found.id) === chapter;
				})
				.sort(),
		read: async (path) => {
			const bytes = files.get(path);
			if (bytes === undefined) {
				throw new Error(`The pack has no file ${path}`);
			}
			return bytes;
		},
	};
}

type PackError = FileError & { file: string };

interface Group {
	id: string;
	title: string;
}

export interface Chapter {
	id: string;
	title: string;
	order: number;
	group: string | undefined;
}

export interface Pack {
	files: PackFiles;
	// The first book by id, as QuestIndex.defaultBook picks it. Stable allows one book per pack.
	book: string | undefined;
	groups: Group[];
	chapters: Chapter[];
	errors: PackError[];
	editorData: string[];
}

const CUSTOMQUESTING_FILE = /^data\/([^/]+)\/customquesting\/([^/]+)\/(.+)\.json$/;

// A file's kind and id, or undefined for a file the loader doesn't read.
function fileId(file: string): { kind: Kind; id: string } | undefined {
	const [, namespace, folder, path] = CUSTOMQUESTING_FILE.exec(file) ?? [];
	const kind = KINDS.find((k) => k === folder);
	return kind === undefined ? undefined : { kind, id: `${namespace}:${path}` };
}

// A quest's chapter is its id without the last path segment, as QuestIndex.chapterOf has it.
const chapterOf = (quest: string) => quest.slice(0, Math.max(0, quest.lastIndexOf("/")));

async function readFile(files: PackFiles, file: string, kind: Kind): Promise<{ json: unknown } | PackError> {
	let json: unknown;
	try {
		json = parseJson(strFromU8(await files.read(file)));
	} catch (e) {
		if (!(e instanceof SyntaxError)) {
			throw e;
		}
		return { file, path: "", reason: "invalid_value" };
	}
	const error = validate(kind, json);
	return error === null ? { json } : { file, ...error };
}

// ResourceLocation.compareTo: path first, then namespace. Both compare UTF-16 code units, as JavaScript's < does.
export function compareIds(a: string, b: string): number {
	const [aNamespace = "", aPath = ""] = a.split(":");
	const [bNamespace = "", bPath = ""] = b.split(":");
	const compare = (x: string, y: string) => (x < y ? -1 : x > y ? 1 : 0);
	return compare(aPath, bPath) || compare(aNamespace, bNamespace);
}

// Reads a field of a file that passed the schema. The schema already checked its type.
export function field(json: unknown, key: string): unknown {
	return typeof json === "object" && json !== null && key in json ? (json as Record<string, unknown>)[key] : undefined;
}

// A number field. parseJson keeps a whole number past 2^53 as JSON.rawJSON.
export function numberOf(value: unknown): number {
	return typeof value === "number" ? value : Number(JSON.stringify(value));
}

// A text field's literal string or fallback, or its translation key; the editor has no translations.
function plainText(text: unknown): string {
	if (typeof text === "string") {
		return text;
	}
	const fallback = field(text, "fallback");
	return typeof fallback === "string" ? fallback : String(field(text, "translate"));
}

// Reads the book and chapter files, all at once. readChapter reads a chapter's quest files.
export async function readPack(files: PackFiles): Promise<Pack> {
	const pack: Pack = { files, book: undefined, groups: [], chapters: [], errors: [], editorData: [] };
	const paths = [...files.paths].sort();
	pack.editorData = paths.filter((path) => path.startsWith("editor-data/"));
	const reads = await Promise.all(
		paths.flatMap((file) => {
			const found = fileId(file);
			return found === undefined ? [] : [readFile(files, file, found.kind).then((read) => ({ ...found, read }))];
		}),
	);
	const books: { id: string; json: unknown }[] = [];
	for (const { kind, id, read } of reads) {
		if (!("json" in read)) {
			pack.errors.push(read);
		} else if (kind === "book") {
			books.push({ id, json: read.json });
		} else if (kind === "chapter") {
			const group = field(read.json, "group");
			pack.chapters.push({
				id,
				title: plainText(field(read.json, "title")),
				order: numberOf(field(read.json, "order") ?? 0),
				group: typeof group === "string" ? group : undefined,
			});
		}
	}
	const book = books.sort((a, b) => compareIds(a.id, b.id))[0];
	if (book !== undefined) {
		pack.book = book.id;
		const groups = field(book.json, "chapter_groups");
		pack.groups = (Array.isArray(groups) ? groups : []).map((group: unknown) => ({
			id: String(field(group, "id")),
			title: plainText(field(group, "title")),
		}));
	}
	return pack;
}

export interface QuestFile {
	id: string;
	json: unknown;
}

export interface ChapterFiles {
	quests: QuestFile[];
	errors: PackError[];
}

function questId(file: string): string {
	const found = fileId(file);
	if (found?.kind !== "quest") {
		throw new Error(`listQuests gave ${file}, which isn't a quest file`);
	}
	return found.id;
}

// Lists and reads one chapter's quest files and no others.
export async function readChapter(pack: Pack, chapter: string): Promise<ChapterFiles> {
	const reads = await Promise.all(
		(await pack.files.listQuests(chapter)).map((file) =>
			readFile(pack.files, file, "quest").then((read) => ({ id: questId(file), read })),
		),
	);
	const quests: QuestFile[] = [];
	const errors: PackError[] = [];
	for (const { id, read } of reads) {
		if ("json" in read) {
			quests.push({ id, json: read.json });
		} else {
			errors.push(read);
		}
	}
	return { quests, errors };
}

// Reads each chapter's quest files, as readChapter does.
export async function readChapters(pack: Pack, chapters: readonly string[]): Promise<Map<string, ChapterFiles>> {
	const read = async (chapter: string): Promise<[string, ChapterFiles]> => [chapter, await readChapter(pack, chapter)];
	return new Map(await Promise.all(chapters.map(read)));
}

// The opened chapters a pack hasn't read yet, each once. read is undefined for a pack that has read none.
export function unreadChapters(opened: readonly string[], read: ReadonlyMap<string, unknown> | undefined): string[] {
	return opened.filter((chapter, i) => opened.indexOf(chapter) === i && read?.has(chapter) !== true);
}

// Folder is "" or the zip's one top-level folder with its slash; file paths are relative to it.
export interface PackZip {
	folder: string;
	files: Map<string, Uint8Array>;
}

const isPack = (paths: string[]) => paths.some((path) => path === "pack.mcmeta" || path.startsWith("data/"));

// Minecraft reads a zipped pack from the zip's root, but Explorer and Finder zip a folder inside a top-level folder.
// Finder also adds __MACOSX/.
export function unzipPack(zip: Uint8Array): PackZip {
	const entries = Object.entries(unzipSync(zip)).filter(
		([path]) => !path.endsWith("/") && !path.startsWith("__MACOSX/"),
	);
	const paths = entries.map(([path]) => path);
	const top = paths[0]?.slice(0, paths[0].indexOf("/") + 1) ?? "";
	const folder = isPack(paths) || !paths.every((path) => path.startsWith(top)) ? "" : top;
	const files = new Map(entries.map(([path, bytes]) => [path.slice(folder.length), bytes]));
	if (!isPack([...files.keys()])) {
		throw new Error("the zip has no pack.mcmeta or data/ folder at its root or in its one top-level folder");
	}
	return { folder, files };
}

// A copy, because Blob takes no view of a SharedArrayBuffer and fflate's types don't rule one out.
export function zipPack({ folder, files }: PackZip): Uint8Array<ArrayBuffer> {
	return new Uint8Array(zipSync(Object.fromEntries([...files].map(([path, bytes]) => [folder + path, bytes]))));
}
