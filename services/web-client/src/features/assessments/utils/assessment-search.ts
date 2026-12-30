import type {
  AssessmentSortField,
  AssessmentStatus,
  AssessmentWindowState,
} from "@/features/assessments/types/assessment"

export const DEFAULT_ASSESSMENT_PAGE_SIZE = 10
export const ALLOWED_ASSESSMENT_PAGE_SIZES = new Set([10, 20, 30, 50])

export const ALLOWED_ASSESSMENT_SORT_FIELDS = new Set<AssessmentSortField>([
  "createdAt",
  "updatedAt",
  "startsAt",
  "title",
  "durationMinutes",
])

export interface AssessmentsSearchParams {
  page?: number
  size?: number
  q?: string
  status?: AssessmentStatus
  windowState?: AssessmentWindowState
  sort?: AssessmentSortField
  dir?: "asc" | "desc"
}

export function cleanAssessmentsSearchParams(
  raw: Record<string, unknown>,
): AssessmentsSearchParams {
  const result: AssessmentsSearchParams = {}

  const rawPage = Number(raw.page)
  if (Number.isInteger(rawPage) && rawPage >= 2) {
    result.page = rawPage
  }

  const rawSize = Number(raw.size)
  if (
    Number.isInteger(rawSize) &&
    rawSize !== DEFAULT_ASSESSMENT_PAGE_SIZE &&
    ALLOWED_ASSESSMENT_PAGE_SIZES.has(rawSize)
  ) {
    result.size = rawSize
  }

  if (typeof raw.q === "string") {
    const trimmed = raw.q.trim()
    if (trimmed.length > 0) {
      result.q = trimmed
    }
  }

  if (
    raw.status === "DRAFT" ||
    raw.status === "PUBLISHED" ||
    raw.status === "ARCHIVED"
  ) {
    result.status = raw.status
  }

  if (
    raw.windowState === "UNSCHEDULED" ||
    raw.windowState === "UPCOMING" ||
    raw.windowState === "LIVE" ||
    raw.windowState === "ENDED"
  ) {
    result.windowState = raw.windowState
  }

  if (
    typeof raw.sort === "string" &&
    ALLOWED_ASSESSMENT_SORT_FIELDS.has(raw.sort as AssessmentSortField)
  ) {
    const sortField = raw.sort as AssessmentSortField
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
