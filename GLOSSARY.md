# StackUp

Open-source, self-hosted technical assessment platform for authoring question banks, conducting timed assessments, and reviewing candidate attempts.

## Language

**Assessment**:
A timed evaluation composed of ordered questions from the bank, scheduled within a time window for invited **Candidates**.
_Avoid_: Test, exam, quiz

**Published Snapshot**:
The frozen copy of an **Assessment**'s settings, questions, options, marks, explanations, and referenced media captured at publish time.
_Avoid_: Live copy, frozen draft

**Result Release Policy**:
The rule determining when a **Candidate** can view scores, correct answers, and explanations after finalizing an **Attempt**: **After Assessment Closes**, **Immediately on Submit**, or **Custom Date & Time**.
_Avoid_: Visibility setting, grading schedule

**Result Release Timestamp**:
The configured or computed instant from which finalized **Attempts** of an **Assessment** reveal scores and full question review (including early unlock via stopping or manual release).
_Avoid_: Reveal date, unlock time

**Candidate**:
An invited, non-admin verified user eligible to preview and complete an **Assessment**.
_Avoid_: Student, participant, test-taker

**Attempt**:
A **Candidate**'s timed session completing a **Published Snapshot**, tracked from start through autosave, finalization, and post-submission review.
_Avoid_: Submission, session, run

**Preflight**:
The readiness view showing an **Assessment**'s schedule, instructions, and scoring rules where a **Candidate** acknowledges the rules before starting an **Attempt**.
_Avoid_: Lobby, welcome screen

**Question Palette**:
The sidebar navigator inside an **Attempt** workspace showing question numbers and progress states (`Current`, `Answered`, `Unanswered`).
_Avoid_: Question grid, navigator
