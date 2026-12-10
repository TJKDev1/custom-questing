import { strFromU8, strToU8 } from "fflate";
import { canonicalText, parseJson } from "../format/canonical.ts";
import { CUSTOMQUESTING_FILE } from "./pack.ts";
import { KINDS } from "./validate.ts";

// Theirs is undefined when the file was deleted on disk.
export interface Conflict {
	file: string;
	mine: Uint8Array;
	theirs: Uint8Array | undefined;
}

// Files are the pack's files as last read from disk. Edits are the unsaved files, keyed the same way.
export interface Folder {
	files: ReadonlyMap<string, Uint8Array>;
	edits: ReadonlyMap<string, Uint8Array>;
	conflicts: Conflict[];
}

const same = (a: Uint8Array | undefined, b: Uint8Array | undefined) =>
	a === b || (a !== undefined && b !== undefined && a.length === b.length && a.every((byte, i) => byte === b[i]));

// A file without an edit takes the disk's version. An edit whose file changed on disk since the last read becomes a
// conflict, unless the disk now holds the edit's bytes.
export function reload({ files, edits, conflicts }: Folder, next: ReadonlyMap<string, Uint8Array>): Folder {
	const kept = new Map(edits);
	const found = new Map(conflicts.map((conflict) => [conflict.file, conflict]));
	for (const [file, mine] of edits) {
		const theirs = next.get(file);
		if (same(theirs, mine)) {
			kept.delete(file);
			found.delete(file);
		} else if (!same(theirs, files.get(file))) {
			found.set(file, { file, mine, theirs });
		}
	}
	return { files: next, edits: kept, conflicts: [...found.values()] };
}

// Bytes are the version the author picked; undefined takes the disk's version.
export function resolve({ files, edits, conflicts }: Folder, file: string, bytes: Uint8Array | undefined): Folder {
	const kept = new Map(edits);
	if (bytes === undefined || same(bytes, files.get(file))) {
		kept.delete(file);
	} else {
		kept.set(file, bytes);
	}
	return { files, edits: kept, conflicts: conflicts.filter((conflict) => conflict.file !== file) };
}

// Undefined for a field means the version doesn't have it.
export interface FieldDifference {
	field: string;
	mine: unknown;
	theirs: unknown;
}

type JsonObject = { [key: string]: unknown };

function parseObject(bytes: Uint8Array): JsonObject | undefined {
	try {
		const value = parseJson(strFromU8(bytes));
		// No prototype, so a __proto__ field is copied and merged like any other.
		return typeof value === "object" && value !== null && !Array.isArray(value) && !JSON.isRawJSON(value)
			? Object.assign(Object.create(null), value)
			: undefined;
	} catch (e) {
		if (e instanceof SyntaxError) {
			return undefined;
		}
		throw e;
	}
}

// Undefined when either version isn't a book, chapter or quest file holding a JSON object, so the author picks a whole
// version instead.
export function differingFields({ file, mine, theirs }: Conflict): FieldDifference[] | undefined {
	const ours = parseObject(mine);
	const disk = theirs === undefined ? undefined : parseObject(theirs);
	if (ours === undefined || disk === undefined || kindOf(file) === undefined) {
		return undefined;
	}
	return [...new Set([...Object.keys(disk), ...Object.keys(ours)])]
		.filter((field) => JSON.stringify(ours[field]) !== JSON.stringify(disk[field]))
		.map((field) => ({ field, mine: ours[field], theirs: disk[field] }));
}

// Takes the disk's version with the fields in fromMine set as in the author's, and writes it in canonical form.
export function mergeFields(conflict: Conflict, fromMine: ReadonlySet<string>): Uint8Array {
	const kind = kindOf(conflict.file);
	const merged = conflict.theirs === undefined ? undefined : parseObject(conflict.theirs);
	const ours = parseObject(conflict.mine);
	if (kind === undefined || merged === undefined || ours === undefined) {
		throw new Error(`${conflict.file} has no fields to merge; differingFields returned undefined for it`);
	}
	for (const field of fromMine) {
		if (ours[field] === undefined) {
			delete merged[field];
		} else {
			merged[field] = ours[field];
		}
	}
	return strToU8(canonicalText(merged, `${kind}.json`));
}

function kindOf(file: string) {
	const path = CUSTOMQUESTING_FILE.exec(file)?.[2];
	return KINDS.find((kind) => path?.startsWith(`${kind}/`));
}
