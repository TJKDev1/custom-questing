# Docs style

Docs exist so someone can do something: write a quest, add a task type, fix a broken pack. Every sentence either helps with that or gets cut.

Three tools enforce these rules on every PR:

| Tool | Checks |
|---|---|
| Vale (`.vale.ini`, `.vale/styles/CQ/`) | The word rules, in Markdown, Java and TypeScript comments, commit messages and the PR description |
| `scripts/check_docs.py` | Heading depth, page length, intro and summary sections, Vale comments that turn rules off outside this file, links to missing files and headings |
| commitlint | Conventional Commit format and scopes |

The rest is checked in review. Before pushing, run `vale docs/ README.md CONTRIBUTING.md CLAUDE.md common common-exp neoforge fabric compat errorprone-checks editor` and `python scripts/check_docs.py`.

## What a doc contains

- **Facts the reader can't get from the code or the UI.** File paths, exact field names, defaults, limits, what happens on error.
- **One runnable example per concept**, copied from a fixture that the test suite loads, so it can't go stale.
- **The reason for a decision**, in design docs, when someone would otherwise undo it.

## What a doc doesn't contain

- An introduction that says what the doc is about. The title says that.
- A summary or conclusion that repeats the doc.
- Sales copy. The reader already installed the mod.
- Feature lists dressed as prose. If it's a list, write a list or a table.
- Speculation about future features, except in [DESIGN.md](DESIGN.md) under "Open decisions".
- Explanations of Minecraft, Java, JSON or git basics. Link to the official docs instead.
- Emoji, decorative icons, or badges beyond build status.

## Sentences

- Write in the present tense and the active voice: "The server sends the book on join", not "The book will be sent by the server".
- Address the reader as "you". Refer to the project as "the mod" or "we", consistently within a page.
- Put the condition first: "If the file is missing, the loader skips the chapter."
- One idea per sentence. If a sentence has a semicolon and a comma, split it.
- Say the exact thing. "Quest files load in about 40 ms per 1,000 quests" beats "Loading is fast".
- Prefer the plain word. The table below lists the inflated words Vale rejects and what to write instead.

## Banned words and patterns

<!-- vale off -->

Vale fails the build on these. They add length without information or make claims the text doesn't back up.

| Don't write | Why | Write instead |
|---|---|---|
| seamless, seamlessly, effortless, robust, powerful, blazing, cutting-edge, state-of-the-art, best-in-class, world-class | Unbacked praise | What it does, with a number if relevant |
| leverage, utilize, facilitate, empower, elevate, streamline, harness | Inflated verbs | use, let, help, allow, speed up |
| delve, dive into, deep dive, explore (as a verb about docs) | Filler | Nothing; start with the content |
| comprehensive, holistic, a wide range of, a variety of, various | Vague scope | The actual list or count |
| simply, just, easily, obviously, of course, clearly | Tells a stuck reader they're slow | Nothing |
| it's worth noting, it's important to note, note that, keep in mind | Filler before the point | The point |
| In today's ..., In the world of ..., When it comes to ... | Throat-clearing | Nothing |
| In summary, In conclusion, To sum up, Overall | Summary sections | Delete the section |
| Not only X but also Y; It's not X, it's Y | Formula | Say both things plainly |
| very, really, extremely, incredibly, highly | Weak intensifiers | A stronger word or a number |
| ecosystem, journey, landscape, realm, tapestry, game-changer | Metaphor in place of meaning | The literal noun |
| Let's ..., Feel free to ..., Happy questing! | Chatty filler | Nothing |
| etc., and so on, and more | Hides an incomplete list | Finish the list or say "including" |

Lists of exactly three adjectives ("fast, flexible, and robust") are a sign the sentence says nothing. Rewrite with one concrete fact.

<!-- vale on -->

## Structure

- Sentence-case headings. No heading deeper than `###`.
- Don't put a heading directly above another heading. Don't make a section with one sentence; fold it into its neighbor.
- Use a table for anything with more than two attributes per item.
- Use bold for UI labels and terms on first definition only. Don't bold for emphasis.
- Code, ids, paths and field names go in backticks.
- Link to the section that answers the question, not to the top of a long page.
- Keep a page under 400 lines. Past that, split by reader task.

## Examples

<!-- vale off -->

Before:

> Custom Questing is a powerful and flexible questing mod that seamlessly integrates with a wide variety of popular mods. Whether you're a seasoned pack developer or just getting started, our comprehensive toolset empowers you to craft engaging quest experiences with ease!

After:

> Custom Questing adds a quest book to modpacks. Quests are JSON files you can edit in a browser. Items in quests open their recipes in JEI, REI or EMI, and their Ponder scenes if Ponder is installed.

Before:

> ## Overview
> In this section, we'll dive into how tasks work. It's important to note that tasks are a key part of quests.
> ## Tasks
> Tasks are what players need to do...

After:

> ## Tasks
> A quest is complete when its tasks are complete. By default every task is required; set `"tasks_required": "any"` to need only one.

<!-- vale on -->

## Code comments and commit messages

The same word rules apply. See [CODE_STYLE.md](CODE_STYLE.md#comments) for what a comment should contain.

## Generated text

AI-written text gets the same review as any other text, and it's the most common source of the patterns above. If you used a tool to draft a doc, cut it to the facts before opening the PR. The reviewer rejects docs that read as generated without line-by-line comments; fixing them is the author's job.
