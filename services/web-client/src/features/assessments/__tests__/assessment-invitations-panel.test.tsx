import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AxiosError, AxiosHeaders } from "axios"
import {
  act,
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react"
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest"
import { ThemeProvider } from "@/components/theme-provider"
import * as invitationsApi from "@/features/assessments/api/assessment-invitations-api"
import { AssessmentInvitationsPanel } from "@/features/assessments/components/assessment-invitations-panel"
import type {
  AssessmentInvitationItem,
  AssessmentInvitationPage,
} from "@/features/assessments/types/invitation"
import { API_ERROR_CODES } from "@/lib/api-error"

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

function makePage(
  overrides: Partial<AssessmentInvitationPage> = {},
): AssessmentInvitationPage {
  return {
    items: [],
    page: 0,
    size: 20,
    totalElements: 0,
    totalPages: 0,
    hasNext: false,
    hasPrevious: false,
    activeCount: 0,
    revokedCount: 0,
    pendingCount: 0,
    sentCount: 0,
    failedCount: 0,
    notSentCount: 0,
    ...overrides,
  }
}

function makeItem(
  overrides: Partial<AssessmentInvitationItem> = {},
): AssessmentInvitationItem {
  return {
    id: "inv-1",
    assessmentId: "assess-1",
    email: "alice@example.com",
    userId: "user-1",
    userFullName: "Alice Smith",
    userEmailVerified: true,
    deliveryStatus: "SENT",
    lastDeliveryError: null,
    invitedAt: "2026-12-30T10:00:00Z",
    lastSentAt: "2026-12-30T10:01:00Z",
    revokedAt: null,
    revoked: false,
    canRevoke: true,
    attemptStatus: null,
    ...overrides,
  }
}

function renderWithClient(ui: React.ReactElement, client?: QueryClient) {
  const queryClient =
    client ??
    new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
  return render(
    <QueryClientProvider client={queryClient}>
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
  vi.useRealTimers()
  vi.restoreAllMocks()
})

describe("AssessmentInvitationsPanel", () => {
  it("invites pasted emails, deduplicates, shows rejected summary, and renders counts", async () => {
    const listSpy = vi
      .spyOn(invitationsApi, "listAssessmentInvitationsApi")
      .mockResolvedValueOnce(makePage())
      .mockResolvedValue(
        makePage({
          items: [
            makeItem({
              id: "inv-pending",
              email: "alice@example.com",
              deliveryStatus: "PENDING",
              lastSentAt: null,
            }),
            makeItem({
              id: "inv-sent",
              email: "bob@example.com",
              deliveryStatus: "SENT",
            }),
            makeItem({
              id: "inv-failed",
              email: "carol@example.com",
              deliveryStatus: "FAILED",
              lastDeliveryError: "SMTP 550",
              lastSentAt: null,
            }),
            makeItem({
              id: "inv-notsent",
              email: "dave@example.com",
              deliveryStatus: "NOT_SENT",
              lastDeliveryError: "Assessment unpublished before send",
              lastSentAt: null,
            }),
          ],
          totalElements: 4,
          totalPages: 1,
          activeCount: 4,
          revokedCount: 1,
          pendingCount: 1,
          sentCount: 1,
          failedCount: 1,
          notSentCount: 1,
        }),
      )

    const inviteSpy = vi
      .spyOn(invitationsApi, "inviteCandidatesApi")
      .mockResolvedValue({
        invitedCount: 2,
        reactivatedCount: 0,
        alreadyInvitedCount: 0,
        rejectedCount: 1,
        invitations: [],
        rejected: [
          {
            email: "admin@example.com",
            reason: "Administrator accounts cannot be invited",
          },
        ],
      })

    renderWithClient(
      <AssessmentInvitationsPanel
        assessmentId="assess-1"
        assessmentStatus="PUBLISHED"
      />,
    )

    await screen.findByText(/No candidates invited yet/i)

    fireEvent.click(screen.getByRole("button", { name: /Invite candidates/i }))
    const textarea = await screen.findByLabelText("Candidate emails")

    // Invalid email blocks submit inline
    fireEvent.change(textarea, { target: { value: "not-an-email" } })
    fireEvent.click(screen.getByRole("button", { name: /Send invitations/i }))
    expect(await screen.findByText(/Invalid email address: not-an-email/i)).toBeTruthy()
    expect(inviteSpy).not.toHaveBeenCalled()

    // Valid pasted emails with duplicates & delimiters
    fireEvent.change(textarea, {
      target: {
        value:
          "Alice@Example.com, bob@example.com\nalice@example.com; admin@example.com",
      },
    })
    expect(screen.getByText(/3 valid unique emails/i)).toBeTruthy()
    expect(screen.getByText(/1 duplicate removed/i)).toBeTruthy()

    fireEvent.click(screen.getByRole("button", { name: /Send invitations/i }))

    await waitFor(() => {
      expect(inviteSpy).toHaveBeenCalledWith("assess-1", {
        emails: [
          "alice@example.com",
          "bob@example.com",
          "admin@example.com",
        ],
      })
    })

    expect(await screen.findByText(/Batch invitation summary/i)).toBeTruthy()
    expect(screen.getByText(/admin@example.com/i)).toBeTruthy()
    expect(
      screen.getByText(/Administrator accounts cannot be invited/i),
    ).toBeTruthy()

    await screen.findByText("Active: 4")
    expect(listSpy.mock.calls.length).toBeGreaterThanOrEqual(2)
    expect(screen.getByText("Revoked: 1")).toBeTruthy()
    expect(screen.getByText("Pending: 1")).toBeTruthy()
    expect(screen.getByText("Sent: 1")).toBeTruthy()
    expect(screen.getByText("Failed: 1")).toBeTruthy()
    expect(screen.getByText("Not sent: 1")).toBeTruthy()
    expect(screen.getByText("SMTP 550")).toBeTruthy()
  })

  it("supports search, filters, pagination, single resend, resend all unsent confirmation, and revoke errors", async () => {
    const listSpy = vi
      .spyOn(invitationsApi, "listAssessmentInvitationsApi")
      .mockResolvedValue(
        makePage({
          items: [
            makeItem({
              id: "inv-unsent",
              email: "unsent@example.com",
              deliveryStatus: "NOT_SENT",
              lastDeliveryError: "Assessment unpublished before send",
              lastSentAt: null,
            }),
          ],
          page: 0,
          size: 20,
          totalElements: 25,
          totalPages: 2,
          hasNext: true,
          hasPrevious: false,
          activeCount: 25,
          revokedCount: 0,
          pendingCount: 0,
          sentCount: 23,
          failedCount: 1,
          notSentCount: 1,
        }),
      )

    const resendSingleSpy = vi
      .spyOn(invitationsApi, "resendInvitationApi")
      .mockResolvedValue(makeItem({ id: "inv-unsent", deliveryStatus: "PENDING" }))

    const resendUnsentSpy = vi
      .spyOn(invitationsApi, "resendAllUnsentInvitationsApi")
      .mockResolvedValue({ queuedCount: 2, alreadyPendingCount: 0 })

    const revokeSpy = vi
      .spyOn(invitationsApi, "revokeInvitationApi")
      .mockRejectedValue(
        new AxiosError("Conflict", "ERR_BAD_REQUEST", undefined, undefined, {
          status: 409,
          statusText: "Conflict",
          headers: new AxiosHeaders(),
          config: { headers: new AxiosHeaders() },
          data: {
            status: 409,
            error: "Conflict",
            code: API_ERROR_CODES.INVITATION_IN_USE,
            message: "Cannot revoke invitation after candidate has started an attempt",
            path: "/assessments/assess-1/invitations/inv-unsent",
            timestamp: "2026-12-30T10:00:00Z",
          },
        }),
      )

    renderWithClient(
      <AssessmentInvitationsPanel
        assessmentId="assess-1"
        assessmentStatus="PUBLISHED"
      />,
    )

    await screen.findByText("unsent@example.com")

    // Single resend
    fireEvent.click(
      screen.getByRole("button", {
        name: "Resend invitation to unsent@example.com",
      }),
    )
    await waitFor(() => {
      expect(resendSingleSpy).toHaveBeenCalledWith("assess-1", "inv-unsent")
    })

    // Resend all unsent with confirmation dialog
    fireEvent.click(
      screen.getByRole("button", { name: /Resend all unsent \(2\)/i }),
    )
    expect(
      await screen.findByText(/Resend all unsent invitations\?/i),
    ).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /Confirm resend/i }))
    await waitFor(() => {
      expect(resendUnsentSpy).toHaveBeenCalledWith("assess-1")
    })

    // Revoke surfaces 409 INVITATION_IN_USE cleanly inside dialog
    fireEvent.click(
      screen.getByRole("button", {
        name: "Revoke invitation for unsent@example.com",
      }),
    )
    expect(
      await screen.findByText(/Revoke candidate invitation\?/i),
    ).toBeTruthy()
    fireEvent.click(
      screen.getByRole("button", { name: /^Revoke invitation$/i }),
    )
    expect(
      await screen.findAllByText(
        /Cannot revoke invitation after candidate has started an attempt/i,
      ),
    ).toBeTruthy()
    expect(revokeSpy).toHaveBeenCalledWith("assess-1", "inv-unsent")
    fireEvent.click(screen.getByRole("button", { name: /^Cancel$/i }))

    // Search + pagination
    fireEvent.click(screen.getByRole("button", { name: /^Next$/i }))
    await waitFor(() => {
      expect(listSpy).toHaveBeenCalledWith(
        "assess-1",
        expect.objectContaining({ page: 1 }),
      )
    })

    fireEvent.change(screen.getByLabelText("Search invitations"), {
      target: { value: "alice" },
    })
    await waitFor(() => {
      expect(listSpy).toHaveBeenCalledWith(
        "assess-1",
        expect.objectContaining({ page: 0, search: "alice" }),
      )
    })
  })

  it("polls while pendingCount > 0 and stops polling once pendingCount reaches 0", async () => {
    vi.useFakeTimers()

    let callNum = 0
    const listSpy = vi
      .spyOn(invitationsApi, "listAssessmentInvitationsApi")
      .mockImplementation(async () => {
        callNum += 1
        if (callNum === 1) {
          return makePage({
            items: [
              makeItem({
                id: "inv-p",
                email: "pending@example.com",
                deliveryStatus: "PENDING",
                lastSentAt: null,
              }),
            ],
            totalElements: 1,
            totalPages: 1,
            activeCount: 1,
            pendingCount: 1,
          })
        }
        return makePage({
          items: [
            makeItem({
              id: "inv-p",
              email: "pending@example.com",
              deliveryStatus: "SENT",
            }),
          ],
          totalElements: 1,
          totalPages: 1,
          activeCount: 1,
          pendingCount: 0,
          sentCount: 1,
        })
      })

    renderWithClient(
      <AssessmentInvitationsPanel
        assessmentId="assess-1"
        assessmentStatus="PUBLISHED"
        pollIntervalMs={500}
      />,
    )

    // Flush initial fetch
    await act(async () => {
      await vi.advanceTimersByTimeAsync(20)
    })
    expect(listSpy).toHaveBeenCalledTimes(1)
    expect(screen.getByText(/Refreshing pending \(1\)/i)).toBeTruthy()

    // Advance one poll interval -> fetches second page with pendingCount = 0
    await act(async () => {
      await vi.advanceTimersByTimeAsync(520)
    })
    expect(listSpy).toHaveBeenCalledTimes(2)
    expect(screen.queryByText(/Refreshing pending/i)).toBeNull()

    // Advancing far past multiple intervals must trigger zero extra fetches
    await act(async () => {
      await vi.advanceTimersByTimeAsync(5000)
    })
    expect(listSpy).toHaveBeenCalledTimes(2)
  })

  it("renders read-only audit mode with no invite, resend, or revoke controls when archived", async () => {
    vi.spyOn(invitationsApi, "listAssessmentInvitationsApi").mockResolvedValue(
      makePage({
        items: [makeItem({ email: "archived-cand@example.com" })],
        totalElements: 1,
        totalPages: 1,
        activeCount: 1,
        sentCount: 1,
      }),
    )

    renderWithClient(
      <AssessmentInvitationsPanel
        assessmentId="assess-arch"
        assessmentStatus="ARCHIVED"
      />,
    )

    await screen.findByText("archived-cand@example.com")
    expect(screen.getByText("Read-only")).toBeTruthy()
    expect(
      screen.queryByRole("button", { name: /Invite candidates/i }),
    ).toBeNull()
    expect(
      screen.queryByRole("button", { name: /Resend all unsent/i }),
    ).toBeNull()
    expect(screen.queryByRole("button", { name: /Resend/i })).toBeNull()
    expect(screen.queryByRole("button", { name: /Revoke/i })).toBeNull()
  })
})
