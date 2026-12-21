import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  type ReactNode,
} from "react"
import { useQueryClient } from "@tanstack/react-query"
import {
  clearSessionCaches,
  useLoginMutation,
  useLogoutMutation,
  useRegisterMutation,
  useSessionRestoreQuery,
} from "@/features/auth/hooks/use-auth-queries"
import type {
  LoginInput,
  RegisterInput,
  RegisterResponse,
  Role,
  User,
} from "@/features/auth/types/auth"
import { parseApiError, type ParsedApiError } from "@/lib/api-error"
import { notify } from "@/lib/notify"
import { subscribeUnauthorized } from "@/lib/token-store"

interface AuthContextValue {
  user: User | null
  isAuthenticated: boolean
  isInitializing: boolean
  isLoggingOut: boolean
  sessionError: ParsedApiError | null
  retrySession: () => Promise<void>
  clearSessionError: () => void
  login: (input: LoginInput) => Promise<User>
  register: (input: RegisterInput) => Promise<RegisterResponse>
  logout: () => Promise<void>
  hasRole: (...roles: Role[]) => boolean
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({
  children,
  onUnauthorized,
}: {
  children: ReactNode
  onUnauthorized?: () => void
}) {
  const queryClient = useQueryClient()
  const sessionQuery = useSessionRestoreQuery()
  const loginMutation = useLoginMutation()
  const registerMutation = useRegisterMutation()
  const logoutMutation = useLogoutMutation()

  const user = sessionQuery.data ?? null
  const isInitializing = sessionQuery.isPending
  const sessionError = useMemo(
    () => (sessionQuery.isError ? parseApiError(sessionQuery.error) : null),
    [sessionQuery.isError, sessionQuery.error],
  )

  useEffect(() => {
    return subscribeUnauthorized((reason) => {
      clearSessionCaches(queryClient)
      if (reason === "disabled") {
        notify.error("Account disabled", {
          id: "account-disabled",
          description:
            "Your account has been disabled. Please contact an administrator to restore access.",
        })
      } else {
        notify.info("Session expired", {
          id: "session-expired",
          description: "Please sign in again to continue.",
        })
      }
      onUnauthorized?.()
    })
  }, [queryClient, onUnauthorized])

  const refetchSession = sessionQuery.refetch
  const loginMutateAsync = loginMutation.mutateAsync
  const registerMutateAsync = registerMutation.mutateAsync
  const logoutMutateAsync = logoutMutation.mutateAsync

  const retrySession = useCallback(async () => {
    await refetchSession()
  }, [refetchSession])

  const clearSessionError = useCallback(() => {
    clearSessionCaches(queryClient)
  }, [queryClient])

  const login = useCallback(
    async (input: LoginInput) => {
      const res = await loginMutateAsync(input)
      return res.user
    },
    [loginMutateAsync],
  )

  const register = useCallback(
    async (input: RegisterInput) => {
      return registerMutateAsync(input)
    },
    [registerMutateAsync],
  )

  const logout = useCallback(async () => {
    await logoutMutateAsync()
  }, [logoutMutateAsync])

  const hasRole = useCallback(
    (...roles: Role[]) => (user ? roles.includes(user.role) : false),
    [user],
  )

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      isAuthenticated: user !== null,
      isInitializing,
      isLoggingOut: logoutMutation.isPending,
      sessionError,
      retrySession,
      clearSessionError,
      login,
      register,
      logout,
      hasRole,
    }),
    [
      user,
      isInitializing,
      logoutMutation.isPending,
      sessionError,
      retrySession,
      clearSessionError,
      login,
      register,
      logout,
      hasRole,
    ],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) {
    throw new Error("useAuth must be used inside AuthProvider")
  }
  return ctx
}
