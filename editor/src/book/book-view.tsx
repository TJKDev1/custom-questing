import { useEffect, useMemo, useState } from "react";
import { type ChapterFiles, type Pack, readChapters, unreadChapters } from "../pack/pack.ts";
import { ChapterList } from "./chapter-list.tsx";
import { buildChapterMap, type ChapterMap } from "./chapter-map.ts";
import { QuestMap } from "./quest-map.tsx";
import { chapterRows, shownChapter } from "./rows.ts";

type OpenChapter = ChapterFiles & { map: ChapterMap };

// The chapter list and the selected chapter's map, the first one until another is selected. A chapter's quest files are read
// when it's first selected. Opened chapters stay open when the folder watcher rereads the pack: each new pack reads
// their quest files again, so the files that didn't load are listed as they are on disk. Until it has, the last pack's
// are shown.
export function BookView({ pack }: { pack: Pack }) {
	const rows = useMemo(() => chapterRows(pack), [pack]);
	const [selected, setSelected] = useState<string>();
	const [opened, setOpened] = useState<string[]>([]);
	const [loaded, setLoaded] = useState<{ pack: Pack; chapters: Map<string, OpenChapter> }>();
	const chapters = loaded?.chapters;
	const [failure, setFailure] = useState<string>();
	const chapter = shownChapter(rows, selected);
	const open = chapter === undefined ? undefined : chapters?.get(chapter);
	// One string, so the effect runs when the chapters to read change, not on every render.
	const missing = unreadChapters(
		chapter === undefined ? opened : [...opened, chapter],
		loaded?.pack === pack ? loaded.chapters : undefined,
	).join("\n");

	useEffect(() => {
		if (missing === "") {
			setFailure(undefined);
			return;
		}
		const ids = missing.split("\n");
		let current = true;
		readChapters(pack, ids).then(
			(read) => {
				if (current) {
					setLoaded((old) => ({
						pack,
						chapters: new Map([
							...(old?.pack === pack ? old.chapters : []),
							...[...read].map(([id, files]): [string, OpenChapter] => [
								id,
								{ ...files, map: buildChapterMap(files.quests) },
							]),
						]),
					}));
					setOpened((opened) => [...opened, ...ids.filter((id) => !opened.includes(id))]);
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
	}, [pack, missing]);

	const errors = [...pack.errors, ...[...(chapters?.values() ?? [])].flatMap((files) => files.errors)];
	return (
		<>
			<div style={{ display: "flex", gap: 8 }}>
				<ChapterList rows={rows} selected={chapter} onSelect={setSelected} />
				<div style={{ flex: 1, minWidth: 0 }}>
					{failure !== undefined && <p role="alert">{failure}</p>}
					{open !== undefined && <QuestMap map={open.map} />}
				</div>
			</div>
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
