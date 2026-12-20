import type {
  AuthResponse,
  LoginInput,
  RegisterInput,
  User,
} from "@/features/auth/types/auth"
import apiClient from "@/lib/api-client"

export async function registerApi(input: RegisterInput): Promise<AuthResponse> {
  const { data } = await apiClient.post<AuthResponse>("/auth/register", input)
  return data
}

export async function loginApi(input: LoginInput): Promise<AuthResponse> {
  const { data } = await apiClient.post<AuthResponse>("/auth/login", input)
  return data
}

export async function refreshApi(): Promise<AuthResponse> {
  const { data } = await apiClient.post<AuthResponse>("/auth/refresh")
  return data
}

export async function logoutApi(): Promise<void> {
  await apiClient.post("/auth/logout")
}

export async function getMeApi(): Promise<User> {
  const { data } = await apiClient.get<User>("/auth/me")
  return data
}
