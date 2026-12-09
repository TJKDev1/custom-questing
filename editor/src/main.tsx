/// <reference types="wicg-file-system-access" />
import { StrictMode, useState } from "react";
import { createRoot } from "react-dom/client";
import { readFolder } from "./pack/folder.ts";
import { type Pack, readPack, unzipPack, zipPack } from "./pack/pack.ts";
import { KINDS, type Kind } from "./pack/validate.ts";

const HEADINGS: Record<Kind, string> = { book: "Books", chapter: "Chapters", quest: "Quests" };

// A folder's handle is kept for the session. A zip's files are kept to export them again.
type Opened = { pack: Pack; folder: FileSystemDirectoryHandle } | { pack: Pack; zip: Map<string, Uint8Array> };

function App() {
	const [opened, setOpened] = useState<Opened>();
	const [failure, setFailure] = useState<string>();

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

	function exportZip(zip: Map<string, Uint8Array>) {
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
							return { pack: readPack(await readFolder(folder)), folder };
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
									return { pack: readPack(zip), zip };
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
