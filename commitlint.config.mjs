export default {
  extends: ["@commitlint/config-conventional"],
  rules: {
    // Commit bodies often hold URLs, which can't be wrapped.
    "body-max-line-length": [0],
    "scope-enum": [2, "always", ["common", "common-exp", "neoforge", "fabric", "compat", "format", "editor", "docs", "build", "ci", "scripts"]],
  },
};
