/// <reference types="wicg-file-system-access" />
import { StrictMode, useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { changesPack, listFolder } from "./pack/folder.ts";
import {
	type ChapterFiles,
	filesOf,
	type Pack,
	type PackZip,
	readChapters,
	readPack,
	unreadChapters,
	unzipPack,
	zipPack,
} from "./pack/pack.ts";

// A folder's handle is kept for the session. A zip's files are kept to export them again.
type Opened = { pack: Pack; folder: FileSystemDirectoryHandle } | { pack: Pack; zip: PackZip };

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
					const pack = await readPack(await listFolder(folder));
					if (!stopped) {
						setOpened((open) =>
							open !== undefined && "folder" in open && open.folder === folder ? { pack, folder } : open,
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
							return { pack: await readPack(await listFolder(folder)), folder };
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
									return { pack: await readPack(filesOf(zip.files)), zip };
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
			{opened !== undefined && <PackView pack={opened.pack} />}
		</>
	);
}

// A chapter's quest files are read when it opens. The quest files that didn't load are kept for each opened chapter.
// Opening a chapter reads its quest files. Opened chapters stay open when the folder watcher rereads the pack: each
// new pack reads their quest files again. Until it has, the last pack's are shown.
function PackView({ pack }: { pack: Pack }) {
	const [open, setOpen] = useState<string[]>([]);
	const [loaded, setLoaded] = useState<{ pack: Pack; chapters: Map<string, ChapterFiles> }>();
	const chapters = loaded?.chapters ?? new Map<string, ChapterFiles>();
	const [failure, setFailure] = useState<string>();
	// One string, so the effect runs when the chapters to read change, not on every render.
	const unread = unreadChapters(open, loaded?.pack === pack ? loaded.chapters : undefined).join("\n");

	useEffect(() => {
		if (unread === "") {
			return;
		}
		let current = true;
		readChapters(pack, unread.split("\n")).then(
			(read) => {
				if (current) {
					setLoaded((old) => ({ pack, chapters: new Map([...(old?.pack === pack ? old.chapters : []), ...read]) }));
					setFailure(undefined);
				}
			},
			(e: unknown) => {
				if (current) {
					setFailure(`Can't open a chapter: ${e instanceof Error ? e.message : String(e)}`);
				}
			},
		);
		return () => {
			current = false;
		};
	}, [pack, unread]);

	const errors = [...pack.errors, ...[...chapters.values()].flatMap((files) => files.errors)];
	return (
		<>
			<h2>Chapters</h2>
			<ul>
				{pack.chapters.map((chapter) => (
					<li key={chapter}>
						<button
							type="button"
							onClick={() => setOpen((open) => (open.includes(chapter) ? open : [...open, chapter]))}
						>
							{chapter}
						</button>
						{chapters.has(chapter) && ` ${chapters.get(chapter)?.quests.length} quests`}
					</li>
				))}
			</ul>
			{failure !== undefined && <p role="alert">{failure}</p>}
			{errors.length > 0 && (
				<section>
					<h2>Files that didn't load</h2>
					<ul>
						{errors.map((error) => (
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
