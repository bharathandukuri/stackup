import axios, { type AxiosInstance } from "axios"

const DEFAULT_TIMEOUT_MS = 10_000

function getApiBaseUrl(): string {
  const rawUrl = import.meta.env.VITE_API_URL?.trim()
  if (!rawUrl) {
    throw new Error(
      "VITE_API_URL is not configured. Set it in .env or run via Taskfile.",
    )
  }

  return rawUrl.replace(/\/+$/, "")
}

/**
 * Shared Axios client configured for assessment-service requests.
 */
export const apiClient: AxiosInstance = axios.create({
  baseURL: getApiBaseUrl(),
  timeout: DEFAULT_TIMEOUT_MS,
  withCredentials: true,
  headers: {
    Accept: "application/json",
    "Content-Type": "application/json",
  },
})

apiClient.interceptors.request.use((config) => {
  // Let the browser set the multipart boundary automatically for FormData uploads.
  if (config.data instanceof FormData) {
    config.headers.delete("Content-Type")
  }

  return config
})

export default apiClient
