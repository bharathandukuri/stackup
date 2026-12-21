import {
  queryOptions,
  useMutation,
  useQuery,
  useQueryClient,
  type QueryClient,
} from "@tanstack/react-query"
import {
  changePasswordApi,
  forgotPasswordApi,
  getCaptchaConfigApi,
  getMeApi,
  loginApi,
  logoutApi,
  refreshApi,
  registerApi,
  resendVerificationApi,
  resetPasswordApi,
  verifyEmailApi,
} from "@/features/auth/api/auth-api"
import type { AuthResponse, User } from "@/features/auth/types/auth"
import { API_ERROR_CODES, parseApiError } from "@/lib/api-error"
import { notify } from "@/lib/notify"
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

export class SessionVerificationError extends Error {
  readonly causeError: unknown

  constructor(causeError: unknown) {
    super(
      causeError instanceof Error
        ? causeError.message
        : "Unable to verify session",
    )
    this.name = "SessionVerificationError"
    this.causeError = causeError
  }
}

export function sessionQueryOptions(queryClient: QueryClient) {
  return queryOptions({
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
          if (parsed.code === API_ERROR_CODES.ACCOUNT_DISABLED) {
            notify.error("Account disabled", {
              id: "account-disabled",
              description:
                "Your account has been disabled. Please contact an administrator.",
            })
          }
          return null
        }
        throw new SessionVerificationError(error)
      }
    },
    staleTime: Infinity,
    gcTime: Infinity,
    retry: false,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  })
}

export function ensureSessionUser(queryClient: QueryClient): Promise<User | null> {
  return queryClient.ensureQueryData(sessionQueryOptions(queryClient))
}

export function useSessionRestoreQuery() {
  const queryClient = useQueryClient()
  return useQuery(sessionQueryOptions(queryClient))
}

export function useMeQuery(enabled = true) {
  return useQuery({
    queryKey: queryKeys.auth.me,
    queryFn: getMeApi,
    enabled,
  })
}

export function useCaptchaConfigQuery() {
  return useQuery({
    queryKey: queryKeys.auth.captchaConfig,
    queryFn: getCaptchaConfigApi,
    staleTime: 5 * 60 * 1000,
    gcTime: 10 * 60 * 1000,
    retry: 1,
    refetchOnWindowFocus: false,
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
  return useMutation({
    mutationFn: registerApi,
  })
}

export function useVerifyEmailMutation() {
  return useMutation({
    mutationFn: verifyEmailApi,
  })
}

export function useResendVerificationMutation() {
  return useMutation({
    mutationFn: resendVerificationApi,
  })
}

export function useForgotPasswordMutation() {
  return useMutation({
    mutationFn: forgotPasswordApi,
  })
}

export function useResetPasswordMutation() {
  return useMutation({
    mutationFn: resetPasswordApi,
  })
}

export function useChangePasswordMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (input: Parameters<typeof changePasswordApi>[0]) => {
      const res = await changePasswordApi(input)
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
