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

const PENDING_AUTH_REDIRECT_KEY = "stackup:post-auth-redirect"
const PENDING_AUTH_REDIRECT_TTL_MS = 2 * 60 * 60 * 1000

/**
 * Persists a validated internal redirect target across tabs so users who sign up
 * and verify their email from an inbox link return to their intended page.
 */
export function savePendingAuthRedirect(raw: unknown): string | undefined {
  const safe = sanitizeRedirect(raw)
  if (safe === DEFAULT_AUTH_REDIRECT) {
    clearPendingAuthRedirect()
    return undefined
  }
  try {
    if (typeof window !== "undefined" && window.localStorage) {
      window.localStorage.setItem(
        PENDING_AUTH_REDIRECT_KEY,
        JSON.stringify({
          path: safe,
          expiresAt: Date.now() + PENDING_AUTH_REDIRECT_TTL_MS,
        }),
      )
    }
  } catch {
    // Ignore storage quota or private browsing errors.
  }
  return safe
}

export function readPendingAuthRedirect(): string | undefined {
  try {
    if (typeof window === "undefined" || !window.localStorage) {
      return undefined
    }
    const rawValue = window.localStorage.getItem(PENDING_AUTH_REDIRECT_KEY)
    if (!rawValue) {
      return undefined
    }
    const parsed = JSON.parse(rawValue) as { path?: unknown; expiresAt?: unknown }
    if (
      typeof parsed.expiresAt !== "number" ||
      parsed.expiresAt < Date.now()
    ) {
      window.localStorage.removeItem(PENDING_AUTH_REDIRECT_KEY)
      return undefined
    }
    const safe = sanitizeRedirect(parsed.path)
    return safe === DEFAULT_AUTH_REDIRECT ? undefined : safe
  } catch {
    return undefined
  }
}

export function clearPendingAuthRedirect(): void {
  try {
    if (typeof window !== "undefined" && window.localStorage) {
      window.localStorage.removeItem(PENDING_AUTH_REDIRECT_KEY)
    }
  } catch {
    // Ignore storage errors.
  }
}
