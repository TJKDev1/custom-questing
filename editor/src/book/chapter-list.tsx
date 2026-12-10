import { useState } from "react";
import type { Row } from "./rows.ts";

const ROW_HEIGHT = 24;
const HEIGHT = 600;
// Rows drawn past each edge, so a fast scroll doesn't show a gap before React renders.
const OVERSCAN = 10;

// A virtual list: only the rows in view, and a few past each edge, are in the DOM.
export function ChapterList({
	rows,
	selected,
	onSelect,
}: {
	rows: readonly Row[];
	selected: string | undefined;
	onSelect: (chapter: string) => void;
}) {
	const [scrollTop, setScrollTop] = useState(0);
	const first = Math.max(0, Math.floor(scrollTop / ROW_HEIGHT) - OVERSCAN);
	const last = Math.min(rows.length, Math.ceil((scrollTop + HEIGHT) / ROW_HEIGHT) + OVERSCAN);
	return (
		<nav
			aria-label="Chapters"
			style={{ height: HEIGHT, width: 240, overflowY: "auto", flex: "none" }}
			onScroll={(e) => setScrollTop(e.currentTarget.scrollTop)}
		>
			<ul style={{ position: "relative", height: rows.length * ROW_HEIGHT, margin: 0, padding: 0, listStyle: "none" }}>
				{rows.slice(first, last).map((row, i) => (
					<li
						key={row.kind === "chapter" ? row.id : `group ${first + i}`}
						style={{ position: "absolute", top: (first + i) * ROW_HEIGHT, height: ROW_HEIGHT, width: "100%" }}
					>
						{row.kind === "group" ? (
							<strong>{row.title}</strong>
						) : (
							<button type="button" aria-current={row.id === selected} onClick={() => onSelect(row.id)}>
								{row.title}
							</button>
						)}
					</li>
				))}
			</ul>
		</nav>
	);
}
