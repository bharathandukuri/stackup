import { useQuery } from "@tanstack/react-query"
import { Button } from "./components/ui/button"
import apiClient from "./api/api-client"

type HealthStatus = {
  status: string
  components?: {
    db?: { status: string }
    redis?: { status: string }
  }
}

export function App() {
  const {
    data: health,
    isLoading,
    isError,
    refetch,
    isFetching,
  } = useQuery({
    queryKey: ["assessment-service-health"],
    queryFn: async () => {
      const response = await apiClient.get<HealthStatus>("/health")
      return response.data
    },
    retry: 1,
  })

  return (
    <div className="space-y-4 p-6">
      <h1 className="text-2xl font-bold">StackUp</h1>

      <p>
        Assessment Service:{" "}
        {isLoading ? "Checking..." : isError ? "DOWN" : health?.status}
      </p>

      {health?.components && (
        <>
          <p>PostgreSQL: {health.components.db?.status ?? "Unknown"}</p>
          <p>Redis: {health.components.redis?.status ?? "Unknown"}</p>
        </>
      )}

      <Button onClick={() => refetch()} disabled={isFetching}>
        {isFetching ? "Checking..." : "Refresh"}
      </Button>
    </div>
  )
}

export default App
