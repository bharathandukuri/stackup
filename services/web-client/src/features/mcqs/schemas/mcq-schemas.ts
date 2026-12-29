import { z } from "zod"

export const mcqOptionSchema = z.object({
  labelMarkdown: z
    .string()
    .refine((value) => value.trim().length > 0, "Option label is required"),
  correct: z.boolean(),
})

export const mcqFormSchema = z
  .object({
    topicId: z.string().uuid("Please select a topic"),
    promptMarkdown: z
      .string()
      .refine(
        (value) => value.trim().length > 0,
        "Question prompt is required",
      ),
    explanationMarkdown: z.string(),
    difficulty: z.enum(["EASY", "MEDIUM", "HARD"]),
    selectionMode: z.enum(["SINGLE", "MULTI"]),
    status: z.enum(["DRAFT", "PUBLISHED", "ARCHIVED"]),
    options: z
      .array(mcqOptionSchema)
      .min(2, "An MCQ must have at least 2 options")
      .max(6, "An MCQ can have at most 6 options"),
  })
  .superRefine((value, ctx) => {
    const correctCount = value.options.filter((opt) => opt.correct).length
    if (value.selectionMode === "SINGLE" && correctCount !== 1) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ["options"],
        message: "Single-choice MCQs must have exactly one correct option",
      })
    } else if (value.selectionMode === "MULTI" && correctCount < 1) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ["options"],
        message: "Multi-select MCQs must have at least one correct option",
      })
    }
  })

export type McqFormValues = z.infer<typeof mcqFormSchema>
