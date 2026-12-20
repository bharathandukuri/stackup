export type Role = "CANDIDATE" | "CREATOR" | "ADMIN"

export interface User {
  id: string
  email: string
  fullName: string
  role: Role
  enabled: boolean
  createdAt: string
}

export interface AuthResponse {
  accessToken: string
  tokenType: string
  expiresIn: number
  user: User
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
