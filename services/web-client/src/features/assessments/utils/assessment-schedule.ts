import type {
  AssessmentDetail,
  ResultReleasePolicy,
} from "@/features/assessments/types/assessment"

const DATE_RE = /^(\d{4})-(\d{2})-(\d{2})$/
const TIME_RE = /^(\d{2}):(\d{2})$/

export const COMMON_TIME_ZONES: readonly string[] = [
  "UTC",
  "Asia/Kolkata",
  "Asia/Singapore",
  "Asia/Tokyo",
  "Europe/London",
  "Europe/Berlin",
  "America/New_York",
  "America/Chicago",
  "America/Los_Angeles",
  "Australia/Sydney",
]

export function getLocalTimeZone(): string {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC"
  } catch {
    return "UTC"
  }
}

export function getSelectableTimeZones(extraZone?: string): string[] {
  const zones = new Set<string>([getLocalTimeZone(), ...COMMON_TIME_ZONES])
  if (extraZone && extraZone.trim().length > 0) {
    zones.add(extraZone.trim())
  }
  return Array.from(zones)
}

interface WallParts {
  year: number
  month: number
  day: number
  hour: number
  minute: number
}

function getWallPartsInZone(date: Date, timeZone: string): WallParts {
  const formatter = new Intl.DateTimeFormat("en-CA", {
    timeZone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  })

  const parts = formatter.formatToParts(date)
  const map: Record<string, number> = {}
  for (const part of parts) {
    if (part.type !== "literal") {
      map[part.type] = Number.parseInt(part.value, 10)
    }
  }

  return {
    year: map.year,
    month: map.month,
    day: map.day,
    hour: map.hour === 24 ? 0 : map.hour,
    minute: map.minute,
  }
}

function pad2(n: number): string {
  return String(n).padStart(2, "0")
}

export function dateStringToLocalDate(
  dateStr: string | null | undefined,
): Date | undefined {
  if (!dateStr) {
    return undefined
  }
  const match = DATE_RE.exec(dateStr.trim())
  if (!match) {
    return undefined
  }
  const year = Number.parseInt(match[1], 10)
  const month = Number.parseInt(match[2], 10)
  const day = Number.parseInt(match[3], 10)
  const date = new Date(year, month - 1, day)
  if (
    date.getFullYear() !== year ||
    date.getMonth() !== month - 1 ||
    date.getDate() !== day
  ) {
    return undefined
  }
  return date
}

export function localDateToDateString(date: Date | undefined): string | null {
  if (!date || Number.isNaN(date.getTime())) {
    return null
  }
  return `${String(date.getFullYear()).padStart(4, "0")}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`
}

/**
 * Converts a calendar date ("YYYY-MM-DD") and time ("HH:mm") interpreted in the
 * given IANA `timeZone` into a UTC ISO-8601 timestamp string.
 */
export function zonedDateTimeToIso(
  dateStr: string,
  timeStr: string,
  timeZone: string,
): string | null {
  const dateMatch = DATE_RE.exec(dateStr.trim())
  const timeMatch = TIME_RE.exec(timeStr.trim())
  if (!dateMatch || !timeMatch) {
    return null
  }

  const year = Number.parseInt(dateMatch[1], 10)
  const month = Number.parseInt(dateMatch[2], 10)
  const day = Number.parseInt(dateMatch[3], 10)
  const hour = Number.parseInt(timeMatch[1], 10)
  const minute = Number.parseInt(timeMatch[2], 10)

  if (month < 1 || month > 12 || day < 1 || day > 31 || hour > 23 || minute > 59) {
    return null
  }

  const targetUtcAsWall = Date.UTC(year, month - 1, day, hour, minute, 0, 0)
  let guess = targetUtcAsWall

  // Two iterations converge accurately across DST offsets.
  for (let i = 0; i < 3; i++) {
    const actual = getWallPartsInZone(new Date(guess), timeZone)
    const actualAsUtc = Date.UTC(
      actual.year,
      actual.month - 1,
      actual.day,
      actual.hour,
      actual.minute,
      0,
      0,
    )
    const diff = targetUtcAsWall - actualAsUtc
    guess += diff
    if (diff === 0) {
      break
    }
  }

  return new Date(guess).toISOString()
}

export function isoToZonedParts(
  iso: string | null | undefined,
  timeZone: string,
): { date: string; time: string } | null {
  if (!iso) {
    return null
  }
  const parsed = new Date(iso)
  if (Number.isNaN(parsed.getTime())) {
    return null
  }
  const wall = getWallPartsInZone(parsed, timeZone)
  return {
    date: `${String(wall.year).padStart(4, "0")}-${pad2(wall.month)}-${pad2(wall.day)}`,
    time: `${pad2(wall.hour)}:${pad2(wall.minute)}`,
  }
}

