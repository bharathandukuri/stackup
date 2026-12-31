import { z } from "zod"

export const MAX_INVITE_BATCH_SIZE = 500

const emailSchema = z.string().email().max(320)

export interface ParsedInviteEmails {
  validEmails: string[]
  invalidEmails: string[]
  duplicateCount: number
}

export function parseInviteEmailInput(rawInput: string): ParsedInviteEmails {
  const tokens = rawInput
    .split(/[\s,;]+/)
    .map((token) => token.trim().toLowerCase())
    .filter((token) => token.length > 0)

  const seen = new Set<string>()
  const validEmails: string[] = []
  const invalidEmails: string[] = []
  let duplicateCount = 0

  for (const token of tokens) {
    if (!emailSchema.safeParse(token).success) {
      if (!invalidEmails.includes(token)) {
        invalidEmails.push(token)
      }
      continue
    }
    if (seen.has(token)) {
      duplicateCount += 1
      continue
    }
    seen.add(token)
    validEmails.push(token)
  }

  return {
    validEmails,
    invalidEmails,
    duplicateCount,
  }
}
