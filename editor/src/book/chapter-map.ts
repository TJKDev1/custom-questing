import { field, numberOf, type QuestFile } from "../pack/pack.ts";

// One chapter's nodes and dependency lines, with a grid over the node positions. Positions and sizes are in map units;
// a node of size 1 is one unit wide. See docs/DESIGN.md#client.
export interface ChapterMap {
	size: number;
	x: Float64Array;
	y: Float64Array;
	half: Float64Array;
	// Pairs of dependent and dependency, for the dependencies inside the chapter.
	lines: Int32Array;
	minX: number;
	minY: number;
	maxX: number;
	maxY: number;
	maxHalf: number;
	grid: number;
	cell: number;
	cellStart: Int32Array;
	cellNodes: Int32Array;
}

// A grid this wide keeps the cells of a 10,000-quest chapter at a few nodes each, and a query over the whole chapter at
// 65,536 cells at most.
const MAX_GRID = 256;

// Without a namespace, the game reads an id as minecraft:, as ResourceLocation.CODEC does.
const withNamespace = (id: string) => (id.includes(":") ? id : `minecraft:${id}`);

function dependencyIds(dependencies: unknown): string[] {
	const ids = Array.isArray(dependencies) ? dependencies : (field(dependencies, "any") ?? field(dependencies, "of"));
	return Array.isArray(ids) ? ids.map((id) => withNamespace(String(id))) : [];
}

export function buildChapterMap(quests: readonly QuestFile[]): ChapterMap {
	const size = quests.length;
	const x = new Float64Array(size);
	const y = new Float64Array(size);
	const half = new Float64Array(size);
	const indices = new Map(quests.map(({ id }, i) => [id, i]));
	let minX = Number.POSITIVE_INFINITY;
	let minY = Number.POSITIVE_INFINITY;
	let maxX = Number.NEGATIVE_INFINITY;
	let maxY = Number.NEGATIVE_INFINITY;
	let maxHalf = 0;
	const lines: number[] = [];
	quests.forEach(({ json }, i) => {
		const position = field(json, "position");
		const nodeX = Array.isArray(position) ? numberOf(position[0]) : 0;
		const nodeY = Array.isArray(position) ? numberOf(position[1]) : 0;
		const nodeHalf = numberOf(field(json, "size") ?? 1) / 2;
		x[i] = nodeX;
		y[i] = nodeY;
		half[i] = nodeHalf;
		minX = Math.min(minX, nodeX);
		minY = Math.min(minY, nodeY);
		maxX = Math.max(maxX, nodeX);
		maxY = Math.max(maxY, nodeY);
		maxHalf = Math.max(maxHalf, nodeHalf);
		for (const id of dependencyIds(field(json, "dependencies"))) {
			const dependency = indices.get(id);
			if (dependency !== undefined) {
				lines.push(i, dependency);
			}
		}
	});
	if (size === 0) {
		minX = minY = maxX = maxY = 0;
	}

	const grid = Math.min(Math.max(Math.ceil(Math.sqrt(size)), 1), MAX_GRID);
	const cell = Math.max(Math.max(maxX - minX, maxY - minY) / grid, 1e-3);
	const column = (offset: number) => Math.min(Math.max(Math.trunc(offset / cell), 0), grid - 1);
	const cellOf = new Int32Array(size);
	const cellStart = new Int32Array(grid * grid + 1);
	for (let i = 0; i < size; i++) {
		const c = column((y[i] ?? 0) - minY) * grid + column((x[i] ?? 0) - minX);
		cellOf[i] = c;
		cellStart[c + 1] = (cellStart[c + 1] ?? 0) + 1;
	}
	for (let c = 0; c < grid * grid; c++) {
		cellStart[c + 1] = (cellStart[c + 1] ?? 0) + (cellStart[c] ?? 0);
	}
	const cellNodes = new Int32Array(size);
	const cellFill = cellStart.slice(0, grid * grid);
	for (let i = 0; i < size; i++) {
		const c = cellOf[i] ?? 0;
		const slot = cellFill[c] ?? 0;
		cellFill[c] = slot + 1;
		cellNodes[slot] = i;
	}
	return {
		...{ size, x, y, half, lines: new Int32Array(lines) },
		...{ minX, minY, maxX, maxY, maxHalf, grid, cell, cellStart, cellNodes },
	};
}

// Buffers one map reuses every frame.
export interface Frame {
	nodes: Int32Array;
	nodeCount: number;
	// Offsets into the map's lines of the pairs to draw.
	lines: Int32Array;
	lineCount: number;
}

export const frameFor = (map: ChapterMap): Frame => ({
	nodes: new Int32Array(map.size),
	nodeCount: 0,
	lines: new Int32Array(map.lines.length / 2),
	lineCount: 0,
});

// Finds the nodes whose square overlaps the rectangle through the grid, visiting only the cells the rectangle covers.
// A line is drawn when the box around it overlaps the rectangle, so a line crossing the view shows even when both its
// nodes are off screen. That test is four comparisons per line.
export function collectFrame(map: ChapterMap, frame: Frame, left: number, top: number, right: number, bottom: number) {
	const { x, y, half, grid, cellStart, cellNodes } = map;
	let count = 0;
	if (map.size > 0) {
		const column = (offset: number) => Math.min(Math.max(Math.trunc(offset / map.cell), 0), grid - 1);
		const firstColumn = column(left - map.maxHalf - map.minX);
		const lastColumn = column(right + map.maxHalf - map.minX);
		const firstRow = column(top - map.maxHalf - map.minY);
		const lastRow = column(bottom + map.maxHalf - map.minY);
		for (let row = firstRow; row <= lastRow; row++) {
			for (let c = row * grid + firstColumn; c <= row * grid + lastColumn; c++) {
				for (let k = cellStart[c] ?? 0; k < (cellStart[c + 1] ?? 0); k++) {
					const node = cellNodes[k] ?? 0;
					const nodeHalf = half[node] ?? 0;
					const nodeX = x[node] ?? 0;
					const nodeY = y[node] ?? 0;
					if (
						nodeX + nodeHalf > left &&
						nodeX - nodeHalf < right &&
						nodeY + nodeHalf > top &&
						nodeY - nodeHalf < bottom
					) {
						frame.nodes[count++] = node;
					}
				}
			}
		}
	}
	frame.nodeCount = count;
	let lines = 0;
	for (let i = 0; i < map.lines.length; i += 2) {
		const ax = x[map.lines[i] ?? 0] ?? 0;
		const ay = y[map.lines[i] ?? 0] ?? 0;
		const bx = x[map.lines[i + 1] ?? 0] ?? 0;
		const by = y[map.lines[i + 1] ?? 0] ?? 0;
		if (Math.max(ax, bx) > left && Math.min(ax, bx) < right && Math.max(ay, by) > top && Math.min(ay, by) < bottom) {
			frame.lines[lines++] = i;
		}
	}
	frame.lineCount = lines;
}
