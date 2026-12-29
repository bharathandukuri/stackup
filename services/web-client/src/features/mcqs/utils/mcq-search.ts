import type { McqDifficulty, McqStatus } from "@/features/mcqs/types/mcq"

export const DEFAULT_MCQ_PAGE_SIZE = 10
export const ALLOWED_MCQ_PAGE_SIZES = new Set([10, 20, 30, 50])

export type McqSortField = "createdAt" | "updatedAt" | "difficulty" | "status"

export const ALLOWED_MCQ_SORT_FIELDS = new Set<McqSortField>([
  "createdAt",
  "updatedAt",
  "difficulty",
  "status",
])

export interface McqsSearchParams {
  page?: number
  size?: number
  q?: string
  topicId?: string
  difficulty?: McqDifficulty
  status?: McqStatus
  sort?: McqSortField
  dir?: "asc" | "desc"
}

export function cleanMcqsSearchParams(
  raw: Record<string, unknown>,
): McqsSearchParams {
  const result: McqsSearchParams = {}

  const rawPage = Number(raw.page)
  if (Number.isInteger(rawPage) && rawPage >= 2) {
    result.page = rawPage
  }

  const rawSize = Number(raw.size)
  if (
    Number.isInteger(rawSize) &&
    rawSize !== DEFAULT_MCQ_PAGE_SIZE &&
    ALLOWED_MCQ_PAGE_SIZES.has(rawSize)
  ) {
    result.size = rawSize
  }

  if (typeof raw.q === "string") {
    const trimmed = raw.q.trim()
    if (trimmed.length > 0) {
      result.q = trimmed
    }
  }

  if (typeof raw.topicId === "string" && raw.topicId.trim().length > 0) {
    result.topicId = raw.topicId.trim()
  }

  if (
    raw.difficulty === "EASY" ||
    raw.difficulty === "MEDIUM" ||
    raw.difficulty === "HARD"
  ) {
    result.difficulty = raw.difficulty
  }

  if (
    raw.status === "DRAFT" ||
    raw.status === "PUBLISHED" ||
    raw.status === "ARCHIVED"
  ) {
    result.status = raw.status
  }

  if (
    typeof raw.sort === "string" &&
    ALLOWED_MCQ_SORT_FIELDS.has(raw.sort as McqSortField)
  ) {
    const sortField = raw.sort as McqSortField
    const dir = raw.dir === "asc" || raw.dir === "desc" ? raw.dir : "desc"
    if (sortField !== "createdAt" || dir !== "desc") {
      result.sort = sortField
      result.dir = dir
    }
  } else if (raw.dir === "asc") {
    result.sort = "createdAt"
    result.dir = "asc"
  }

  return result
}
