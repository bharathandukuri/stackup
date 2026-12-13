## Versioning & Release Rules

We follow **Conventional Commits** to determine the next semantic version automatically.

### Commit Types

| Commit Prefix | Version Bump | Example           |
| ------------- | ------------ | ----------------- |
| `fix:`        | Patch        | `1.0.0` → `1.0.1` |
| `feat:`       | Minor        | `1.0.0` → `1.1.0` |
| `feat!:`      | Major        | `1.0.0` → `2.0.0` |

### Breaking Changes

A commit triggers a **major version bump** when it contains either:

- `!` after the commit type (e.g., `feat!: remove deprecated API`).
- A `BREAKING CHANGE:` footer in the commit message.

Example:

```text
feat: redesign authentication API

BREAKING CHANGE: authentication now requires OAuth2.
```

### Non-Releasing Commits

The following commit types do not trigger a release by themselves:

- `chore:` — Maintenance and tooling changes.
- `docs:` — Documentation updates.
- `ci:` — CI/CD configuration changes.
- `refactor:` — Code restructuring without behavior changes.
- `test:` — Adding or updating tests.

### Release Priority

When multiple commit types are present between releases, the highest applicable version bump takes precedence:

1. **Major** — Breaking changes (`!` or `BREAKING CHANGE:`).
2. **Minor** — New features (`feat:`).
3. **Patch** — Bug fixes (`fix:`).
4. **No release** — Only non-releasing commits.

### Examples

| Commits Since Last Release                         | Result     |
| -------------------------------------------------- | ---------- |
| `fix: resolve login issue`                         | Patch      |
| `feat: add user registration`                      | Minor      |
| `feat!: change API response format`                | Major      |
| `docs: update README`                              | No release |
| `chore: update dependencies`                       | No release |
| `fix: resolve login issue` + `feat: add dashboard` | Minor      |

**Note:** A release is generated only when at least one commit triggers a version bump.
