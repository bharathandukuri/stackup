import axios, {
  AxiosError,
  type AxiosInstance,
  type InternalAxiosRequestConfig,
} from "axios"
import type { AuthResponse } from "@/features/auth/types/auth"
import { API_ERROR_CODES, parseApiError } from "@/lib/api-error"
import {
  getAccessToken,
  notifyUnauthorized,
  setAccessToken,
} from "./token-store"

const DEFAULT_TIMEOUT_MS = 10_000

const AUTH_NO_RETRY_PATHS = [
  "/auth/login",
  "/auth/register",
  "/auth/refresh",
  "/auth/logout",
]

interface RetryableRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean
}

function getApiBaseUrl(): string {
  const rawUrl = import.meta.env.VITE_API_URL?.trim()
  if (!rawUrl) {
    throw new Error(
      "VITE_API_URL is not configured. Set it in .env or run via Taskfile.",
    )
  }

  return rawUrl.replace(/\/+$/, "")
}

const baseURL = getApiBaseUrl()

/**
 * Shared Axios client configured for assessment-service requests.
 */
export const apiClient: AxiosInstance = axios.create({
  baseURL,
  timeout: DEFAULT_TIMEOUT_MS,
  withCredentials: true,
  headers: {
    Accept: "application/json",
    "Content-Type": "application/json",
  },
})

let refreshPromise: Promise<string> | null = null

async function refreshAccessToken(): Promise<string> {
  if (!refreshPromise) {
    refreshPromise = axios
      .post<AuthResponse>(`${baseURL}/auth/refresh`, null, {
        timeout: DEFAULT_TIMEOUT_MS,
        withCredentials: true,
        headers: { Accept: "application/json" },
      })
      .then((res) => {
        setAccessToken(res.data.accessToken)
        return res.data.accessToken
      })
      .finally(() => {
        refreshPromise = null
      })
  }
  return refreshPromise
}

apiClient.interceptors.request.use((config) => {
  // Let the browser set the multipart boundary automatically for FormData uploads.
  if (config.data instanceof FormData) {
    config.headers.delete("Content-Type")
  }

  const token = getAccessToken()
  if (token && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${token}`
  }

  return config
})

apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as RetryableRequestConfig | undefined
    const status = error.response?.status
    const requestUrl = originalRequest?.url ?? ""

    const isAuthRoute = AUTH_NO_RETRY_PATHS.some((path) =>
      requestUrl.includes(path),
    )

    if (
      status !== 401 ||
      !originalRequest ||
      originalRequest._retry ||
      isAuthRoute
    ) {
      return Promise.reject(error)
    }

    originalRequest._retry = true

    try {
      const nextToken = await refreshAccessToken()
      originalRequest.headers.Authorization = `Bearer ${nextToken}`
      return apiClient(originalRequest)
    } catch (refreshError) {
      const parsed = parseApiError(refreshError)
      notifyUnauthorized(
        parsed.code === API_ERROR_CODES.ACCOUNT_DISABLED
          ? "disabled"
          : "expired",
      )
      return Promise.reject(refreshError)
    }
  },
)

export default apiClient
