# Repository instructions

- Keep this repository backend-only; do not add frontend assets or UI bundles.
- Keep HTTP mapping in `rest/`, business workflows in `service/`, SQL and
  persistence mapping in `data/`, shared request/response records in `model/`,
  and framework setup in `config/`. Keep controllers thin and do not query
  `JdbcTemplate` outside `data/`.
- Prefer clear domain names, small cohesive classes, immutable records for
  request/response data, and focused tests. Avoid duplicate validation and
  speculative abstractions.
- Prefer the lowest-cost model and effort level available that can safely complete
  the task. Avoid spawning agents unless the work genuinely needs parallel
  exploration; keep tool calls and validation focused.
- Follow the root README branch naming convention and use the next unused
  three-digit work number for each branch.
- Do not add credentials or private email content to source control.
