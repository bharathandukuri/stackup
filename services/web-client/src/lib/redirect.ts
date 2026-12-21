export const DEFAULT_AUTH_REDIRECT = "/"

const DISALLOWED_REDIRECT_PATHS = [
  "/login",
  "/register",
  "/verify-email",
  "/forgot-password",
  "/reset-password",
] as const

const DUMMY_ORIGIN = "http://stackup.local"

/**
 * Validates that a redirect target stays on the same origin and avoids auth-loop routes.
 */
export function sanitizeRedirect(raw: unknown): string {
  if (typeof raw !== "string") {
    return DEFAULT_AUTH_REDIRECT
  }

  const trimmed = raw.trim()
  if (!trimmed.startsWith("/") || trimmed.startsWith("//") || trimmed.startsWith("/\\")) {
    return DEFAULT_AUTH_REDIRECT
  }

  try {
    const parsed = new URL(trimmed, DUMMY_ORIGIN)
    if (parsed.origin !== DUMMY_ORIGIN) {
      return DEFAULT_AUTH_REDIRECT
    }

    const pathname = parsed.pathname
    const isAuthRoute = DISALLOWED_REDIRECT_PATHS.some(
      (disallowed) =>
        pathname === disallowed || pathname.startsWith(`${disallowed}/`),
    )
    if (isAuthRoute) {
      return DEFAULT_AUTH_REDIRECT
    }

    return `${pathname}${parsed.search}${parsed.hash}`
  } catch {
    return DEFAULT_AUTH_REDIRECT
  }
}

/**
 * Extracts a safe `?redirect=` parameter value from the current router location,
 * returning `undefined` for the root path so `/login` URLs stay clean.
 */
export function buildRedirectTarget(location: {
  pathname: string
  searchStr?: string
  hash?: string
}): string | undefined {
  const hash = location.hash
    ? location.hash.startsWith("#")
      ? location.hash
      : `#${location.hash}`
    : ""
  const candidate = `${location.pathname}${location.searchStr ?? ""}${hash}`
  const sanitized = sanitizeRedirect(candidate)
  return sanitized === DEFAULT_AUTH_REDIRECT ? undefined : sanitized
}

export interface ParsedRedirectLocation {
  pathname: string
  search?: Record<string, string>
  hash?: string
}

/**
 * Splits a sanitized internal redirect URL into pathname, search params, and hash
 * for TanStack Router `redirect()` calls.
 */
export function parseRedirectLocation(raw: unknown): ParsedRedirectLocation {
  const safe = sanitizeRedirect(raw)
  const parsed = new URL(safe, DUMMY_ORIGIN)
  const searchEntries = Array.from(parsed.searchParams.entries())

  return {
    pathname: parsed.pathname,
    search:
      searchEntries.length > 0 ? Object.fromEntries(searchEntries) : undefined,
    hash: parsed.hash ? parsed.hash.slice(1) : undefined,
  }
}
