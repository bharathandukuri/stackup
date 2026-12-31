export const queryKeys = {
  health: ["health"] as const,
  auth: {
    root: ["auth"] as const,
    session: ["auth", "session"] as const,
    me: ["auth", "me"] as const,
    captchaConfig: ["auth", "captcha-config"] as const,
  },
  users: {
    root: ["users"] as const,
    list: (params: Record<string, unknown>) => ["users", "list", params] as const,
  },
  topics: {
    root: ["topics"] as const,
    tree: (search = "") => ["topics", "tree", search] as const,
    detail: (id: string) => ["topics", "detail", id] as const,
  },
  mcqs: {
    root: ["mcqs"] as const,
    list: (params: Record<string, unknown>) => ["mcqs", "list", params] as const,
    detail: (id: string) => ["mcqs", "detail", id] as const,
  },
  assessments: {
    root: ["assessments"] as const,
    list: (params: Record<string, unknown>) =>
      ["assessments", "list", params] as const,
    detail: (id: string) => ["assessments", "detail", id] as const,
    invitationsRoot: (id: string) =>
      ["assessments", "detail", id, "invitations"] as const,
    invitations: (id: string, params: Record<string, unknown>) =>
      ["assessments", "detail", id, "invitations", params] as const,
    attemptsRoot: (id: string) =>
      ["assessments", "detail", id, "attempts"] as const,
    attempts: (id: string, params: Record<string, unknown>) =>
      ["assessments", "detail", id, "attempts", params] as const,
    attemptDetail: (id: string, attemptId: string) =>
      ["assessments", "detail", id, "attempts", attemptId] as const,
  },
  attempts: {
    root: ["attempts"] as const,
    list: (params: Record<string, unknown>) =>
      ["attempts", "list", params] as const,
    preflight: (assessmentId: string) =>
      ["attempts", "preflight", assessmentId] as const,
    status: (attemptId: string) =>
      ["attempts", "status", attemptId] as const,
  },
} as const
