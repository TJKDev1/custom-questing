import assert from "node:assert/strict";
import { test } from "node:test";
import type { QuestFile } from "../pack/pack.ts";
import { buildChapterMap, type ChapterMap, collectFrame, frameFor } from "./chapter-map.ts";
import { initialView, NODE_SIZE, pan, screenX, screenY, visibleRect, zoomAt } from "./view.ts";

const quest = (id: string, json: object): QuestFile => ({ id: `a:c/${id}`, json });

// A row of nodes two units apart, each depending on the one before, and a large node far off.
const ROW = [
	quest("n0", {}),
	quest("n1", { position: [2, 0], dependencies: ["a:c/n0"] }),
	quest("n2", { position: [4, 0], dependencies: { any: ["a:c/n1", "a:other/x"] } }),
	quest("n3", { position: [6, 0], dependencies: { count: 1, of: ["a:c/n2"] } }),
	quest("big", { position: [40, 40], size: 4 }),
];

test("a chapter map keeps positions, half sizes and the dependencies inside the chapter", () => {
	const map = buildChapterMap(ROW);
	assert.deepEqual([...map.x], [0, 2, 4, 6, 40]);
	assert.deepEqual([...map.half], [0.5, 0.5, 0.5, 0.5, 2]);
	assert.deepEqual([map.minX, map.minY, map.maxX, map.maxY], [0, 0, 40, 40]);
	assert.deepEqual([...map.lines], [1, 0, 2, 1, 3, 2]);
});

function collect(map: ChapterMap, left: number, top: number, right: number, bottom: number) {
	const frame = frameFor(map);
	collectFrame(map, frame, left, top, right, bottom);
	const lines = [...frame.lines.subarray(0, frame.lineCount)].map((i) => `${map.lines[i]}->${map.lines[i + 1]}`);
	return { nodes: [...frame.nodes.subarray(0, frame.nodeCount)].sort(), lines };
}

test("a frame finds the nodes whose square overlaps the view, including a large node's edge", () => {
	const map = buildChapterMap(ROW);
	assert.deepEqual(collect(map, 1.6, -1, 4.4, 1).nodes, [1, 2]);
	assert.deepEqual(collect(map, 38.5, 38.5, 39, 39).nodes, [4]);
	assert.deepEqual(collect(map, 10, 10, 20, 20), { nodes: [], lines: [] });
});

test("a frame draws the lines that cross the view, even with both nodes off screen", () => {
	const map = buildChapterMap(ROW);
	assert.deepEqual(collect(map, 4.6, -1, 5.4, 1), { nodes: [], lines: ["3->2"] });
	assert.deepEqual(collect(map, 3, -1, 5, 1), { nodes: [2], lines: ["2->1", "3->2"] });
	assert.deepEqual(collect(map, 0, 1, 7, 2).lines, []);
});

test("a view starts over the chapter's centre and shows a node size of 24 pixels per unit at zoom 1", () => {
	const map = buildChapterMap(ROW);
	const view = initialView(map);
	assert.deepEqual(view, { centerX: 20, centerY: 20, zoom: 1 });
	assert.equal(screenX(view, 21), NODE_SIZE);
	assert.deepEqual(visibleRect(view, 480, 240), [10, 15, 30, 25]);
});

test("zooming keeps the map point under the cursor in place", () => {
	const map = buildChapterMap(ROW);
	const view = initialView(map);
	const zoomed = zoomAt(view, map, 48, -24, 1);
	assert.equal(zoomed.zoom, 1.25);
	assert.ok(Math.abs(screenX(zoomed, 22) - 48) < 1e-9);
	assert.ok(Math.abs(screenY(zoomed, 19) + 24) < 1e-9);
	assert.equal(zoomAt(view, map, 0, 0, 100).zoom, 4);
	assert.equal(zoomAt(view, map, 0, 0, -100).zoom, 0.25);
});

test("panning moves the view against the drag and keeps its centre over the chapter", () => {
	const map = buildChapterMap(ROW);
	const view = initialView(map);
	assert.deepEqual(pan(view, map, 48, -24), { centerX: 18, centerY: 21, zoom: 1 });
	assert.deepEqual(pan(view, map, 10_000, -10_000), { centerX: 0, centerY: 40, zoom: 1 });
});
