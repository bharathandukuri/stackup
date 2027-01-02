import type { ReactNode } from "react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest"
import { ThemeProvider } from "@/components/theme-provider"
import type { User } from "@/features/auth/types/auth"

const mockNavigate = vi.fn()
const mockUseAuth = vi.fn()
const mockUseUsersQuery = vi.fn()

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

vi.mock("@tanstack/react-router", () => ({
  createFileRoute: () => (opts: Record<string, unknown>) => ({
    ...opts,
    useRouteContext: () => ({ isForbidden: false }),
  }),
  Link: ({
    children,
    to,
    ...rest
  }: {
    children?: ReactNode
    to: string
    [key: string]: unknown
  }) => (
    <a href={to} {...rest}>
      {children}
    </a>
  ),
  Outlet: () => <div data-testid="admin-outlet" />,
  useNavigate: () => mockNavigate,
  useRouterState: ({
    select,
  }: {
    select: (state: { location: { pathname: string } }) => string
  }) => select({ location: { pathname: "/admin/users" } }),
}))

vi.mock("@/features/auth/context/auth-context", () => ({
  useAuth: () => mockUseAuth(),
}))

vi.mock("@/features/users/hooks/use-users-queries", () => ({
  useUsersQuery: (...args: unknown[]) => mockUseUsersQuery(...args),
}))

import { AdminShell } from "@/routes/admin"
import { Route as ChangePasswordRoute } from "@/routes/change-password"
import { DashboardPage } from "@/routes/index"

function makeUser(role: User["role"]): User {
  return {
    id: `user-${role.toLowerCase()}`,
    email: `${role.toLowerCase()}@example.com`,
    fullName: `${role} User`,
    role,
    enabled: true,
    emailVerified: true,
    mustChangePassword: false,
    createdAt: "2026-12-01T10:00:00Z",
  }
}

function renderWithProviders(ui: ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <ThemeProvider defaultTheme="light" storageKey="test-theme">
        {ui}
      </ThemeProvider>
    </QueryClientProvider>,
  )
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
  vi.clearAllMocks()
})

describe("Dashboard cleanup & hidden Change Password triggers", () => {
  it("shows only active candidate cards without sample demos, planned cards, or Change Password", () => {
    const user = makeUser("CANDIDATE")
    mockUseAuth.mockReturnValue({
      user,
      isLoggingOut: false,
      logout: vi.fn(),
      hasRole: (role: User["role"]) => role === user.role,
    })
    mockUseUsersQuery.mockReturnValue({ data: undefined, isPending: false })

    renderWithProviders(<DashboardPage />)

    expect(screen.getByText("Assigned Assessments")).toBeTruthy()
    expect(screen.getByText("Account summary")).toBeTruthy()

    expect(screen.queryByText(/Image Input Sample/i)).toBeNull()
    expect(screen.queryByText(/Markdown & Math Editor Sample/i)).toBeNull()
    expect(screen.queryByText("Practice Challenges")).toBeNull()
    expect(screen.queryByText("Completed Results")).toBeNull()
    expect(screen.queryByText("Planned")).toBeNull()
    expect(screen.queryByText(/Change Password/i)).toBeNull()

    // Also verify dropdown menu does not contain Change Password
    fireEvent.click(screen.getByRole("button", { name: /CANDIDATE User/i }))
    expect(screen.queryByText(/Change Password/i)).toBeNull()
  })

  it("removes Planned cards for CREATOR and keeps Account summary", () => {
    const user = makeUser("CREATOR")
    mockUseAuth.mockReturnValue({
      user,
      isLoggingOut: false,
      logout: vi.fn(),
      hasRole: (role: User["role"]) => role === user.role,
    })
    mockUseUsersQuery.mockReturnValue({ data: undefined, isPending: false })

    renderWithProviders(<DashboardPage />)

    expect(screen.getByText("Account summary")).toBeTruthy()
    expect(screen.queryByText("Question Bank")).toBeNull()
    expect(screen.queryByText("Assessments & Reviews")).toBeNull()
    expect(screen.queryByText("Planned")).toBeNull()
    expect(screen.queryByText(/Change Password/i)).toBeNull()
  })

  it("shows live links to Users, MCQs, and Assessments for ADMIN without Planned cards or Change Password", () => {
    const user = makeUser("ADMIN")
    mockUseAuth.mockReturnValue({
      user,
      isLoggingOut: false,
      logout: vi.fn(),
      hasRole: (role: User["role"]) => role === user.role,
    })
    mockUseUsersQuery.mockReturnValue({
      data: {
        stats: {
          total: 10,
          verified: 8,
          disabled: 1,
          active: 9,
          pending: 2,
          admins: 1,
          creators: 1,
        },
      },
      isPending: false,
    })

    renderWithProviders(<DashboardPage />)

    expect(screen.getByRole("button", { name: /Open Users/i }).getAttribute("href")).toBe("/admin/users")
    expect(screen.getByRole("button", { name: /Open MCQ Bank/i }).getAttribute("href")).toBe("/admin/mcqs")
    expect(screen.getByRole("button", { name: /Open Assessments/i }).getAttribute("href")).toBe("/admin/assessments")
    expect(screen.queryByText("Planned")).toBeNull()
    expect(screen.queryByText(/Change Password/i)).toBeNull()
  })

  it("omits Change Password from AdminShell dropdown while preserving /change-password route", () => {
    const user = makeUser("ADMIN")
    mockUseAuth.mockReturnValue({
      user,
      isLoggingOut: false,
      logout: vi.fn(),
      hasRole: (role: User["role"]) => role === user.role,
    })

    renderWithProviders(<AdminShell />)

    fireEvent.click(screen.getByRole("button", { name: /admin@example\.com/i }))
    expect(screen.queryByText(/Change Password/i)).toBeNull()
    expect((ChangePasswordRoute as unknown as { component?: unknown }).component).toBeDefined()
  })
})
