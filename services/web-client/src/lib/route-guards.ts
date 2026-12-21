import type { QueryClient } from "@tanstack/react-query"
import { redirect } from "@tanstack/react-router"
import { ensureSessionUser } from "@/features/auth/hooks/use-auth-queries"
import type { User } from "@/features/auth/types/auth"
import {
  DEFAULT_AUTH_REDIRECT,
  buildRedirectTarget,
  parseRedirectLocation,
  sanitizeRedirect,
} from "@/lib/redirect"

export interface AppRouterContext {
  queryClient: QueryClient
}

export interface RequireAuthOptions {
  allowPasswordChangeRequired?: boolean
}

/**
 * Ensures an authenticated session exists before entering a protected route,
 * redirecting unauthenticated visitors to `/login?redirect=...` and users with
 * `mustChangePassword` to `/change-password`.
 */
export async function requireAuthBeforeLoad(
  queryClient: QueryClient,
  location: { pathname: string; searchStr?: string; hash?: string },
  options: RequireAuthOptions = {},
): Promise<User> {
  const user = await ensureSessionUser(queryClient)
  if (!user) {
    const redirectTarget = buildRedirectTarget(location)
    throw redirect({
      to: "/login",
      search: redirectTarget ? { redirect: redirectTarget } : undefined,
      replace: true,
    })
  }

  if (
    user.mustChangePassword &&
    !options.allowPasswordChangeRequired &&
    location.pathname !== "/change-password"
  ) {
    const redirectTarget = buildRedirectTarget(location)
    throw redirect({
      to: "/change-password",
      search: redirectTarget ? { redirect: redirectTarget } : undefined,
      replace: true,
    })
  }

  return user
}

/**
 * Redirects already-authenticated users away from guest-only routes like `/login` or `/register`.
 */
export async function redirectIfAuthenticatedBeforeLoad(
  queryClient: QueryClient,
  target?: unknown,
): Promise<void> {
  const user = await ensureSessionUser(queryClient)
  if (!user) {
    return
  }

  if (user.mustChangePassword) {
    const safeTarget = sanitizeRedirect(target)
    const redirectParam =
      safeTarget === DEFAULT_AUTH_REDIRECT ? undefined : safeTarget
    throw redirect({
      to: "/change-password",
      search: redirectParam ? { redirect: redirectParam } : undefined,
      replace: true,
    })
  }

  const parsed = parseRedirectLocation(target)
  throw redirect({
    to: parsed.pathname as "/",
    ...(parsed.search ? { search: parsed.search as never } : {}),
    ...(parsed.hash ? { hash: parsed.hash } : {}),
    replace: true,
  })
}
