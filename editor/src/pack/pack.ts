import { strFromU8, unzipSync, zipSync } from "fflate";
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
			error = validate(kind, JSON.parse(strFromU8(bytes)));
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

// A pack zip has pack.mcmeta at its root, as Minecraft reads it.
export function unzipPack(zip: Uint8Array): Map<string, Uint8Array> {
	return new Map(Object.entries(unzipSync(zip)).filter(([path]) => !path.endsWith("/")));
}

// A copy, because Blob takes no view of a SharedArrayBuffer and fflate's types don't rule one out.
export function zipPack(files: ReadonlyMap<string, Uint8Array>): Uint8Array<ArrayBuffer> {
	return new Uint8Array(zipSync(Object.fromEntries(files)));
}
