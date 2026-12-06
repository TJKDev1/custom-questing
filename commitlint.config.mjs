export default {
  extends: ["@commitlint/config-conventional"],
  // Dependabot writes release-note URLs longer than the body line limit, and its messages aren't ours to edit.
  ignores: [(message) => message.includes("Signed-off-by: dependabot[bot]")],
  rules: {
    "scope-enum": [2, "always", ["common", "common-exp", "neoforge", "fabric", "compat", "format", "editor", "docs", "build", "ci", "scripts"]],
  },
};
