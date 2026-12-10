import { strFromU8, unzipSync, zipSync } from "fflate";
import { parseJson } from "../format/canonical.ts";
import { type FileError, KINDS, type Kind, validate } from "./validate.ts";

export interface Pack {
	ids: Record<Kind, string[]>;
	errors: (FileError & { file: string })[];
	editorData: string[];
}

const CUSTOMQUESTING_FILE = /^data\/([^/]+)\/customquesting\/(.+)\.json$/;

// Files are keyed by their path in the pack folder, with forward slashes.
export function readPack(files: ReadonlyMap<string, Uint8Array>): Pack {
	const pack: Pack = { ids: { book: [], chapter: [], quest: [] }, errors: [], editorData: [] };
	for (const [file, bytes] of [...files].sort(([a], [b]) => (a < b ? -1 : 1))) {
		if (file.startsWith("editor-data/")) {
			pack.editorData.push(file);
		}
		const [, namespace, path] = CUSTOMQUESTING_FILE.exec(file) ?? [];
		const kind = KINDS.find((k) => path?.startsWith(`${k}/`));
		if (kind === undefined) {
			continue;
		}
		let error: FileError | null;
		try {
			error = validate(kind, parseJson(strFromU8(bytes)));
		} catch (e) {
			if (!(e instanceof SyntaxError)) {
				throw e;
			}
			error = { path: "", reason: "invalid_value" };
		}
		if (error === null) {
			pack.ids[kind].push(`${namespace}:${path?.slice(kind.length + 1)}`);
		} else {
			pack.errors.push({ file, ...error });
		}
	}
	return pack;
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
