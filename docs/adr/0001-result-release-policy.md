# Configurable Result Release Policy on Assessments

We added a `resultReleasePolicy` (`AFTER_WINDOW_ENDS`, `IMMEDIATELY_ON_SUBMIT`, `SCHEDULED_AT`) and optional `resultsReleaseAt` timestamp on assessments, plus an admin `Release results now` override (`resultsReleasedAt`) for already-ended assessments. Previously, results unlocked solely at `endsAt` or `stoppedAt`, which left no way to reveal self-paced/practice results immediately on submit or schedule a delayed post-grading reveal.

## Considered Options

- **Keep fixed `endsAt` / `stoppedAt` only**: Rejected because immediate practice feedback and scheduled cohort grading both require distinct reveal timing without altering the submission window.
- **Allow `Release results now` while `LIVE`**: Rejected to prevent early finishers from sharing answers while other candidates still have active attempts; `Stop Assessment` remains the intentional action to end a live test early.

## Consequences

- `AFTER_WINDOW_ENDS` remains the default, preserving existing timed-exam behavior.
- Manual early release is permitted only on `PUBLISHED` or `ARCHIVED` assessments whose window has ended (`windowState == ENDED`), requires optimistic-locking `lockVersion`, and clears on `Unpublish` (when zero attempts exist).
- Pre-release candidate status endpoints expose `answeredCount` and `questionCount` for submission confirmation summaries while continuing to withhold scores, correctness flags, and explanations until the effective `Result Release Timestamp`.
