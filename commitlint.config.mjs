export default {
  extends: ["@commitlint/config-conventional"],
  rules: {
    "scope-enum": [2, "always", ["common", "common-exp", "neoforge", "fabric", "compat", "format", "editor", "docs", "build", "ci", "scripts"]],
  },
};
