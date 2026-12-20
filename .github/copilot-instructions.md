This is a backend-only repository. Follow the root `AGENTS.md` and `README.md`
for repository constraints, branch numbering, and validation.

Keep the layers separated: HTTP handlers in `rest/`, business logic in `service/`,
SQL in `data/`, shared API/domain records in `model/`, and framework setup in
`config/`. Keep handlers thin and persistence details out of services.

When model selection is available, choose the lowest-cost model and effort level
that can safely complete the requested work. Avoid unnecessary agent delegation
and keep repository inspection and validation focused.
