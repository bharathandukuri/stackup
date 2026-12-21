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
} as const
