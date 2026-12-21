export type Role = "CANDIDATE" | "CREATOR" | "ADMIN"

export interface User {
  id: string
  email: string
  fullName: string
  role: Role
  enabled: boolean
  emailVerified: boolean
  mustChangePassword: boolean
  createdAt: string
}

export interface AuthResponse {
  accessToken: string
  tokenType: string
  expiresIn: number
  user: User
}

export interface RegisterResponse {
  message: string
  user: User
}

export interface MessageResponse {
  message: string
}

export interface CaptchaConfigResponse {
  enabled: boolean
  provider: string
  siteKey: string | null
}

export interface LoginInput {
  email: string
  password: string
  captchaToken?: string
}

export interface RegisterInput {
  email: string
  password: string
  fullName: string
  website?: string
  captchaToken?: string
}

export interface VerifyEmailInput {
  token: string
}

export interface ResendVerificationInput {
  email: string
  captchaToken?: string
}

export interface ForgotPasswordInput {
  email: string
  website?: string
  captchaToken?: string
}

export interface ResetPasswordInput {
  token: string
  newPassword: string
}

export interface ChangePasswordInput {
  currentPassword: string
  newPassword: string
}
