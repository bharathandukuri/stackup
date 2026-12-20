import {
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query"
import {
  getMeApi,
  loginApi,
  logoutApi,
  refreshApi,
  registerApi,
} from "@/features/auth/api/auth-api"
import type { AuthResponse, User } from "@/features/auth/types/auth"
import { parseApiError } from "@/lib/api-error"
import { queryKeys } from "@/lib/query-keys"
import { clearAccessToken, setAccessToken } from "@/lib/token-store"

function syncAuthenticatedSession(
  queryClient: ReturnType<typeof useQueryClient>,
  auth: AuthResponse,
) {
  setAccessToken(auth.accessToken)
  queryClient.setQueryData<User | null>(queryKeys.auth.session, auth.user)
  queryClient.setQueryData<User | null>(queryKeys.auth.me, auth.user)
}

export function clearSessionCaches(
  queryClient: ReturnType<typeof useQueryClient>,
) {
  clearAccessToken()
  queryClient.setQueryData<User | null>(queryKeys.auth.session, null)
  queryClient.setQueryData<User | null>(queryKeys.auth.me, null)
  queryClient.removeQueries({
    predicate: (query) =>
      query.queryKey[0] !== queryKeys.auth.root[0] &&
      query.queryKey[0] !== queryKeys.health[0],
  })
}

export function useSessionRestoreQuery() {
  const queryClient = useQueryClient()

  return useQuery({
    queryKey: queryKeys.auth.session,
    queryFn: async (): Promise<User | null> => {
      try {
        const res = await refreshApi()
        setAccessToken(res.accessToken)
        queryClient.setQueryData<User | null>(queryKeys.auth.me, res.user)
        return res.user
      } catch (error) {
        const parsed = parseApiError(error)
        if (parsed.isUnauthorized) {
          clearAccessToken()
          queryClient.setQueryData<User | null>(queryKeys.auth.me, null)
          return null
        }
        throw error
      }
    },
    staleTime: Infinity,
    gcTime: Infinity,
    retry: false,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  })
}

export function useMeQuery(enabled = true) {
  return useQuery({
    queryKey: queryKeys.auth.me,
    queryFn: getMeApi,
    enabled,
  })
}

export function useLoginMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (input: Parameters<typeof loginApi>[0]) => {
      const res = await loginApi(input)
      syncAuthenticatedSession(queryClient, res)
      return res
    },
  })
}

export function useRegisterMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (input: Parameters<typeof registerApi>[0]) => {
      const res = await registerApi(input)
      syncAuthenticatedSession(queryClient, res)
      return res
    },
  })
}

export function useRefreshMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async () => {
      try {
        const res = await refreshApi()
        syncAuthenticatedSession(queryClient, res)
        return res
      } catch (error) {
        if (parseApiError(error).isUnauthorized) {
          clearSessionCaches(queryClient)
        }
        throw error
      }
    },
  })
}

export function useLogoutMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async () => {
      try {
        await logoutApi()
      } finally {
        clearSessionCaches(queryClient)
      }
    },
  })
}
