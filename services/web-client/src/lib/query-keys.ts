export const queryKeys = {
  health: ["health"] as const,
  auth: {
    root: ["auth"] as const,
    session: ["auth", "session"] as const,
    me: ["auth", "me"] as const,
  },
  users: {
    root: ["users"] as const,
    all: ["users", "list"] as const,
  },
} as const
