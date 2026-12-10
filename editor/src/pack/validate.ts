import { Ajv2020 } from "ajv/dist/2020.js";
import { schemas } from "../format/canonical.ts";

// The folders under data/<namespace>/customquesting/ that QuestLoader reads. A file's id is its path below its folder.
export const KINDS = ["book", "chapter", "quest"] as const;
export type Kind = (typeof KINDS)[number];

// The path is a JSON pointer, and the reason is one of the mod's, as format/fixtures/invalid/ lists them.
export interface FileError {
	path: string;
	reason: string;
}

// The schema files have no $id, so each is added under its path in format/schema/ to resolve their relative $refs.
const BASE = "https://tjkdev1.github.io/custom-questing/schema/";

const ajv = new Ajv2020();
ajv.addKeyword("x-cq-experimental");
for (const [path, schema] of Object.entries(schemas)) {
	ajv.addSchema(schema, BASE + path);
}

export function validate(kind: Kind, json: unknown): FileError | null {
	const check = ajv.getSchema(`${BASE}${kind}.json`);
	if (check === undefined) {
		throw new Error(`format/schema/ has no ${kind}.json`);
	}
	// Ajv's integer check wants a number, so a whole number parseJson keeps as raw JSON becomes one again.
	if (check(JSON.parse(JSON.stringify(json)))) {
		return null;
	}
	const error = check.errors?.[0];
	if (error === undefined) {
		throw new Error(`Ajv rejected a ${kind} without an error`);
	}
	switch (error.keyword) {
		case "required":
			return { path: `${error.instancePath}/${error.params.missingProperty}`, reason: "missing_field" };
		case "type":
			return { path: error.instancePath, reason: "wrong_type" };
		default:
			return { path: error.instancePath, reason: "invalid_value" };
	}
}
