import type { ChapterMap } from "./chapter-map.ts";

// Pixels per map unit at zoom 1: Theme.NodeStyle.SIZE, the size the game draws a node of size 1.
export const NODE_SIZE = 24;
const MIN_ZOOM = 0.25;
const MAX_ZOOM = 4;
const ZOOM_STEP = 1.25;

// The map point at the centre of the view, and the zoom.
export interface View {
	centerX: number;
	centerY: number;
	zoom: number;
}

export function initialView(map: ChapterMap): View {
	return { centerX: (map.minX + map.maxX) / 2, centerY: (map.minY + map.maxY) / 2, zoom: 1 };
}

export const scaleOf = (view: View) => NODE_SIZE * view.zoom;

// Screen offsets are from the centre of the view, in pixels.
export const screenX = (view: View, mapX: number) => (mapX - view.centerX) * scaleOf(view);
export const screenY = (view: View, mapY: number) => (mapY - view.centerY) * scaleOf(view);

// The map rectangle a view of this many pixels shows, as left, top, right and bottom.
export function visibleRect(view: View, width: number, height: number): [number, number, number, number] {
	const scale = scaleOf(view);
	return [
		view.centerX - width / 2 / scale,
		view.centerY - height / 2 / scale,
		view.centerX + width / 2 / scale,
		view.centerY + height / 2 / scale,
	];
}

// The centre of the view stays over the chapter, so the author can't lose it off screen.
function keepChapterInView(view: View, map: ChapterMap): View {
	return {
		centerX: Math.min(Math.max(view.centerX, map.minX), map.maxX),
		centerY: Math.min(Math.max(view.centerY, map.minY), map.maxY),
		zoom: view.zoom,
	};
}

export function pan(view: View, map: ChapterMap, dragX: number, dragY: number): View {
	const scale = scaleOf(view);
	return keepChapterInView(
		{ centerX: view.centerX - dragX / scale, centerY: view.centerY - dragY / scale, zoom: view.zoom },
		map,
	);
}

// The map point under the cursor stays under it. steps is positive to zoom in.
export function zoomAt(view: View, map: ChapterMap, offsetX: number, offsetY: number, steps: number): View {
	const pointX = view.centerX + offsetX / scaleOf(view);
	const pointY = view.centerY + offsetY / scaleOf(view);
	const zoom = Math.min(Math.max(view.zoom * ZOOM_STEP ** steps, MIN_ZOOM), MAX_ZOOM);
	const scale = NODE_SIZE * zoom;
	return keepChapterInView({ centerX: pointX - offsetX / scale, centerY: pointY - offsetY / scale, zoom }, map);
}
