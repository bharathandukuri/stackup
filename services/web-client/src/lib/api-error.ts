import axios from "axios"

export const API_ERROR_CODES = {
  VALIDATION_ERROR: "VALIDATION_ERROR",
  EMAIL_ALREADY_EXISTS: "EMAIL_ALREADY_EXISTS",
  INVALID_CREDENTIALS: "INVALID_CREDENTIALS",
  ACCOUNT_DISABLED: "ACCOUNT_DISABLED",
  EMAIL_NOT_VERIFIED: "EMAIL_NOT_VERIFIED",
  INVALID_REFRESH_TOKEN: "INVALID_REFRESH_TOKEN",
  INVALID_ACTION_TOKEN: "INVALID_ACTION_TOKEN",
  AUTHENTICATION_REQUIRED: "AUTHENTICATION_REQUIRED",
  ACCESS_DENIED: "ACCESS_DENIED",
  RESOURCE_NOT_FOUND: "RESOURCE_NOT_FOUND",
  TOPIC_ALREADY_EXISTS: "TOPIC_ALREADY_EXISTS",
  TOPIC_IN_USE: "TOPIC_IN_USE",
  MCQ_IN_USE: "MCQ_IN_USE",
  MCQ_NOT_PUBLISHED: "MCQ_NOT_PUBLISHED",
  ASSESSMENT_NOT_EDITABLE: "ASSESSMENT_NOT_EDITABLE",
  ASSESSMENT_INVALID_STATE: "ASSESSMENT_INVALID_STATE",
  ASSESSMENT_IN_USE: "ASSESSMENT_IN_USE",
  ASSESSMENT_STOPPED: "ASSESSMENT_STOPPED",
  ASSESSMENT_NOT_LIVE: "ASSESSMENT_NOT_LIVE",
  INVITATION_IN_USE: "INVITATION_IN_USE",
  ATTEMPT_SESSION_TAKEN_OVER: "ATTEMPT_SESSION_TAKEN_OVER",
  ATTEMPT_STALE_WRITE: "ATTEMPT_STALE_WRITE",
  ATTEMPT_EXPIRED: "ATTEMPT_EXPIRED",
  ATTEMPT_ALREADY_FINALIZED: "ATTEMPT_ALREADY_FINALIZED",
  ATTEMPT_TERMINATED: "ATTEMPT_TERMINATED",
  OPTIMISTIC_LOCK_CONFLICT: "OPTIMISTIC_LOCK_CONFLICT",
  BAD_REQUEST: "BAD_REQUEST",
  CAPTCHA_FAILED: "CAPTCHA_FAILED",
  RATE_LIMIT_EXCEEDED: "RATE_LIMIT_EXCEEDED",
  SERVICE_UNAVAILABLE: "SERVICE_UNAVAILABLE",
} as const

export type ApiErrorCode =
  (typeof API_ERROR_CODES)[keyof typeof API_ERROR_CODES]

export interface ApiErrorPayload {
  status: number
  error: string
  code?: ApiErrorCode | string
  message: string
  path: string
  timestamp: string
  fieldErrors?: Record<string, string>
  captchaRequired?: boolean
}

export interface ParsedApiError {
  status?: number
  code?: ApiErrorCode | string
  message: string
  fieldErrors?: Record<string, string>
  captchaRequired?: boolean
  retryAfterSeconds?: number
  isUnauthorized: boolean
  isNetworkError: boolean
}

