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

export interface LoginInput {
  email: string
  password: string
}

export interface RegisterInput {
  email: string
  password: string
  fullName: string
}

export interface VerifyEmailInput {
  token: string
}

export interface ResendVerificationInput {
  email: string
}

export interface ForgotPasswordInput {
  email: string
}

export interface ResetPasswordInput {
  token: string
  newPassword: string
}

export interface ChangePasswordInput {
  currentPassword: string
  newPassword: string
}