export function formatInTimeZone(
  iso: string | null | undefined,
  timeZone: string,
): string {
  if (!iso) {
    return "—"
  }
  const parsed = new Date(iso)
  if (Number.isNaN(parsed.getTime())) {
    return "—"
  }
  return new Intl.DateTimeFormat("en-US", {
    timeZone,
    year: "numeric",
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    timeZoneName: "short",
  }).format(parsed)
}

export interface PublishReadinessReport {
  hasBothDates: boolean
  startsBeforeEnds: boolean
  endsAtInFuture: boolean
  windowCoversDuration: boolean
  hasValidReleaseSchedule: boolean
  hasQuestions: boolean
  hasNoUnpublishedQuestions: boolean
  windowMinutes: number | null
  canPublish: boolean
}

export function formatResultReleasePolicyLabel(
  policy: ResultReleasePolicy | undefined,
): string {
  switch (policy) {
    case "IMMEDIATELY_ON_SUBMIT":
      return "Immediately on Submit"
    case "SCHEDULED_AT":
      return "Custom Date & Time"
    case "AFTER_WINDOW_ENDS":
    default:
      return "After Assessment Closes"
  }
}

export function canReleaseResultsNow(
  assessment: Pick<
    AssessmentDetail,
    | "status"
    | "windowState"
    | "stoppedAt"
    | "resultsReleasedAt"
    | "resultReleasePolicy"
    | "resultsReleaseAt"
  >,
  nowMs: number = Date.now(),
): boolean {
  if (assessment.status !== "PUBLISHED" && assessment.status !== "ARCHIVED") {
    return false
  }
  if (assessment.windowState !== "ENDED") {
    return false
  }
  if (assessment.stoppedAt || assessment.resultsReleasedAt) {
    return false
  }
  if (assessment.resultReleasePolicy !== "SCHEDULED_AT") {
    return false
  }
  if (!assessment.resultsReleaseAt) {
    return false
  }
  const releaseMs = Date.parse(assessment.resultsReleaseAt)
  return Number.isFinite(releaseMs) && releaseMs > nowMs
}

export function summarizeQuestionPrompt(
  markdown: string,
  maxLength?: number,
): string {
  const plain = markdown
    .replace(/!\[[^\]]*\]\([^)]*\)/g, " [Image] ")
    .replace(/<img\b[^>]*>/gi, " [Image] ")
    .replace(/```[\s\S]*?```/g, " [Code] ")
    .replace(/`([^`]*)`/g, "$1")
    .replace(/<[^>]+>/g, " ")
    .replace(/^#{1,6}\s+/gm, "")
    .replace(/[*_~>]+/g, "")
    .replace(/\s+/g, " ")
    .trim()
  if (!plain) {
    return "Question"
  }
  if (maxLength && plain.length > maxLength) {
    return `${plain.slice(0, maxLength)}…`
  }
  return plain
}

export function evaluatePublishReadiness(
  params: {
    startsAt: string | null
    endsAt: string | null
    durationMinutes: number
    questionCount: number
    hasUnpublishedQuestions: boolean
    resultReleasePolicy?: ResultReleasePolicy
    resultsReleaseAt?: string | null
  },
  now: Date = new Date(),
): PublishReadinessReport {
  const startMs = params.startsAt ? Date.parse(params.startsAt) : Number.NaN
  const endMs = params.endsAt ? Date.parse(params.endsAt) : Number.NaN

  const hasBothDates = Number.isFinite(startMs) && Number.isFinite(endMs)
  const startsBeforeEnds = hasBothDates && startMs < endMs
  const endsAtInFuture = hasBothDates && endMs > now.getTime()
  const windowMinutes = startsBeforeEnds
    ? Math.floor((endMs - startMs) / 60_000)
    : null
  const windowCoversDuration =
    windowMinutes !== null &&
    params.durationMinutes >= 1 &&
    windowMinutes >= params.durationMinutes
  const hasValidReleaseSchedule =
    params.resultReleasePolicy !== "SCHEDULED_AT" ||
    Boolean(
      params.resultsReleaseAt &&
        Number.isFinite(Date.parse(params.resultsReleaseAt)) &&
        (!Number.isFinite(endMs) ||
          Date.parse(params.resultsReleaseAt) >= endMs),
    )
  const hasQuestions = params.questionCount > 0
  const hasNoUnpublishedQuestions = !params.hasUnpublishedQuestions

  return {
    hasBothDates,
    startsBeforeEnds,
    endsAtInFuture,
    windowCoversDuration,
    hasValidReleaseSchedule,
    hasQuestions,
    hasNoUnpublishedQuestions,
    windowMinutes,
    canPublish:
      hasBothDates &&
      startsBeforeEnds &&
      endsAtInFuture &&
      windowCoversDuration &&
      hasValidReleaseSchedule &&
      hasQuestions &&
      hasNoUnpublishedQuestions,
  }
}
