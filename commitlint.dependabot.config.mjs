// Used only for PRs whose GitHub author is dependabot[bot] (see .github/workflows/docs.yml).
// Dependabot writes release-note URLs longer than the body line limit; every other rule still applies.
import base from "./commitlint.config.mjs";

export default {
  ...base,
  rules: { ...base.rules, "body-max-line-length": [0] },
};
