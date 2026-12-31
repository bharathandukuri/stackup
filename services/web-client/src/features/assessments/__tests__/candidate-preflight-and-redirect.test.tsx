import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AxiosError, AxiosHeaders } from "axios"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest"
import { ThemeProvider } from "@/components/theme-provider"
import * as invitationsApi from "@/features/assessments/api/assessment-invitations-api"
import { AuthProvider } from "@/features/auth/context/auth-context"
import { CandidatePreflightPage } from "@/routes/attempts/preflight.$assessmentId"
import {
  clearPendingAuthRedirect,
  parseRedirectLocation,
  readPendingAuthRedirect,
  sanitizeRedirect,
  savePendingAuthRedirect,
} from "@/lib/redirect"
import { requireAuthBeforeLoad } from "@/lib/route-guards"

const mockNavigate = vi.fn()
let mockRouteParams: { assessmentId: string } = { assessmentId: "assess-1" }
let mockSearch: Record<string, string | undefined> = {}

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

vi.mock("@tanstack/react-router", async () => {
  const actual = await vi.importActual<typeof import("@tanstack/react-router")>(
    "@tanstack/react-router",
  )
  return {
    ...actual,
    useNavigate: () => mockNavigate,
    createFileRoute: () => (opts: Record<string, unknown>) => ({
      ...opts,
      useParams: () => mockRouteParams,
      useSearch: () => mockSearch,
    }),
    Link: ({
      to,
      search,
      children,
      ...rest
    }: {
      to: string
      search?: Record<string, unknown>
      children?: React.ReactNode
    }) => {
      const qs =
        search && Object.keys(search).length > 0
          ? `?${new URLSearchParams(
              Object.entries(search)
                .filter(([, v]) => v !== undefined)
                .map(([k, v]) => [k, String(v)]),
            ).toString()}`
          : ""
      return (
        <a href={`${to}${qs}`} {...rest}>
          {children}
        </a>
      )
    },
  }
})

import { Route as LoginRoute } from "@/routes/login"
import { Route as RegisterRoute } from "@/routes/register"
import { Route as VerifyEmailRoute } from "@/routes/verify-email"
import * as authApi from "@/features/auth/api/auth-api"

function makeUnauthorizedError(): AxiosError {
  return new AxiosError("Unauthorized", "ERR_BAD_REQUEST", undefined, undefined, {
    status: 401,
    statusText: "Unauthorized",
    headers: new AxiosHeaders(),
    config: { headers: new AxiosHeaders() },
    data: {
      status: 401,
      error: "Unauthorized",
      code: "AUTHENTICATION_REQUIRED",
      message: "Authentication required",
      path: "/auth/refresh",
      timestamp: "2026-12-30T00:00:00Z",
    },
  })
}

function renderWithProviders(ui: React.ReactElement) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return {
    client,
    ...render(
      <QueryClientProvider client={client}>
        <AuthProvider>
          <ThemeProvider defaultTheme="light" storageKey="test-theme">
            {ui}
          </ThemeProvider>
        </AuthProvider>
      </QueryClientProvider>,
    ),
  }
}

beforeAll(() => {
  if (!window.matchMedia) {
    Object.defineProperty(window, "matchMedia", {
      writable: true,
      value: vi.fn().mockImplementation((query: string) => ({
        matches: false,
        media: query,
        onchange: null,
        addListener: vi.fn(),
        removeListener: vi.fn(),
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
        dispatchEvent: vi.fn(),
      })),
    })
  }
})

afterEach(() => {
  cleanup()
  clearPendingAuthRedirect()
  mockNavigate.mockReset()
  mockRouteParams = { assessmentId: "assess-1" }
  mockSearch = {}
  vi.restoreAllMocks()
})

