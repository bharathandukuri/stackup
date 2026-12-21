import type { Role } from "@/features/auth/types/auth"

export const USER_ROLE_LABELS: Record<Role, string> = {
  CANDIDATE: "Candidate",
  CREATOR: "Creator",
  ADMIN: "Admin",
}

export function generateTemporaryPassword(length = 16): string {
  const charset =
    "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%&*"
  const bytes = new Uint32Array(length)
  crypto.getRandomValues(bytes)
  return Array.from(bytes, (b) => charset[b % charset.length]).join("")
}
