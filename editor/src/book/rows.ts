import { compareIds, type Pack } from "../pack/pack.ts";

export type Row = { kind: "group"; title: string } | { kind: "chapter"; id: string; title: string };

// Chapters without a group first, then each group in the book's order under a header. A chapter naming a group the
// book doesn't list has no group. Within a group, chapters sort by order, then by id as QuestIndex sorts them. A group id
// the book lists twice is shown once, at its first entry.
export function chapterRows(pack: Pack): Row[] {
	const grouped = new Map<string, Row[]>([["", []]]);
	for (const group of pack.groups) {
		grouped.set(group.id, []);
	}
	const sorted = [...pack.chapters].sort((a, b) => a.order - b.order || compareIds(a.id, b.id));
	for (const chapter of sorted) {
		const rows = grouped.get(chapter.group ?? "") ?? grouped.get("");
		rows?.push({ kind: "chapter", id: chapter.id, title: chapter.title });
	}
	const rows = [...(grouped.get("") ?? [])];
	for (const group of pack.groups) {
		const chapters = grouped.get(group.id) ?? [];
		if (chapters.length > 0) {
			rows.push({ kind: "group", title: group.title }, ...chapters);
		}
		grouped.delete(group.id);
	}
	return rows;
}

// The selected chapter while the rows still list it, else the first chapter row.
export function shownChapter(rows: readonly Row[], selected: string | undefined): string | undefined {
	const shown =
		rows.find((row) => row.kind === "chapter" && row.id === selected) ?? rows.find((row) => row.kind === "chapter");
	return shown?.kind === "chapter" ? shown.id : undefined;
}

// The rows a virtual list draws when scrolled to scrollTop: those in view, plus overscan more past each edge.
export function rowWindow(
	scrollTop: number,
	rowCount: number,
	{ rowHeight, height, overscan }: { rowHeight: number; height: number; overscan: number },
): { first: number; last: number } {
	return {
		first: Math.max(0, Math.floor(scrollTop / rowHeight) - overscan),
		last: Math.min(rowCount, Math.ceil((scrollTop + height) / rowHeight) + overscan),
	};
}