describe("Redirect safety, preflight page, and auth return flow", () => {
  it("allows internal redirect paths and blocks external or auth-loop URLs", () => {
    expect(sanitizeRedirect("/attempts/preflight/assess-1")).toBe(
      "/attempts/preflight/assess-1",
    )
    expect(sanitizeRedirect("https://evil.example.com/phish")).toBe("/")
    expect(sanitizeRedirect("//evil.example.com/attempts/preflight/1")).toBe("/")
    expect(sanitizeRedirect("/\\evil.example.com")).toBe("/")
    expect(sanitizeRedirect("javascript:alert(1)")).toBe("/")
    expect(sanitizeRedirect("/login?foo=1")).toBe("/")

    expect(savePendingAuthRedirect("https://evil.example.com")).toBeUndefined()
    expect(readPendingAuthRedirect()).toBeUndefined()

    expect(savePendingAuthRedirect("/attempts/preflight/assess-9")).toBe(
      "/attempts/preflight/assess-9",
    )
    expect(readPendingAuthRedirect()).toBe("/attempts/preflight/assess-9")

    expect(
      parseRedirectLocation("/attempts/preflight/assess-9?ref=mail#top"),
    ).toEqual({
      pathname: "/attempts/preflight/assess-9",
      search: { ref: "mail" },
      hash: "top",
    })
  })

  it("redirects logged-out visitors from preflight to /login?redirect=... and preserves redirect into login", async () => {
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    vi.spyOn(authApi, "refreshApi").mockRejectedValue(makeUnauthorizedError())

    await expect(
      requireAuthBeforeLoad(client, {
        pathname: "/attempts/preflight/assess-42",
        searchStr: "",
        hash: "",
      }),
    ).rejects.toMatchObject({
      options: expect.objectContaining({
        to: "/login",
        search: { redirect: "/attempts/preflight/assess-42" },
      }),
    })

    // Login submits and returns straight to /attempts/preflight/assess-42
    mockSearch = { redirect: "/attempts/preflight/assess-42" }
    vi.spyOn(authApi, "getCaptchaConfigApi").mockResolvedValue({
      enabled: false,
      provider: "turnstile",
      siteKey: "",
    })
    vi.spyOn(authApi, "loginApi").mockResolvedValue({
      tokenType: "Bearer",
      expiresIn: 900,
      accessToken: "jwt-1",
      user: {
        id: "u1",
        email: "cand@example.com",
        fullName: "Cand",
        role: "CANDIDATE",
        emailVerified: true,
        enabled: true,
        mustChangePassword: false,
        createdAt: "2026-12-30T00:00:00Z",
      },
    })
    const LoginComp = (LoginRoute as unknown as { component: React.ComponentType }).component
    renderWithProviders(<LoginComp />)

    // Create account link carries ?redirect=...
    expect(
      screen.getByRole("link", { name: /Create an account/i }).getAttribute("href"),
    ).toBe("/register?redirect=%2Fattempts%2Fpreflight%2Fassess-42")

    fireEvent.change(screen.getByLabelText(/^Email$/i), {
      target: { value: "cand@example.com" },
    })
    fireEvent.change(screen.getByLabelText(/^Password$/i), {
      target: { value: "StrongPass123!" },
    })
    fireEvent.click(screen.getByRole("button", { name: /^Login$/i }))

    await waitFor(() => {
      expect(mockNavigate).toHaveBeenCalledWith(
        expect.objectContaining({
          to: "/attempts/preflight/assess-42",
          replace: true,
        }),
      )
    })
  })

  it("preserves internal redirect through signup and email verification (including cross-tab verification) back to preflight", async () => {
    vi.spyOn(authApi, "refreshApi").mockRejectedValue(makeUnauthorizedError())
    vi.spyOn(authApi, "getCaptchaConfigApi").mockResolvedValue({
      enabled: false,
      provider: "turnstile",
      siteKey: "",
    })

    // Step 1: New user registers from /register?redirect=/attempts/preflight/assess-77
    mockSearch = { redirect: "/attempts/preflight/assess-77" }
    vi.spyOn(authApi, "registerApi").mockResolvedValue({
      message: "Check inbox",
      user: {
        id: "u-new",
        email: "newuser@example.com",
        fullName: "New User",
        role: "CANDIDATE",
        emailVerified: false,
        enabled: true,
        mustChangePassword: false,
        createdAt: "2026-12-30T00:00:00Z",
      },
    })

    const RegisterComp = (RegisterRoute as unknown as { component: React.ComponentType }).component
    const { unmount } = renderWithProviders(<RegisterComp />)

    fireEvent.change(screen.getByLabelText(/Full name/i), {
      target: { value: "New User" },
    })
    fireEvent.change(screen.getByLabelText(/^Email$/i), {
      target: { value: "newuser@example.com" },
    })
    fireEvent.change(screen.getByLabelText(/^Password$/i), {
      target: { value: "StrongPass123!" },
    })
    fireEvent.change(screen.getByLabelText(/Confirm password/i), {
      target: { value: "StrongPass123!" },
    })
    fireEvent.click(screen.getByRole("button", { name: /Create Account/i }))

    await screen.findByText(/Check your inbox/i)
    expect(
      screen
        .getByText(/Continue to Login/i)
        .closest("a")
        ?.getAttribute("href"),
    ).toBe("/login?redirect=%2Fattempts%2Fpreflight%2Fassess-77")
    expect(readPendingAuthRedirect()).toBe("/attempts/preflight/assess-77")
    unmount()

    // Step 2: Verification link opens /verify-email?token=tok-123 (no ?redirect in email URL)
    mockSearch = { token: "tok-123" }
    vi.spyOn(authApi, "verifyEmailApi").mockResolvedValue(undefined)
    const VerifyComp = (VerifyEmailRoute as unknown as { component: React.ComponentType }).component
    const verifyView = renderWithProviders(<VerifyComp />)

    await screen.findByText(/Email verified/i)
    expect(
      screen
        .getByText(/Continue to Login/i)
        .closest("a")
        ?.getAttribute("href"),
    ).toBe("/login?redirect=%2Fattempts%2Fpreflight%2Fassess-77")
    verifyView.unmount()

    // Step 3: Even if arriving at /login without ?redirect query, stored internal redirect is used and cleared
    mockSearch = {}
    vi.spyOn(authApi, "loginApi").mockResolvedValue({
      tokenType: "Bearer",
      expiresIn: 900,
      accessToken: "jwt-2",
      user: {
        id: "u-new",
        email: "newuser@example.com",
        fullName: "New User",
        role: "CANDIDATE",
        emailVerified: true,
        enabled: true,
        mustChangePassword: false,
        createdAt: "2026-12-30T00:00:00Z",
      },
    })
    const LoginComp = (LoginRoute as unknown as { component: React.ComponentType }).component
    renderWithProviders(<LoginComp />)

    fireEvent.change(screen.getByLabelText(/^Email$/i), {
      target: { value: "newuser@example.com" },
    })
    fireEvent.change(screen.getByLabelText(/^Password$/i), {
      target: { value: "StrongPass123!" },
    })
    fireEvent.click(screen.getByRole("button", { name: /^Login$/i }))

    await waitFor(() => {
      expect(mockNavigate).toHaveBeenCalledWith(
        expect.objectContaining({
          to: "/attempts/preflight/assess-77",
          replace: true,
        }),
      )
    })
    expect(readPendingAuthRedirect()).toBeUndefined()
  })

  it("renders preflight details with scoring rules and Start button when canStart is true", async () => {
    vi.spyOn(authApi, "refreshApi").mockRejectedValue(makeUnauthorizedError())
    vi.spyOn(invitationsApi, "getAttemptPreflightApi").mockResolvedValue({
      assessmentId: "assess-1",
      title: "Algorithms Screening",
      description: "Core problem solving",
      instructionsMarkdown: "Read **every** prompt carefully.",
      durationMinutes: 45,
      startsAt: "2026-12-31T08:00:00Z",
      endsAt: "2026-12-31T18:00:00Z",
      windowState: "LIVE",
      questionCount: 12,
      totalMarks: 30,
      attemptId: null,
      attemptStatus: null,
      canStart: true,
      canResume: false,
    })

    renderWithProviders(<CandidatePreflightPage />)

    expect(await screen.findByText("Algorithms Screening")).toBeTruthy()
    expect(screen.getByText("45 minutes")).toBeTruthy()
    expect(screen.getByText("12")).toBeTruthy()
    expect(screen.getByText("30")).toBeTruthy()
    expect(screen.getByText(/prompt carefully\./i)).toBeTruthy()
    expect(screen.getByRole("button", { name: /Start Assessment/i })).toBeTruthy()
  })

  it("renders access denied when candidate is not invited to preflight", async () => {
    vi.spyOn(authApi, "refreshApi").mockRejectedValue(makeUnauthorizedError())
    vi.spyOn(invitationsApi, "getAttemptPreflightApi").mockRejectedValue(
      new AxiosError("Forbidden", "ERR_BAD_REQUEST", undefined, undefined, {
        status: 403,
        statusText: "Forbidden",
        headers: new AxiosHeaders(),
        config: { headers: new AxiosHeaders() },
        data: {
          status: 403,
          error: "Forbidden",
          code: "ACCESS_DENIED",
          message: "You do not have an active invitation for this assessment",
          path: "/attempts/assessments/assess-1/preflight",
          timestamp: "2026-12-30T00:00:00Z",
        },
      }),
    )

    renderWithProviders(<CandidatePreflightPage />)

    expect(await screen.findByText("Access denied")).toBeTruthy()
    expect(
      screen.getByText(/You do not have an active invitation/i),
    ).toBeTruthy()
    expect(screen.queryByRole("button", { name: /Start/i })).toBeNull()
  })
})
