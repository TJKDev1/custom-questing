import type { PackFiles } from "./pack.ts";

// The parts of FileSystemDirectoryHandle and FileSystemFileHandle the editor uses, so tests can list a folder.
export interface Folder {
	kind: "directory";
	name: string;
	getDirectoryHandle(name: string): Promise<Folder>;
	values(): AsyncIterable<Folder | FolderFile>;
}

interface FolderFile {
	kind: "file";
	name: string;
	getFile(): Promise<{ bytes(): Promise<Uint8Array> }>;
}

// Lists only data/<namespace>/customquesting/ and editor-data/, so a pack's assets and a .git folder aren't walked.
// Quest folders are listed one chapter at a time: walking the scale fixture's 10,000 quest files takes Chromium over
// 2 s. A file is read when the pack asks for it.
export async function listFolder(root: Folder): Promise<PackFiles> {
	const files = new Map<string, FolderFile>();
	const questFolders = new Map<string, Folder>();
	const data = await findDirectory(root, "data");
	for await (const namespace of data?.values() ?? []) {
		const folder = namespace.kind === "directory" ? await findDirectory(namespace, "customquesting") : undefined;
		for await (const entry of folder?.values() ?? []) {
			const path = `data/${namespace.name}/customquesting/${entry.name}`;
			if (entry.kind === "file") {
				files.set(path, entry);
			} else if (entry.name === "quest") {
				questFolders.set(namespace.name, entry);
			} else {
				await listAll(entry, `${path}/`, files);
			}
		}
	}
	const editorData = await findDirectory(root, "editor-data");
	if (editorData !== undefined) {
		await listAll(editorData, "editor-data/", files);
	}
	return {
		paths: [...files.keys()],
		listQuests: async (chapter) => {
			const [namespace = "", path = ""] = chapter.split(":");
			let folder = questFolders.get(namespace);
			for (const name of path.split("/")) {
				folder = folder === undefined ? undefined : await findDirectory(folder, name);
			}
			const quests: string[] = [];
			for await (const entry of folder?.values() ?? []) {
				if (entry.kind === "file" && entry.name.endsWith(".json")) {
					const file = `data/${namespace}/customquesting/quest/${path}/${entry.name}`;
					files.set(file, entry);
					quests.push(file);
				}
			}
			return quests.sort();
		},
		read: async (path) => {
			const file = files.get(path);
			if (file === undefined) {
				throw new Error(`The pack folder has no file ${path}`);
			}
			return (await file.getFile()).bytes();
		},
	};
}

async function findDirectory(parent: Folder, name: string): Promise<Folder | undefined> {
	try {
		return await parent.getDirectoryHandle(name);
	} catch (e) {
		if (e instanceof DOMException && (e.name === "NotFoundError" || e.name === "TypeMismatchError")) {
			return undefined;
		}
		throw e;
	}
}

async function listAll(directory: Folder, prefix: string, files: Map<string, FolderFile>) {
	for await (const entry of directory.values()) {
		const path = prefix + entry.name;
		if (entry.kind === "directory") {
			await listAll(entry, `${path}/`, files);
		} else {
			files.set(path, entry);
		}
	}
}

// FileSystemObserver is in Chromium 133 and later, and in neither TypeScript's DOM types nor @types/wicg-file-system-access.
declare global {
	interface FileSystemChangeRecord {
		type: "appeared" | "disappeared" | "modified" | "moved" | "unknown" | "errored";
		relativePathComponents: string[];
		relativePathMovedFrom: string[] | null;
	}
	class FileSystemObserver {
		constructor(callback: (records: FileSystemChangeRecord[]) => void);
		observe(handle: FileSystemDirectoryHandle, options: { recursive: boolean }): Promise<void>;
		disconnect(): void;
	}
}

// A change under assets/ or .git/ doesn't reread the pack. "unknown" means the browser missed changes.
export function changesPack(records: FileSystemChangeRecord[]): boolean {
	return records.some(
		({ type, relativePathComponents, relativePathMovedFrom }) =>
			type === "unknown" ||
			[relativePathComponents[0], relativePathMovedFrom?.[0]].some((top) => top === "data" || top === "editor-data"),
	);
}
