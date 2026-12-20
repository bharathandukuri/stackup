import type {
  AuthResponse,
  ChangePasswordInput,
  ForgotPasswordInput,
  LoginInput,
  MessageResponse,
  RegisterInput,
  RegisterResponse,
  ResendVerificationInput,
  ResetPasswordInput,
  User,
  VerifyEmailInput,
} from "@/features/auth/types/auth"
import apiClient from "@/lib/api-client"

export async function registerApi(
  input: RegisterInput,
): Promise<RegisterResponse> {
  const { data } = await apiClient.post<RegisterResponse>(
    "/auth/register",
    input,
  )
  return data
}

export async function loginApi(input: LoginInput): Promise<AuthResponse> {
  const { data } = await apiClient.post<AuthResponse>("/auth/login", input)
  return data
}

export async function verifyEmailApi(input: VerifyEmailInput): Promise<void> {
  await apiClient.post("/auth/verify-email", input)
}

export async function resendVerificationApi(
  input: ResendVerificationInput,
): Promise<MessageResponse> {
  const { data } = await apiClient.post<MessageResponse>(
    "/auth/resend-verification",
    input,
  )
  return data
}

export async function forgotPasswordApi(
  input: ForgotPasswordInput,
): Promise<MessageResponse> {
  const { data } = await apiClient.post<MessageResponse>(
    "/auth/forgot-password",
    input,
  )
  return data
}

export async function resetPasswordApi(
  input: ResetPasswordInput,
): Promise<void> {
  await apiClient.post("/auth/reset-password", input)
}

export async function changePasswordApi(
  input: ChangePasswordInput,
): Promise<AuthResponse> {
  const { data } = await apiClient.post<AuthResponse>(
    "/auth/change-password",
    input,
  )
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
