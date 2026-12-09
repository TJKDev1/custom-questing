import book from "../../../format/schema/book.json" with { type: "json" };
import chapter from "../../../format/schema/chapter.json" with { type: "json" };
import defs from "../../../format/schema/defs.json" with { type: "json" };
import quest from "../../../format/schema/quest.json" with { type: "json" };
import rewardAdvancement from "../../../format/schema/reward/advancement.json" with { type: "json" };
import rewardChoice from "../../../format/schema/reward/choice.json" with { type: "json" };
import rewardCommand from "../../../format/schema/reward/command.json" with { type: "json" };
import rewardEffect from "../../../format/schema/reward/effect.json" with { type: "json" };
import rewardItem from "../../../format/schema/reward/item.json" with { type: "json" };
import rewardLootTable from "../../../format/schema/reward/loot_table.json" with { type: "json" };
import rewardRandom from "../../../format/schema/reward/random.json" with { type: "json" };
import rewardXp from "../../../format/schema/reward/xp.json" with { type: "json" };
import taskAdvancement from "../../../format/schema/task/advancement.json" with { type: "json" };
import taskBlock from "../../../format/schema/task/block.json" with { type: "json" };
import taskBreak from "../../../format/schema/task/break.json" with { type: "json" };
import taskBreed from "../../../format/schema/task/breed.json" with { type: "json" };
import taskBrew from "../../../format/schema/task/brew.json" with { type: "json" };
import taskCheckmark from "../../../format/schema/task/checkmark.json" with { type: "json" };
import taskCraft from "../../../format/schema/task/craft.json" with { type: "json" };
import taskCriterion from "../../../format/schema/task/criterion.json" with { type: "json" };
import taskEnchant from "../../../format/schema/task/enchant.json" with { type: "json" };
import taskEnergy from "../../../format/schema/task/energy.json" with { type: "json" };
import taskFish from "../../../format/schema/task/fish.json" with { type: "json" };
import taskFluid from "../../../format/schema/task/fluid.json" with { type: "json" };
import taskInteract from "../../../format/schema/task/interact.json" with { type: "json" };
import taskItem from "../../../format/schema/task/item.json" with { type: "json" };
import taskKill from "../../../format/schema/task/kill.json" with { type: "json" };
import taskLocation from "../../../format/schema/task/location.json" with { type: "json" };
import taskObserve from "../../../format/schema/task/observe.json" with { type: "json" };
import taskStat from "../../../format/schema/task/stat.json" with { type: "json" };
import taskTame from "../../../format/schema/task/tame.json" with { type: "json" };
import taskTrade from "../../../format/schema/task/trade.json" with { type: "json" };
import taskUse from "../../../format/schema/task/use.json" with { type: "json" };
import taskXp from "../../../format/schema/task/xp.json" with { type: "json" };

export const schemas: Record<string, object> = {
	"book.json": book,
	"chapter.json": chapter,
	"defs.json": defs,
	"quest.json": quest,
	"reward/advancement.json": rewardAdvancement,
	"reward/choice.json": rewardChoice,
	"reward/command.json": rewardCommand,
	"reward/effect.json": rewardEffect,
	"reward/item.json": rewardItem,
	"reward/loot_table.json": rewardLootTable,
	"reward/random.json": rewardRandom,
	"reward/xp.json": rewardXp,
	"task/advancement.json": taskAdvancement,
	"task/block.json": taskBlock,
	"task/break.json": taskBreak,
	"task/breed.json": taskBreed,
	"task/brew.json": taskBrew,
	"task/checkmark.json": taskCheckmark,
	"task/craft.json": taskCraft,
	"task/criterion.json": taskCriterion,
	"task/enchant.json": taskEnchant,
	"task/energy.json": taskEnergy,
	"task/fish.json": taskFish,
	"task/fluid.json": taskFluid,
	"task/interact.json": taskInteract,
	"task/item.json": taskItem,
	"task/kill.json": taskKill,
	"task/location.json": taskLocation,
	"task/observe.json": taskObserve,
	"task/stat.json": taskStat,
	"task/tame.json": taskTame,
	"task/trade.json": taskTrade,
	"task/use.json": taskUse,
	"task/xp.json": taskXp,
};

// In Chrome 114, Firefox 135 and Safari 18.4, but not yet in TypeScript's lib.
declare global {
	interface JSON {
		rawJSON(text: string): object;
		isRawJSON(value: unknown): boolean;
	}
}

type JsonObject = { [key: string]: unknown };

interface Node {
	file: string;
	schema: JsonObject;
}

function isObject(value: unknown): value is JsonObject {
	return typeof value === "object" && value !== null && !Array.isArray(value);
}

// JSON.parse, but a whole number outside the safe integer range keeps every digit, as in the mod's CanonicalWriter. It
// becomes a JSON.rawJSON of the text CanonicalWriter writes for it.
export function parseJson(text: string): unknown {
	return JSON.parse(text, (_key, value, context?: { source?: string }) => {
		if (typeof value !== "number" || Number.isSafeInteger(value)) {
			return value;
		}
		if (context?.source === undefined) {
			throw new Error("JSON.parse gave the reviver no source text");
		}
		return wholeNumber(context.source) ?? value;
	});
}

