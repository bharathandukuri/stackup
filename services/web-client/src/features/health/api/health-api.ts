import type { HealthStatus } from "@/features/health/types/health"
import apiClient from "@/lib/api-client"

export async function getHealthApi(): Promise<HealthStatus> {
  const { data } = await apiClient.get<HealthStatus>("/health")
  return data
}
