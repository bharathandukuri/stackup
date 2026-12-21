import type {
  AuthResponse,
  CaptchaConfigResponse,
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

function captchaHeaders(captchaToken?: string) {
  return captchaToken ? { "X-Captcha-Token": captchaToken } : undefined
}

export async function getCaptchaConfigApi(): Promise<CaptchaConfigResponse> {
  const { data } = await apiClient.get<CaptchaConfigResponse>(
    "/auth/captcha-config",
  )
  return data
}

export async function registerApi({
  captchaToken,
  ...payload
}: RegisterInput): Promise<RegisterResponse> {
  const { data } = await apiClient.post<RegisterResponse>(
    "/auth/register",
    payload,
    { headers: captchaHeaders(captchaToken) },
  )
  return data
}

export async function loginApi({
  captchaToken,
  ...payload
}: LoginInput): Promise<AuthResponse> {
  const { data } = await apiClient.post<AuthResponse>("/auth/login", payload, {
    headers: captchaHeaders(captchaToken),
  })
  return data
}

export async function verifyEmailApi(input: VerifyEmailInput): Promise<void> {
  await apiClient.post("/auth/verify-email", input)
}

export async function resendVerificationApi({
  captchaToken,
  ...payload
}: ResendVerificationInput): Promise<MessageResponse> {
  const { data } = await apiClient.post<MessageResponse>(
    "/auth/resend-verification",
    payload,
    { headers: captchaHeaders(captchaToken) },
  )
  return data
}

export async function forgotPasswordApi({
  captchaToken,
  ...payload
}: ForgotPasswordInput): Promise<MessageResponse> {
  const { data } = await apiClient.post<MessageResponse>(
    "/auth/forgot-password",
    payload,
    { headers: captchaHeaders(captchaToken) },
  )
  return data
}

export async function resetPasswordApi(
  input: ResetPasswordInput,
): Promise<void> {
  await apiClient.post("/auth/reset-password", input)
}

export async function changePasswordApi({
  captchaToken,
  ...payload
}: ChangePasswordInput): Promise<AuthResponse> {
  const { data } = await apiClient.post<AuthResponse>(
    "/auth/change-password",
    payload,
    { headers: captchaHeaders(captchaToken) },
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
