import { compareIds, type Pack } from "../pack/pack.ts";

export type Row = { kind: "group"; title: string } | { kind: "chapter"; id: string; title: string };

// Chapters without a group first, then each group in the book's order under a header. A chapter naming a group the
// book doesn't list has no group. Within a group, chapters sort by order, then by id as QuestIndex sorts them.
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
	}
	return rows;
}
