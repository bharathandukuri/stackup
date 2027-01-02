import { describe, expect, it } from "vitest"
import { assessmentFormSchema } from "@/features/assessments/schemas/assessment-schemas"
import {
  evaluatePublishReadiness,
  formatInTimeZone,
  isoToZonedParts,
  zonedDateTimeToIso,
} from "@/features/assessments/utils/assessment-schedule"
import { cleanAssessmentsSearchParams } from "@/features/assessments/utils/assessment-search"

describe("cleanAssessmentsSearchParams", () => {
  it("strips defaults and invalid values while keeping valid filters", () => {
    expect(
      cleanAssessmentsSearchParams({
        page: 1,
        size: 10,
        q: "   ",
        status: "BOGUS",
        windowState: "NOW",
        sort: "questionCount",
        dir: "desc",
      }),
    ).toEqual({})

    expect(
      cleanAssessmentsSearchParams({
        page: 3,
        size: 20,
        q: "  DSA Quiz ",
        status: "PUBLISHED",
        windowState: "LIVE",
        sort: "startsAt",
        dir: "asc",
      }),
    ).toEqual({
      page: 3,
      size: 20,
      q: "DSA Quiz",
      status: "PUBLISHED",
      windowState: "LIVE",
      sort: "startsAt",
      dir: "asc",
    })
  })
})

describe("assessment-schedule time zone conversions and readiness", () => {
  it("round-trips date/time cleanly across fixed and DST time zones", () => {
    // Asia/Kolkata is UTC+05:30 -> 09:30 IST = 04:00 UTC
    const istIso = zonedDateTimeToIso("2026-06-15", "09:30", "Asia/Kolkata")
    expect(istIso).toBe("2026-06-15T04:00:00.000Z")
    expect(formatInTimeZone(istIso, "Asia/Kolkata")).toContain("2026")
    expect(isoToZonedParts(istIso, "Asia/Kolkata")).toEqual({
      date: "2026-06-15",
      time: "09:30",
    })

    // America/New_York EDT in June is UTC-04:00 -> 09:30 EDT = 13:30 UTC
    const nySummer = zonedDateTimeToIso("2026-06-15", "09:30", "America/New_York")
    expect(nySummer).toBe("2026-06-15T13:30:00.000Z")
    expect(isoToZonedParts(nySummer, "America/New_York")).toEqual({
      date: "2026-06-15",
      time: "09:30",
    })

    // America/New_York EST in January is UTC-05:00 -> 09:30 EST = 14:30 UTC
    const nyWinter = zonedDateTimeToIso("2026-01-15", "09:30", "America/New_York")
    expect(nyWinter).toBe("2026-01-15T14:30:00.000Z")
  })

  it("evaluates every publish readiness criterion individually", () => {
    const now = new Date("2026-06-01T10:00:00.000Z")

    const ready = evaluatePublishReadiness(
      {
        startsAt: "2026-06-01T11:00:00.000Z",
        endsAt: "2026-06-01T12:00:00.000Z",
        durationMinutes: 45,
        questionCount: 5,
        hasUnpublishedQuestions: false,
      },
      now,
    )
    expect(ready.canPublish).toBe(true)
    expect(ready.windowMinutes).toBe(60)

    const shortWindow = evaluatePublishReadiness(
      {
        startsAt: "2026-06-01T11:00:00.000Z",
        endsAt: "2026-06-01T11:30:00.000Z",
        durationMinutes: 45,
        questionCount: 5,
        hasUnpublishedQuestions: false,
      },
      now,
    )
    expect(shortWindow.windowCoversDuration).toBe(false)
    expect(shortWindow.canPublish).toBe(false)

    const pastEnd = evaluatePublishReadiness(
      {
        startsAt: "2026-06-01T08:00:00.000Z",
        endsAt: "2026-06-01T09:30:00.000Z",
        durationMinutes: 30,
        questionCount: 5,
        hasUnpublishedQuestions: false,
      },
      now,
    )
    expect(pastEnd.endsAtInFuture).toBe(false)
    expect(pastEnd.canPublish).toBe(false)

    const unpublishedMcq = evaluatePublishReadiness(
      {
        startsAt: "2026-06-01T11:00:00.000Z",
        endsAt: "2026-06-01T12:00:00.000Z",
        durationMinutes: 30,
        questionCount: 5,
        hasUnpublishedQuestions: true,
      },
      now,
    )
    expect(unpublishedMcq.hasNoUnpublishedQuestions).toBe(false)
    expect(unpublishedMcq.canPublish).toBe(false)
  })
})

describe("assessmentFormSchema", () => {
  it("allows unscheduled drafts and rejects windows shorter than duration", () => {
    const draftOk = assessmentFormSchema.safeParse({
      title: "DSA Week 1",
      description: "",
      instructionsMarkdown: "",
      durationMinutes: 30,
      startsAt: null,
      endsAt: null,
      resultReleasePolicy: "AFTER_WINDOW_ENDS",
      resultsReleaseAt: null,
    })
    expect(draftOk.success).toBe(true)

    const tooShort = assessmentFormSchema.safeParse({
      title: "DSA Week 1",
      description: "",
      instructionsMarkdown: "",
      durationMinutes: 60,
      startsAt: "2026-06-01T10:00:00.000Z",
      endsAt: "2026-06-01T10:30:00.000Z",
      resultReleasePolicy: "AFTER_WINDOW_ENDS",
      resultsReleaseAt: null,
    })
    expect(tooShort.success).toBe(false)

    const scheduledTooEarly = assessmentFormSchema.safeParse({
      title: "DSA Week 1",
      description: "",
      instructionsMarkdown: "",
      durationMinutes: 30,
      startsAt: "2026-06-01T10:00:00.000Z",
      endsAt: "2026-06-01T11:00:00.000Z",
      resultReleasePolicy: "SCHEDULED_AT",
      resultsReleaseAt: "2026-06-01T10:45:00.000Z",
    })
    expect(scheduledTooEarly.success).toBe(false)

    const scheduledOk = assessmentFormSchema.safeParse({
      title: "DSA Week 1",
      description: "",
      instructionsMarkdown: "",
      durationMinutes: 30,
      startsAt: "2026-06-01T10:00:00.000Z",
      endsAt: "2026-06-01T11:00:00.000Z",
      resultReleasePolicy: "SCHEDULED_AT",
      resultsReleaseAt: "2026-06-01T12:00:00.000Z",
    })
    expect(scheduledOk.success).toBe(true)
  })
})
