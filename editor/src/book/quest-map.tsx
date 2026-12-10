import { useEffect, useRef } from "react";
import theme from "../../../common/src/main/resources/assets/customquesting/customquesting/theme/default.json" with {
	type: "json",
};
import { type ChapterMap, collectFrame, frameFor } from "./chapter-map.ts";
import { initialView, pan, scaleOf, screenX, screenY, type View, visibleRect, zoomAt } from "./view.ts";

const HEIGHT = 600;
const MIN_NODE_SIZE = 2;
// The editor has no progress, so every node and line takes the default theme's locked colour.
const COLOR = theme.states.locked.color;

// The chapter's map: drag to pan, wheel to zoom around the cursor. Each frame draws only the nodes the chapter's grid
// finds on screen, and the lines that cross the view. See docs/DESIGN.md#client.
export function QuestMap({ map }: { map: ChapterMap }) {
	const canvasRef = useRef<HTMLCanvasElement>(null);
	useEffect(() => {
		const canvas = canvasRef.current;
		const context = canvas?.getContext("2d");
		if (canvas === null || context === null || context === undefined) {
			throw new Error("The quest map has no 2D canvas");
		}
		const frame = frameFor(map);
		let view: View = initialView(map);
		let width = 0;
		let drag: [number, number] | undefined;
		let pending = 0;

		const draw = () => {
			pending = 0;
			const ratio = window.devicePixelRatio;
			context.setTransform(ratio, 0, 0, ratio, 0, 0);
			context.clearRect(0, 0, width, HEIGHT);
			const [left, top, right, bottom] = visibleRect(view, width, HEIGHT);
			collectFrame(map, frame, left, top, right, bottom);
			const nodeX = (node: number) => width / 2 + screenX(view, map.x[node] ?? 0);
			const nodeY = (node: number) => HEIGHT / 2 + screenY(view, map.y[node] ?? 0);
			context.strokeStyle = COLOR;
			context.fillStyle = COLOR;
			// Every line in one path, so they reach the GPU as one draw.
			context.beginPath();
			for (let i = 0; i < frame.lineCount; i++) {
				const offset = frame.lines[i] ?? 0;
				const dependent = map.lines[offset] ?? 0;
				const dependency = map.lines[offset + 1] ?? 0;
				context.moveTo(nodeX(dependency), nodeY(dependency));
				context.lineTo(nodeX(dependent), nodeY(dependent));
			}
			context.stroke();
			for (let i = 0; i < frame.nodeCount; i++) {
				const node = frame.nodes[i] ?? 0;
				const size = Math.max(MIN_NODE_SIZE, Math.round(2 * (map.half[node] ?? 0) * scaleOf(view)));
				context.fillRect(Math.round(nodeX(node) - size / 2), Math.round(nodeY(node) - size / 2), size, size);
			}
		};
		const redraw = () => {
			pending ||= requestAnimationFrame(draw);
		};

		const resize = new ResizeObserver(([entry]) => {
			width = entry?.contentRect.width ?? 0;
			canvas.width = Math.round(width * window.devicePixelRatio);
			canvas.height = Math.round(HEIGHT * window.devicePixelRatio);
			draw();
		});
		resize.observe(canvas);
		const down = (e: PointerEvent) => {
			canvas.setPointerCapture(e.pointerId);
			drag = [e.offsetX, e.offsetY];
		};
		const move = (e: PointerEvent) => {
			if (drag !== undefined) {
				view = pan(view, map, e.offsetX - drag[0], e.offsetY - drag[1]);
				drag = [e.offsetX, e.offsetY];
				redraw();
			}
		};
		const up = () => {
			drag = undefined;
		};
		const wheel = (e: WheelEvent) => {
			e.preventDefault();
			view = zoomAt(view, map, e.offsetX - width / 2, e.offsetY - HEIGHT / 2, -Math.sign(e.deltaY));
			redraw();
		};
		canvas.addEventListener("pointerdown", down);
		canvas.addEventListener("pointermove", move);
		canvas.addEventListener("pointerup", up);
		canvas.addEventListener("pointercancel", up);
		// Not passive, so the page doesn't scroll while the wheel zooms the map.
		canvas.addEventListener("wheel", wheel, { passive: false });
		return () => {
			cancelAnimationFrame(pending);
			resize.disconnect();
			canvas.removeEventListener("pointerdown", down);
			canvas.removeEventListener("pointermove", move);
			canvas.removeEventListener("pointerup", up);
			canvas.removeEventListener("pointercancel", up);
			canvas.removeEventListener("wheel", wheel);
		};
	}, [map]);
	return <canvas ref={canvasRef} style={{ width: "100%", height: HEIGHT, display: "block", touchAction: "none" }} />;
}
