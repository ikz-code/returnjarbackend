# ReturnJar branch and issue naming

This standard is shared by **all ReturnJar repositories**, including `ikz-code/returnjar` (UI) and `ikz-code/returnjarbackend` (backend). The sequence belongs to the project, not to an individual repository.

## One project-wide sequence

- Assign every new tracked work item the next unused three-digit ReturnJar sequence: `001`, `002`, `003`, …
- Allocate the number once, when the work item is accepted. Record it in the issue title and branch name.
- Never restart numbering in another repository, reuse a number, or use the GitHub PR number as a substitute.
- Before assigning a number, check the existing ReturnJar issues and branches across **both** repositories. The highest sequence already allocated is the baseline.
- Current baseline when this policy was introduced: `036`. The next new work item is `037`.
- If one work item spans UI and backend, use the **same** sequence in both repositories and link the two PRs/issues. Do not allocate two numbers for one coordinated change.

## Issue titles

Use:

```text
[RJ-037] Short, outcome-focused description
```

Use the same `RJ-NNN` identifier in issue descriptions, commits, PR descriptions, and cross-repository references.

## Branch names

Use:

```text
<type>/<NNN>-<short-kebab-description>
```

Examples:

```text
feat/037-item-name-thumbnails
fix/038-extraction-timeout
chore/039-ci-smoke-gates
docs/040-api-contract
```

Allowed types:

- `feat` — user-facing capability
- `fix` — bug fix
- `chore` — maintenance, tooling, dependencies
- `docs` — documentation only
- `test` — test-only work
- `refactor` — behavior-preserving code restructuring
- `perf` — performance improvement
- `security` — security hardening

Keep descriptions short, specific, lowercase, and kebab-case. Avoid personal names, dates, temporary labels, and vague names such as `feature` or `update`.

## Pull request titles

Use the sequence identifier (not the GitHub-generated PR number):

```text
[RJ-037] fix(imports): prevent extraction hangs
```

For coordinated UI/backend work, use the same `RJ-NNN` in both PR titles and link the companion PRs.

## Commits

Use a concise conventional commit subject and include the work identifier:

```text
fix(imports): prevent extraction hangs (RJ-037)
feat(returns): derive thumbnail from item name (RJ-037)
```

## Lifecycle and safety

1. Create or identify the issue and allocate the next project-wide number.
2. Create the branch from the repository's current `main` using the naming format above.
3. Keep each PR focused. If UI and backend both change, create separate PRs with the same sequence.
4. Run the repository's required checks and review the diff before merging.
5. Merge only after required checks pass; never bypass branch protection or force-merge.
6. Close superseded work with a clear explanation; do not recycle its sequence number.
7. A merge is not proof of deployment. Verify deployment and production behavior separately.

This document is mirrored in each ReturnJar repository. If copies diverge, this project-wide policy and its single shared sequence govern; update both copies in the same documentation change.
