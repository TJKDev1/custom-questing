// Reads only data/<namespace>/customquesting/ and editor-data/, so a pack's assets and a .git folder aren't walked.
export async function readFolder(root: FileSystemDirectoryHandle): Promise<Map<string, Uint8Array>> {
	const files = new Map<string, Uint8Array>();
	const data = await findDirectory(root, "data");
	for await (const namespace of data?.values() ?? []) {
		const folder = namespace.kind === "directory" ? await findDirectory(namespace, "customquesting") : undefined;
		if (folder !== undefined) {
			await readAll(folder, `data/${namespace.name}/customquesting/`, files);
		}
	}
	const editorData = await findDirectory(root, "editor-data");
	if (editorData !== undefined) {
		await readAll(editorData, "editor-data/", files);
	}
	return files;
}

async function findDirectory(
	parent: FileSystemDirectoryHandle,
	name: string,
): Promise<FileSystemDirectoryHandle | undefined> {
	try {
		return await parent.getDirectoryHandle(name);
	} catch (e) {
		if (e instanceof DOMException && (e.name === "NotFoundError" || e.name === "TypeMismatchError")) {
			return undefined;
		}
		throw e;
	}
}

async function readAll(directory: FileSystemDirectoryHandle, prefix: string, files: Map<string, Uint8Array>) {
	for await (const entry of directory.values()) {
		const path = prefix + entry.name;
		if (entry.kind === "directory") {
			await readAll(entry, `${path}/`, files);
		} else {
			files.set(path, await (await entry.getFile()).bytes());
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