function getFallbackMessageForCode(
  code?: ApiErrorCode | string,
): string | undefined {
  switch (code) {
    case API_ERROR_CODES.VALIDATION_ERROR:
      return "Please check the highlighted fields."
    case API_ERROR_CODES.EMAIL_ALREADY_EXISTS:
      return "An account with this email already exists."
    case API_ERROR_CODES.INVALID_CREDENTIALS:
      return "Invalid email or password."
    case API_ERROR_CODES.ACCOUNT_DISABLED:
      return "This account has been disabled."
    case API_ERROR_CODES.EMAIL_NOT_VERIFIED:
      return "Please verify your email address before signing in."
    case API_ERROR_CODES.INVALID_ACTION_TOKEN:
      return "This link is invalid or has expired."
    case API_ERROR_CODES.INVALID_REFRESH_TOKEN:
    case API_ERROR_CODES.AUTHENTICATION_REQUIRED:
      return "Your session has expired. Please sign in again."
    case API_ERROR_CODES.ACCESS_DENIED:
      return "You do not have permission to perform this action."
    case API_ERROR_CODES.RESOURCE_NOT_FOUND:
      return "The requested resource was not found."
    case API_ERROR_CODES.TOPIC_ALREADY_EXISTS:
      return "A topic with this name or slug already exists under that parent."
    case API_ERROR_CODES.TOPIC_IN_USE:
      return "This topic cannot be modified or deleted while it is in use."
    case API_ERROR_CODES.MCQ_IN_USE:
      return "This MCQ is used in an assessment and cannot be deleted."
    case API_ERROR_CODES.MCQ_NOT_PUBLISHED:
      return "All questions in an assessment must be published before they can be used."
    case API_ERROR_CODES.ASSESSMENT_NOT_EDITABLE:
      return "This assessment can only be edited while it is in draft status."
    case API_ERROR_CODES.ASSESSMENT_INVALID_STATE:
      return "This action is not valid for the assessment's current status."
    case API_ERROR_CODES.ASSESSMENT_IN_USE:
      return "This assessment already has candidate attempts and cannot be modified."
    case API_ERROR_CODES.ASSESSMENT_STOPPED:
      return "This assessment has been stopped by an administrator."
    case API_ERROR_CODES.ASSESSMENT_NOT_LIVE:
      return "This assessment is not currently live."
    case API_ERROR_CODES.INVITATION_IN_USE:
      return "Cannot revoke an invitation after the candidate has started an attempt."
    case API_ERROR_CODES.ATTEMPT_SESSION_TAKEN_OVER:
      return "Your session was taken over by another tab or device."
    case API_ERROR_CODES.ATTEMPT_STALE_WRITE:
      return "A newer answer has already been saved for this question."
    case API_ERROR_CODES.ATTEMPT_EXPIRED:
      return "Your attempt deadline has expired."
    case API_ERROR_CODES.ATTEMPT_ALREADY_FINALIZED:
      return "This attempt has already been finalized."
    case API_ERROR_CODES.ATTEMPT_TERMINATED:
      return "Your attempt was terminated by an administrator."
    case API_ERROR_CODES.OPTIMISTIC_LOCK_CONFLICT:
      return "This record was modified elsewhere. Refresh and try again."
    case API_ERROR_CODES.BAD_REQUEST:
      return "Invalid request."
    case API_ERROR_CODES.CAPTCHA_FAILED:
      return "Please complete the security verification challenge."
    case API_ERROR_CODES.RATE_LIMIT_EXCEEDED:
      return "Too many requests. Please wait a moment and try again."
    case API_ERROR_CODES.SERVICE_UNAVAILABLE:
      return "Service is temporarily unavailable. Please try again shortly."
    default:
      return undefined
  }
}

function parseRetryAfterSeconds(headers: unknown): number | undefined {
  if (!headers || typeof headers !== "object") {
    return undefined
  }
  const rawHeader = (headers as Record<string, unknown>)["retry-after"]
  if (typeof rawHeader === "number" && Number.isFinite(rawHeader) && rawHeader > 0) {
    return Math.ceil(rawHeader)
  }
  if (typeof rawHeader === "string") {
    const parsed = Number.parseInt(rawHeader.trim(), 10)
    if (Number.isFinite(parsed) && parsed > 0) {
      return parsed
    }
  }
  return undefined
}

export function parseApiError(error: unknown): ParsedApiError {
  if (axios.isAxiosError<ApiErrorPayload>(error)) {
    const status = error.response?.status
    const payload = error.response?.data
    const code = payload?.code
    const isNetworkError = !error.response

    const isUnauthorized =
      status === 401 ||
      code === API_ERROR_CODES.INVALID_REFRESH_TOKEN ||
      code === API_ERROR_CODES.AUTHENTICATION_REQUIRED

    const message =
      payload?.message ||
      getFallbackMessageForCode(code) ||
      (isNetworkError
        ? "Unable to reach the server. Please check your connection."
        : "Request failed. Please try again.")

    const retryAfterSeconds = parseRetryAfterSeconds(error.response?.headers)

    return {
      status,
      code,
      message,
      fieldErrors: payload?.fieldErrors,
      captchaRequired:
        Boolean(payload?.captchaRequired) ||
        code === API_ERROR_CODES.CAPTCHA_FAILED,
      retryAfterSeconds,
      isUnauthorized,
      isNetworkError,
    }
  }

  if (error instanceof Error) {
    return {
      message: error.message,
      isUnauthorized: false,
      isNetworkError: false,
    }
  }

  return {
    message: "An unexpected error occurred.",
    isUnauthorized: false,
    isNetworkError: false,
  }
}

export function isApiErrorCode(
  error: unknown,
  code: ApiErrorCode,
): boolean {
  return parseApiError(error).code === code
}

export function formatRateLimitMessage(parsed: ParsedApiError): string {
  if (parsed.retryAfterSeconds && parsed.retryAfterSeconds > 0) {
    const unit = parsed.retryAfterSeconds === 1 ? "second" : "seconds"
    return `Too many attempts. Please wait ${parsed.retryAfterSeconds} ${unit} and try again.`
  }
  return parsed.message
}

export function extractApiErrorMessage(error: unknown): string {
  const parsed = parseApiError(error)

  if (parsed.code === API_ERROR_CODES.VALIDATION_ERROR && parsed.fieldErrors) {
    const firstFieldError = Object.values(parsed.fieldErrors)[0]
    if (firstFieldError) {
      return firstFieldError
    }
  }

  return parsed.message
}