// Number::toString's layout, which CanonicalWriter.number follows: plain digits below 1e21, the shortest mantissa and
// an exponent from there. Undefined for a number that isn't whole.
function wholeNumber(source: string): object | undefined {
	const match = /^(-?)(\d+)(?:\.(\d+))?(?:[eE]([+-]?\d+))?$/.exec(source);
	if (match === null) {
		throw new Error(`Not a JSON number: ${source}`);
	}
	const [, sign, whole = "", fraction = "", exponent = "0"] = match;
	const significant = `${whole}${fraction}`.replace(/^0+/, "");
	const digits = significant.replace(/0+$/, "");
	const point = significant.length - fraction.length + Number(exponent);
	const zeros = point - digits.length;
	if (zeros < 0) {
		return undefined;
	}
	if (point <= 21) {
		return JSON.rawJSON(`${sign}${digits}${"0".repeat(zeros)}`);
	}
	const mantissa = digits.length > 1 ? `${digits[0]}.${digits.slice(1)}` : digits;
	return JSON.rawJSON(`${sign}${mantissa}e+${point - 1}`);
}

// Puts a book, chapter or quest file in canonical form and writes it as JSON.stringify does, with the same rules as the
// mod's CanonicalWriter so both write the same bytes. See docs/FORMAT.md#canonical-form. schema is book.json,
// chapter.json or quest.json. The book's format is written as it is, never raised. value is what parseJson returns.
export function canonicalText(value: unknown, schema: "book.json" | "chapter.json" | "quest.json"): string {
	return `${JSON.stringify(canonical(value, resolve(schema)), null, 2)}\n`;
}

function canonical(value: unknown, schema: Node | undefined): unknown {
	if (Array.isArray(value)) {
		const items = schema === undefined ? undefined : itemsOf(schema);
		return value.map((element) => canonical(element, items));
	}
	if (!isObject(value) || JSON.isRawJSON(value)) {
		return value;
	}
	const properties = new Map<string, Node>();
	if (schema !== undefined) {
		collect(schema, value, properties);
	}
	// No prototype, so a __proto__ key is kept like any other.
	const result: JsonObject = Object.create(null);
	for (const [key, property] of properties) {
		const field = value[key];
		if (field !== undefined) {
			const written = canonical(field, property);
			const fallback = defaultOf(property);
			if (fallback === undefined || !equal(written, fallback)) {
				result[key] = written;
			}
		}
	}
	for (const [key, field] of Object.entries(value)) {
		if (!properties.has(key)) {
			result[key] = canonical(field, undefined);
		}
	}
	return result;
}

// Keys in any order, as the mod compares a value with its default.
function equal(a: unknown, b: unknown): boolean {
	if (Array.isArray(a) || Array.isArray(b)) {
		return Array.isArray(a) && Array.isArray(b) && a.length === b.length && a.every((x, i) => equal(x, b[i]));
	}
	if (isObject(a) && isObject(b)) {
		const keys = Object.keys(a);
		return keys.length === Object.keys(b).length && keys.every((key) => Object.hasOwn(b, key) && equal(a[key], b[key]));
	}
	return a === b;
}

function collect(node: Node, instance: JsonObject, properties: Map<string, Node>): void {
	const { $ref, properties: declared } = node.schema;
	if (typeof $ref === "string") {
		collect(resolve($ref, node.file), instance, properties);
	}
	if (isObject(declared)) {
		for (const [key, property] of Object.entries(declared)) {
			if (!properties.has(key) && isObject(property)) {
				properties.set(key, { file: node.file, schema: property });
			}
		}
	}
	for (const keyword of ["allOf", "anyOf", "oneOf"]) {
		const members = node.schema[keyword];
		if (Array.isArray(members)) {
			for (const member of members) {
				if (isObject(member)) {
					collect({ file: node.file, schema: member }, instance, properties);
				}
			}
		}
	}
	const { if: condition, then } = node.schema;
	if (isObject(condition) && matches(condition, instance)) {
		if (!isObject(then)) {
			throw new Error(`${node.file}: if without then`);
		}
		collect({ file: node.file, schema: then }, instance, properties);
	}
}

// The schemas only use if to dispatch on a const property, the type of a task or reward.
function matches(condition: JsonObject, instance: JsonObject): boolean {
	const { properties } = condition;
	if (Object.keys(condition).length !== 1 || !isObject(properties)) {
		throw new Error(`if supports only const properties: ${JSON.stringify(condition)}`);
	}
	return Object.entries(properties).every(([key, property]) => isObject(property) && property.const === instance[key]);
}

function itemsOf(node: Node): Node | undefined {
	const { items, $ref } = node.schema;
	if (isObject(items)) {
		return { file: node.file, schema: items };
	}
	return typeof $ref === "string" ? itemsOf(resolve($ref, node.file)) : undefined;
}

function defaultOf(node: Node): unknown {
	const { default: value, $ref } = node.schema;
	if (value !== undefined) {
		return value;
	}
	return typeof $ref === "string" ? defaultOf(resolve($ref, node.file)) : undefined;
}

function resolve(ref: string, from = ""): Node {
	const target = new URL(ref, `file:///${from}`);
	const file = target.pathname.slice(1);
	let schema = schemas[file];
	for (const segment of target.hash.slice(2).split("/")) {
		if (segment !== "") {
			schema = Array.isArray(schema) ? schema[Number(segment)] : isObject(schema) ? schema[segment] : undefined;
		}
	}
	if (!isObject(schema)) {
		throw new Error(`No schema at ${ref} from ${from}`);
	}
	return { file, schema };
}
