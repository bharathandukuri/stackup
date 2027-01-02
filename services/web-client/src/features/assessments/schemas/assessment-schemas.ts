import { z } from "zod"

function hasAtMostTwoDecimals(value: number): boolean {
  if (!Number.isFinite(value)) {
    return false
  }
  const scaled = value * 100
  return Math.abs(scaled - Math.round(scaled)) < 1e-6
}

export const assessmentQuestionItemSchema = z.object({
  mcqId: z.string().uuid("Invalid MCQ id"),
  marks: z
    .number()
    .refine(Number.isFinite, "Marks must be a number")
    .refine((v) => v >= 0.01, "Marks must be greater than zero")
    .refine((v) => v <= 999999.99, "Marks must not exceed 999999.99")
    .refine(hasAtMostTwoDecimals, "Marks can have at most 2 decimal places"),
  negativeMarks: z
    .number()
    .refine(Number.isFinite, "Negative marks must be a number")
    .refine((v) => v >= 0, "Negative marks cannot be negative")
    .refine(
      (v) => v <= 999999.99,
      "Negative marks must not exceed 999999.99",
    )
    .refine(
      hasAtMostTwoDecimals,
      "Negative marks can have at most 2 decimal places",
    ),
})

export const assessmentFormSchema = z
  .object({
    title: z
      .string()
      .refine((v) => v.trim().length > 0, "Title is required")
      .refine(
        (v) => v.trim().length <= 200,
        "Title must not exceed 200 characters",
      ),
    description: z
      .string()
      .refine(
        (v) => v.trim().length <= 5000,
        "Description must not exceed 5000 characters",
      ),
    instructionsMarkdown: z
      .string()
      .refine(
        (v) => v.length <= 50000,
        "Instructions must not exceed 50000 characters",
      ),
    durationMinutes: z
      .number()
      .int("Duration must be a whole number of minutes")
      .min(1, "Duration must be at least 1 minute"),
    startsAt: z.string().nullable(),
    endsAt: z.string().nullable(),
    resultReleasePolicy: z.enum([
      "AFTER_WINDOW_ENDS",
      "IMMEDIATELY_ON_SUBMIT",
      "SCHEDULED_AT",
    ]),
    resultsReleaseAt: z.string().nullable(),
  })
  .superRefine((value, ctx) => {
    if (value.startsAt && value.endsAt) {
      const startMs = Date.parse(value.startsAt)
      const endMs = Date.parse(value.endsAt)
      if (!Number.isFinite(startMs) || !Number.isFinite(endMs)) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ["endsAt"],
          message: "Please provide valid start and end timestamps",
        })
        return
      }
      if (startMs >= endMs) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ["endsAt"],
          message: "End time must be after start time",
        })
        return
      }
      const windowMinutes = Math.floor((endMs - startMs) / 60_000)
      if (windowMinutes < value.durationMinutes) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ["endsAt"],
          message: `Window (${windowMinutes} min) must be at least as long as duration (${value.durationMinutes} min)`,
        })
      }
    }

    if (value.resultReleasePolicy === "SCHEDULED_AT") {
      if (!value.resultsReleaseAt) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ["resultsReleaseAt"],
          message: "Result release time is required for custom date & time",
        })
        return
      }
      const releaseMs = Date.parse(value.resultsReleaseAt)
      if (!Number.isFinite(releaseMs)) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ["resultsReleaseAt"],
          message: "Please provide a valid result release timestamp",
        })
        return
      }
      if (value.endsAt) {
        const endMs = Date.parse(value.endsAt)
        if (Number.isFinite(endMs) && releaseMs < endMs) {
          ctx.addIssue({
            code: z.ZodIssueCode.custom,
            path: ["resultsReleaseAt"],
            message: "Result release time must not be earlier than end time",
          })
        }
      }
    }
  })

export type AssessmentFormValues = z.infer<typeof assessmentFormSchema>
