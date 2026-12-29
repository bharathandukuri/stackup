import { z } from "zod"

const SLUG_REGEX = /^[a-z0-9]+(?:-[a-z0-9]+)*$/

export const topicFormSchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, "Topic name is required")
    .max(100, "Topic name must be at most 100 characters"),
  slug: z
    .string()
    .trim()
    .max(120, "Topic slug must be at most 120 characters")
    .refine(
      (value) => value === "" || SLUG_REGEX.test(value),
      "Slug may contain only lowercase letters, numbers, and hyphens",
    ),
  description: z
    .string()
    .trim()
    .max(500, "Description must be at most 500 characters"),
  parentId: z.string(),
  displayOrder: z
    .number({ message: "Display order must be a number" })
    .int("Display order must be a whole number")
    .min(0, "Display order must be zero or positive"),
})

export type TopicFormValues = z.infer<typeof topicFormSchema>
