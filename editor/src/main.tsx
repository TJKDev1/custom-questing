/// <reference types="wicg-file-system-access" />

import { strFromU8 } from "fflate";
import { StrictMode, useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { changesPack, readFolder } from "./pack/folder.ts";
import { type Pack, type PackZip, readPack, unzipPack, zipPack } from "./pack/pack.ts";
import { type Conflict, differingFields, type Folder, mergeFields, reload, resolve } from "./pack/reload.ts";
import { KINDS, type Kind } from "./pack/validate.ts";

const HEADINGS: Record<Kind, string> = { book: "Books", chapter: "Chapters", quest: "Quests" };

// A folder's handle is kept for the session. A zip's files are kept to export them again.
type Opened = ({ pack: Pack; folder: FileSystemDirectoryHandle } & Folder) | { pack: Pack; zip: PackZip };

// The pack shows the unsaved edits over the files on disk.
function withPack(folder: FileSystemDirectoryHandle, state: Folder): Opened {
	return { ...state, folder, pack: readPack(new Map([...state.files, ...state.edits])) };
}

function App() {
	const [opened, setOpened] = useState<Opened>();
	const [failure, setFailure] = useState<string>();
	const folder = opened !== undefined && "folder" in opened ? opened.folder : undefined;

	useEffect(() => {
		if (folder === undefined || !("FileSystemObserver" in window)) {
			return;
		}
		// One read at a time: changes during a read start one more read after it. A read shows only while its folder is
		// still open, and a successful one clears its own earlier failure but not the stopped-watching message.
		let stopped = false;
		let reading = false;
		let again = false;
		let rereadFailure: string | undefined;
		async function reread(folder: FileSystemDirectoryHandle) {
			if (reading) {
				again = true;
				return;
			}
			reading = true;
			do {
				again = false;
				try {
					const files = await readFolder(folder);
					if (!stopped) {
						setOpened((open) =>
							open !== undefined && "folder" in open && open.folder === folder
								? withPack(folder, reload(open, files))
								: open,
						);
						setFailure((failure) => (failure === rereadFailure ? undefined : failure));
					}
				} catch (e) {
					if (!stopped) {
						rereadFailure = `Can't reread the pack: ${e instanceof Error ? e.message : String(e)}`;
						setFailure(rereadFailure);
					}
				}
			} while (again && !stopped);
			reading = false;
		}
		const observer = new FileSystemObserver((records) => {
			if (records.some((record) => record.type === "errored")) {
				setFailure("The editor stopped watching the pack folder. Open it again to reload changed files.");
			}
			if (changesPack(records)) {
				reread(folder);
			}
		});
		observer.observe(folder, { recursive: true }).catch((e) => {
			if (!stopped) {
				setFailure(`Can't watch the pack: ${e}`);
			}
		});
		return () => {
			stopped = true;
			observer.disconnect();
		};
	}, [folder]);

	async function open(read: () => Promise<Opened>) {
		try {
			setOpened(await read());
			setFailure(undefined);
		} catch (e) {
			if (!(e instanceof DOMException && e.name === "AbortError")) {
				setFailure(`Can't open the pack: ${e instanceof Error ? e.message : String(e)}`);
			}
		}
	}

	function exportZip(zip: PackZip) {
		const url = URL.createObjectURL(new Blob([zipPack(zip)], { type: "application/zip" }));
		const link = document.createElement("a");
		link.href = url;
		link.download = "pack.zip";
		link.click();
		// Revoked once the click has started the download; some browsers cancel it if the URL goes at once.
		setTimeout(() => URL.revokeObjectURL(url));
	}

	return (
		<>
			{"showDirectoryPicker" in window ? (
				<button
					type="button"
					onClick={() =>
						open(async () => {
							const folder = await window.showDirectoryPicker({ id: "pack", mode: "readwrite" });
							return withPack(folder, { files: await readFolder(folder), edits: new Map(), conflicts: [] });
						})
					}
				>
					Open pack
				</button>
			) : (
				<label>
					Open pack{" "}
					<input
						type="file"
						accept=".zip"
						onChange={(e) => {
							const file = e.target.files?.[0];
							if (file !== undefined) {
								open(async () => {
									const zip = unzipPack(await file.bytes());
									return { pack: readPack(zip.files), zip };
								});
							}
						}}
					/>
				</label>
			)}
			{opened !== undefined && "zip" in opened && (
				<button type="button" onClick={() => exportZip(opened.zip)}>
					Export
				</button>
			)}
			{failure !== undefined && <p role="alert">{failure}</p>}
			{opened !== undefined &&
				"folder" in opened &&
				opened.conflicts.map((conflict) => (
					<ConflictView
						key={conflict.file}
						conflict={conflict}
						onResolve={(bytes) =>
							setOpened((open) =>
								open !== undefined && "folder" in open && open.folder === opened.folder
									? withPack(open.folder, resolve(open, conflict.file, bytes))
									: open,
							)
						}
					/>
				))}
			{opened !== undefined && <PackView pack={opened.pack} />}
		</>
	);
}

const shown = (value: unknown) => (value === undefined ? "Not set" : JSON.stringify(value, null, 2));

// Bytes undefined takes the version on disk.
function ConflictView({
	conflict,
	onResolve,
}: {
	conflict: Conflict;
	onResolve: (bytes: Uint8Array | undefined) => void;
}) {
	const [fromMine, setFromMine] = useState<ReadonlySet<string>>(new Set());
	const fields = differingFields(conflict);
	if (conflict.theirs === undefined) {
		return (
			<section>
				<h2>
					<code>{conflict.file}</code> was deleted on disk, and you have unsaved changes to it
				</h2>
				<button type="button" onClick={() => onResolve(conflict.mine)}>
					Keep my version
				</button>
				<button type="button" onClick={() => onResolve(undefined)}>
					Delete it
				</button>
			</section>
		);
	}
	return (
		<section>
			<h2>
				<code>{conflict.file}</code> changed on disk, and you have unsaved changes to it
			</h2>
			{fields === undefined ? (
				<table>
					<thead>
						<tr>
							<th>Yours</th>
							<th>On disk</th>
						</tr>
					</thead>
					<tbody>
						<tr>
							<td>
								<pre>{strFromU8(conflict.mine)}</pre>
							</td>
							<td>
								<pre>{strFromU8(conflict.theirs)}</pre>
							</td>
						</tr>
					</tbody>
				</table>
			) : (
				<table>
					<thead>
						<tr>
							<th>Field</th>
							<th>Yours</th>
							<th>On disk</th>
							<th>Keep yours</th>
						</tr>
					</thead>
					<tbody>
						{fields.map(({ field, mine, theirs }) => (
							<tr key={field}>
								<td>
									<code>{field}</code>
								</td>
								<td>
									<pre>{shown(mine)}</pre>
								</td>
								<td>
									<pre>{shown(theirs)}</pre>
								</td>
								<td>
									<input
										type="checkbox"
										aria-label={`Keep your ${field}`}
										checked={fromMine.has(field)}
										onChange={(e) => {
											const next = new Set(fromMine);
											if (e.target.checked) {
												next.add(field);
											} else {
												next.delete(field);
											}
											setFromMine(next);
										}}
									/>
								</td>
							</tr>
						))}
					</tbody>
				</table>
			)}
			<button type="button" onClick={() => onResolve(conflict.mine)}>
				Use yours
			</button>
			<button type="button" onClick={() => onResolve(undefined)}>
				Use the version on disk
			</button>
			{fields !== undefined && (
				<button type="button" onClick={() => onResolve(mergeFields(conflict, fromMine))}>
					Merge the checked fields
				</button>
			)}
		</section>
	);
}

function PackView({ pack }: { pack: Pack }) {
	return (
		<>
			{KINDS.map((kind) => (
				<section key={kind}>
					<h2>{HEADINGS[kind]}</h2>
					<ul>
						{pack.ids[kind].map((id) => (
							<li key={id}>{id}</li>
						))}
					</ul>
				</section>
			))}
			{pack.errors.length > 0 && (
				<section>
					<h2>Files that didn't load</h2>
					<ul>
						{pack.errors.map((error) => (
							<li key={error.file}>
								<code>{error.file}</code> at <code>{error.path || "/"}</code>: {error.reason}
							</li>
						))}
					</ul>
				</section>
			)}
			<p>
				{pack.editorData.length > 0
					? `editor-data/ has ${pack.editorData.length} files.`
					: "No editor-data/ folder: items show as raw ids."}
			</p>
		</>
	);
}

const root = document.getElementById("root");
if (root === null) {
	throw new Error("index.html has no #root element");
}
createRoot(root).render(
	<StrictMode>
		<App />
	</StrictMode>,
);
