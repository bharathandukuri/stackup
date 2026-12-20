import { useQuery } from "@tanstack/react-query"
import { getHealthApi } from "@/features/health/api/health-api"
import { queryKeys } from "@/lib/query-keys"

export function useHealthQuery(enabled = true) {
  return useQuery({
    queryKey: queryKeys.health,
    queryFn: getHealthApi,
    enabled,
    retry: 1,
  })
}
