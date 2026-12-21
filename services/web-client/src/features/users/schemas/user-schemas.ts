import { z } from "zod"

export const createUserSchema = z.object({
  fullName: z
    .string()
    .trim()
    .min(1, "Full name is required")
    .max(120, "Full name must be at most 120 characters"),
  email: z
    .string()
    .trim()
    .min(1, "Email is required")
    .max(255, "Email must be at most 255 characters")
    .email("Email must be valid"),
  password: z
    .string()
    .refine((value) => value.trim().length > 0, "Password is required")
    .min(8, "Password must be between 8 and 72 characters")
    .max(72, "Password must be between 8 and 72 characters"),
  role: z.enum(["CANDIDATE", "CREATOR", "ADMIN"]),
  emailVerified: z.boolean(),
  mustChangePassword: z.boolean(),
})

export type CreateUserFormValues = z.infer<typeof createUserSchema>

export const updateUserSchema = z.object({
  fullName: z
    .string()
    .trim()
    .min(1, "Full name is required")
    .max(120, "Full name must be at most 120 characters"),
  email: z
    .string()
    .trim()
    .min(1, "Email is required")
    .max(255, "Email must be at most 255 characters")
    .email("Email must be valid"),
  password: z
    .string()
    .refine(
      (value) => value.length === 0 || (value.trim().length > 0 && value.length >= 8),
      "Password must be at least 8 characters",
    )
    .max(72, "Password must be at most 72 characters"),
  role: z.enum(["CANDIDATE", "CREATOR", "ADMIN"]),
  enabled: z.boolean(),
  emailVerified: z.boolean(),
  mustChangePassword: z.boolean(),
})

export type UpdateUserFormValues = z.infer<typeof updateUserSchema>
