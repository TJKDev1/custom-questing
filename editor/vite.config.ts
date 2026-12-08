import { defineConfig } from "vite";

// Relative asset paths, so the same build works from the hosted site, the game client's server and a desktop app.
export default defineConfig({
	base: "./",
});
