import { StrictMode } from "react";
import { createRoot } from "react-dom/client";

const root = document.getElementById("root");
if (root === null) {
	throw new Error("index.html has no #root element");
}
createRoot(root).render(
	<StrictMode>
		<button type="button">Open pack</button>
	</StrictMode>,
);
