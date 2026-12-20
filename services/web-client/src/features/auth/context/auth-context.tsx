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

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const sessionQuery = useSessionRestoreQuery()
  const loginMutation = useLoginMutation()
  const registerMutation = useRegisterMutation()
  const logoutMutation = useLogoutMutation()

  const user = sessionQuery.data ?? null
  const isInitializing = sessionQuery.isPending
  const sessionError = sessionQuery.isError
    ? parseApiError(sessionQuery.error)
    : null

  useEffect(() => {
    return subscribeUnauthorized(() => {
      clearSessionCaches(queryClient)
      notify.info("Session expired", {
        id: "session-expired",
        description: "Please sign in again to continue.",
      })
    })
  }, [queryClient])

  const retrySession = useCallback(async () => {
    await sessionQuery.refetch()
  }, [sessionQuery])

  const clearSessionError = useCallback(() => {
    clearSessionCaches(queryClient)
  }, [queryClient])

  const login = useCallback(
    async (input: LoginInput) => {
      const res = await loginMutation.mutateAsync(input)
      return res.user
    },
    [loginMutation],
  )

  const register = useCallback(
    async (input: RegisterInput) => {
      return registerMutation.mutateAsync(input)
    },
    [registerMutation],
  )

  const logout = useCallback(async () => {
    await logoutMutation.mutateAsync()
  }, [logoutMutation])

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
