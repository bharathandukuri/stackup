import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AxiosError, AxiosHeaders } from "axios"
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest"
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react"
import { ThemeProvider } from "@/components/theme-provider"
import * as assessmentsApi from "@/features/assessments/api/assessments-api"
import { AssessmentReadonlyView } from "@/features/assessments/components/assessment-readonly-view"
import {
  useAssessmentQuery,
  useAssessmentsQuery,
  usePublishAssessmentMutation,
} from "@/features/assessments/hooks/use-assessments-queries"
import type { AssessmentDetail } from "@/features/assessments/types/assessment"
import { API_ERROR_CODES } from "@/lib/api-error"

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const PUBLISHED_SAMPLE: AssessmentDetail = {
  id: "assess-pub-1",
  title: "Algorithms Final",
  description: "Covers sorting and dynamic programming.",
  instructionsMarkdown: "No external **calculators** allowed.",
  status: "PUBLISHED",
  windowState: "UPCOMING",
  durationMinutes: 90,
  startsAt: "2026-07-01T04:00:00Z",
  endsAt: "2026-07-01T08:00:00Z",
  publishedAt: "2026-06-30T10:00:00Z",
  archivedAt: null,
  lockVersion: 5,
  hasUnpublishedQuestions: false,
  activeInvitationCount: 4,
  resultReleasePolicy: "AFTER_WINDOW_ENDS",
  resultsReleaseAt: null,
  resultsReleasedAt: null,
  totalMarks: 7,
  questions: [
    {
      id: "snap-1",
      sourceMcqId: "mcq-1",
      questionOrder: 0,
      marks: 4,
      negativeMarks: 1,
      promptMarkdown: "What is the time complexity of **merge sort**?",
      explanationMarkdown: "Merge sort divides in $\\log n$ levels.",
      difficulty: "MEDIUM",
      selectionMode: "SINGLE",
      sourceMcqStatus: "PUBLISHED",
      unpublishedWarning: false,
      options: [
        {
          id: "opt-1",
          optionOrder: 0,
          labelMarkdown: "$O(n \\log n)$",
          correct: true,
        },
        {
          id: "opt-2",
          optionOrder: 1,
          labelMarkdown: "$O(n^2)$",
          correct: false,
        },
      ],
    },
    {
      id: "snap-2",
      sourceMcqId: "mcq-2",
      questionOrder: 1,
      marks: 3,
      negativeMarks: 0,
      promptMarkdown: "Select greedy algorithms.",
      explanationMarkdown: "Dijkstra and Kruskal are greedy.",
      difficulty: "EASY",
      selectionMode: "MULTI",
      sourceMcqStatus: "PUBLISHED",
      unpublishedWarning: false,
      options: [
        {
          id: "opt-3",
          optionOrder: 0,
          labelMarkdown: "Kruskal's MST",
          correct: true,
        },
      ],
    },
  ],
  createdBy: null,
  createdAt: "2026-06-29T00:00:00Z",
  updatedAt: "2026-06-30T10:00:00Z",
}

function makeConflictError(code: string, message: string): AxiosError {
  return new AxiosError("Conflict", "ERR_BAD_REQUEST", undefined, undefined, {
    status: 409,
    statusText: "Conflict",
    headers: new AxiosHeaders(),
    config: { headers: new AxiosHeaders() },
    data: {
      status: 409,
      error: "Conflict",
      code,
      message,
      path: "/assessments/assess-pub-1",
      timestamp: "2026-06-30T10:05:00Z",
    },
  })
}

function renderWithProviders(ui: React.ReactElement, client: QueryClient) {
  return render(
    <QueryClientProvider client={client}>
      <ThemeProvider defaultTheme="light" storageKey="test-theme">
        {ui}
      </ThemeProvider>
    </QueryClientProvider>,
  )
}

function LiveLifecycleHarness() {
  const listQuery = useAssessmentsQuery({ page: 0, size: 10 })
  const detailQuery = useAssessmentQuery("assess-pub-1")
  const publishMutation = usePublishAssessmentMutation()
  const assessment = detailQuery.data

  return (
    <div>
      <div data-testid="list-status">
        {listQuery.data?.items[0]
          ? `${listQuery.data.items[0].status}:v${listQuery.data.items[0].lockVersion}`
          : "empty"}
      </div>
      {assessment?.status === "DRAFT" ? (
        <div data-testid="draft-screen">
          <span>
            DRAFT-SCREEN:{assessment.status}:v{assessment.lockVersion}
          </span>
          <button
            type="button"
            onClick={() =>
              void publishMutation.mutateAsync({
                assessmentId: assessment.id,
                input: { lockVersion: assessment.lockVersion },
              })
            }
          >
            Trigger Publish
          </button>
        </div>
      ) : assessment ? (
        <AssessmentReadonlyView assessment={assessment} />
      ) : null}
    </div>
  )
}

beforeAll(() => {
  if (!window.matchMedia) {
    Object.defineProperty(window, "matchMedia", {
      writable: true,
      value: vi.fn().mockImplementation(() => ({
        matches: false,
        media: "",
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
  vi.restoreAllMocks()
})

describe("AssessmentReadonlyView & Lifecycle Refresh", () => {
  it("renders 3 tabs, collapsed-by-default snapshot rows with Expand all / Collapse all, and no editable fields", () => {
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })

    renderWithProviders(
      <AssessmentReadonlyView assessment={PUBLISHED_SAMPLE} onBack={vi.fn()} />,
      client,
    )

    expect(screen.getByText("Algorithms Final")).toBeTruthy()
    expect(screen.getByText("PUBLISHED")).toBeTruthy()
    expect(screen.getByText("UPCOMING")).toBeTruthy()
    expect(screen.getByText("v5")).toBeTruthy()
    expect(screen.getByText(/Snapshot locked/i)).toBeTruthy()
    expect(screen.getByText(/90 min/i)).toBeTruthy()
    expect(screen.getByText(/7 total marks/i)).toBeTruthy()
    expect(screen.getByText("Covers sorting and dynamic programming.")).toBeTruthy()
    expect(screen.getByText(/calculators/i)).toBeTruthy()
    expect(screen.getByText(/After Assessment Closes/i)).toBeTruthy()

    // Three tabs with concise count badges
    expect(
      screen.getByRole("tab", { name: /Overview & Questions/i }),
    ).toBeTruthy()
    const invitationsTab = screen.getByRole("tab", { name: /Invitations/i })
    expect(invitationsTab).toBeTruthy()
    expect(invitationsTab.textContent).toContain("4")
    expect(
      screen.getByRole("tab", { name: /Attempts & Results/i }),
    ).toBeTruthy()

    // Snapshot rows start collapsed: metadata & summary visible, options/explanations hidden
    expect(screen.getByText("+4 marks")).toBeTruthy()
    expect(screen.getByText("-1 negative")).toBeTruthy()
    expect(screen.getByText(/What is the time complexity of/i)).toBeTruthy()
    expect(screen.queryByText(/Dijkstra and Kruskal are greedy\./i)).toBeNull()
    expect(screen.queryByLabelText("Correct option")).toBeNull()

    // Expand individual question row
    fireEvent.click(screen.getByRole("button", { name: /Q1/i }))
    expect(screen.getByText(/Merge sort divides/i)).toBeTruthy()
    expect(screen.getAllByLabelText("Correct option")).toHaveLength(1)
    expect(screen.queryByText(/Dijkstra and Kruskal are greedy\./i)).toBeNull()

    // Expand all / Collapse all toggle
    fireEvent.click(screen.getByRole("button", { name: /Expand all/i }))
    expect(screen.getByText(/Dijkstra and Kruskal are greedy\./i)).toBeTruthy()
    expect(screen.getAllByLabelText("Correct option")).toHaveLength(2)

    fireEvent.click(screen.getByRole("button", { name: /Collapse all/i }))
    expect(screen.queryByText(/Dijkstra and Kruskal are greedy\./i)).toBeNull()
    expect(screen.queryByLabelText("Correct option")).toBeNull()

    // No editable fields exist
    expect(screen.queryAllByRole("textbox")).toHaveLength(0)
    expect(screen.queryAllByRole("spinbutton")).toHaveLength(0)
    expect(screen.queryByRole("button", { name: /Save draft/i })).toBeNull()
    expect(screen.queryByRole("button", { name: /Add MCQs/i })).toBeNull()

    // Lifecycle actions available for PUBLISHED
    expect(screen.getByRole("button", { name: /^Unpublish$/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /^Archive$/i })).toBeTruthy()

    // Tab switching renders Invitations and Attempts & Results panels
    fireEvent.click(invitationsTab)
    expect(screen.getByText("Candidate Invitations")).toBeTruthy()

    fireEvent.click(
      screen.getByRole("tab", { name: /Attempts & Results/i }),
    )
    expect(screen.getByText(/Monitoring & Results/i)).toBeTruthy()
  })

  it("hides Unpublish and Archive actions when ARCHIVED and displays concise archived badge", () => {
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    const archived: AssessmentDetail = {
      ...PUBLISHED_SAMPLE,
      status: "ARCHIVED",
      windowState: "ENDED",
      archivedAt: "2026-07-02T00:00:00Z",
      lockVersion: 6,
    }

    renderWithProviders(
      <AssessmentReadonlyView assessment={archived} />,
      client,
    )

    expect(screen.getByText(/Archived · Read-only/i)).toBeTruthy()
    expect(screen.queryByRole("button", { name: /^Unpublish$/i })).toBeNull()
    expect(screen.queryByRole("button", { name: /^Archive$/i })).toBeNull()
  })

  it("shows 'Release results now' only on ended unreleased assessments, confirms mutation, and handles 409 conflicts", async () => {
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    const futureReveal = new Date(Date.now() + 86_400_000).toISOString()

    // 1. LIVE scheduled assessment -> button is absent
    const liveScheduled: AssessmentDetail = {
      ...PUBLISHED_SAMPLE,
      windowState: "LIVE",
      resultReleasePolicy: "SCHEDULED_AT",
      resultsReleaseAt: futureReveal,
      resultsReleasedAt: null,
    }
    const { rerender } = renderWithProviders(
      <AssessmentReadonlyView assessment={liveScheduled} onReloadLatest={vi.fn()} />,
      client,
    )
    expect(
      screen.queryByRole("button", { name: /Release results now/i }),
    ).toBeNull()

    // 2. ENDED scheduled unreleased ARCHIVED assessment -> button is visible, confirms & releases
    const endedUnreleased: AssessmentDetail = {
      ...PUBLISHED_SAMPLE,
      status: "ARCHIVED",
      windowState: "ENDED",
      archivedAt: "2026-07-02T00:00:00Z",
      resultReleasePolicy: "SCHEDULED_AT",
      resultsReleaseAt: futureReveal,
      resultsReleasedAt: null,
      lockVersion: 9,
    }
    const releasedDetail: AssessmentDetail = {
      ...endedUnreleased,
      resultsReleasedAt: new Date().toISOString(),
      lockVersion: 10,
    }

    const releaseSpy = vi
      .spyOn(assessmentsApi, "releaseResultsNowApi")
      .mockRejectedValueOnce(
        makeConflictError(
          API_ERROR_CODES.OPTIMISTIC_LOCK_CONFLICT,
          "Assessment was modified by another request.",
        ),
      )
      .mockResolvedValueOnce(releasedDetail)

    const onReloadLatest = vi.fn()
    rerender(
      <QueryClientProvider client={client}>
        <ThemeProvider defaultTheme="light" storageKey="test-theme">
          <AssessmentReadonlyView
            assessment={endedUnreleased}
            onReloadLatest={onReloadLatest}
          />
        </ThemeProvider>
      </QueryClientProvider>,
    )

    fireEvent.click(
      screen.getByRole("button", { name: /Release results now/i }),
    )
    expect(screen.getByText(/Release results now\?/i)).toBeTruthy()
    fireEvent.click(
      screen.getByRole("button", { name: /^Release results$/i }),
    )

    await waitFor(() => {
      expect(releaseSpy).toHaveBeenCalledWith("assess-pub-1", {
        lockVersion: 9,
      })
      expect(
        screen.getAllByText("Assessment was modified by another request.")
          .length,
      ).toBeGreaterThanOrEqual(1)
    })

    // Close dialog -> page banner shows conflict and Reload action
    fireEvent.click(screen.getByRole("button", { name: /^Cancel$/i }))
    expect(screen.getByText("Version conflict detected")).toBeTruthy()
    fireEvent.click(
      screen.getByRole("button", { name: /Reload latest assessment/i }),
    )
    expect(onReloadLatest).toHaveBeenCalledTimes(1)

    // Retry Release results now -> succeeds
    fireEvent.click(
      screen.getByRole("button", { name: /Release results now/i }),
    )
    fireEvent.click(
      screen.getByRole("button", { name: /^Release results$/i }),
    )
    await waitFor(() => {
      expect(releaseSpy).toHaveBeenCalledTimes(2)
    })

    // Once resultsReleasedAt is set, button disappears
    rerender(
      <QueryClientProvider client={client}>
        <ThemeProvider defaultTheme="light" storageKey="test-theme">
          <AssessmentReadonlyView assessment={releasedDetail} />
        </ThemeProvider>
      </QueryClientProvider>,
    )
    expect(
      screen.queryByRole("button", { name: /Release results now/i }),
    ).toBeNull()
  })

  it("confirms unpublish/archive with permanent archive warning, surfaces conflicts, and refreshes detail + list", async () => {
    const draftDetail: AssessmentDetail = {
      ...PUBLISHED_SAMPLE,
      status: "DRAFT",
      publishedAt: null,
      lockVersion: 4,
    }
    const publishedDetail: AssessmentDetail = {
      ...PUBLISHED_SAMPLE,
      lockVersion: 5,
    }
    const unpublishedDraft: AssessmentDetail = {
      ...PUBLISHED_SAMPLE,
      status: "DRAFT",
      publishedAt: null,
      lockVersion: 6,
    }
    const rePublished: AssessmentDetail = {
      ...PUBLISHED_SAMPLE,
      lockVersion: 7,
    }
    const archivedDetail: AssessmentDetail = {
      ...PUBLISHED_SAMPLE,
      status: "ARCHIVED",
      windowState: "ENDED",
      archivedAt: "2026-07-02T00:00:00Z",
      lockVersion: 8,
    }

    const toSummary = (d: AssessmentDetail) => ({
      id: d.id,
      title: d.title,
      status: d.status,
      windowState: d.windowState,
      durationMinutes: d.durationMinutes,
      startsAt: d.startsAt,
      endsAt: d.endsAt,
      publishedAt: d.publishedAt,
      archivedAt: d.archivedAt,
      questionCount: d.questions.length,
      totalMarks: d.totalMarks,
      lockVersion: d.lockVersion,
      createdAt: d.createdAt,
      updatedAt: d.updatedAt,
    })

    const getSpy = vi
      .spyOn(assessmentsApi, "getAssessmentApi")
      .mockResolvedValueOnce(draftDetail)
      .mockResolvedValueOnce(publishedDetail)
      .mockResolvedValueOnce(unpublishedDraft)
      .mockResolvedValueOnce(rePublished)
      .mockResolvedValueOnce(archivedDetail)

    const listSpy = vi
      .spyOn(assessmentsApi, "listAssessmentsApi")
      .mockResolvedValueOnce({
        items: [toSummary(draftDetail)],
        page: 0,
        size: 10,
        totalElements: 1,
        totalPages: 1,
        hasNext: false,
        hasPrevious: false,
      })
      .mockResolvedValueOnce({
        items: [toSummary(publishedDetail)],
        page: 0,
        size: 10,
        totalElements: 1,
        totalPages: 1,
        hasNext: false,
        hasPrevious: false,
      })
      .mockResolvedValueOnce({
        items: [toSummary(unpublishedDraft)],
        page: 0,
        size: 10,
        totalElements: 1,
        totalPages: 1,
        hasNext: false,
        hasPrevious: false,
      })
      .mockResolvedValueOnce({
        items: [toSummary(rePublished)],
        page: 0,
        size: 10,
        totalElements: 1,
        totalPages: 1,
        hasNext: false,
        hasPrevious: false,
      })
      .mockResolvedValueOnce({
        items: [toSummary(archivedDetail)],
        page: 0,
        size: 10,
        totalElements: 1,
        totalPages: 1,
        hasNext: false,
        hasPrevious: false,
      })

    vi.spyOn(assessmentsApi, "publishAssessmentApi")
      .mockResolvedValueOnce(publishedDetail)
      .mockResolvedValueOnce(rePublished)

    const unpublishSpy = vi
      .spyOn(assessmentsApi, "unpublishAssessmentApi")
      .mockRejectedValueOnce(
        makeConflictError(
          API_ERROR_CODES.ASSESSMENT_IN_USE,
          "Cannot unpublish an assessment that already has candidate attempts",
        ),
      )
      .mockResolvedValueOnce(unpublishedDraft)

    const archiveSpy = vi
      .spyOn(assessmentsApi, "archiveAssessmentApi")
      .mockResolvedValueOnce(archivedDetail)

    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })

    renderWithProviders(<LiveLifecycleHarness />, client)

    await waitFor(() => {
      expect(screen.getByText("DRAFT-SCREEN:DRAFT:v4")).toBeTruthy()
      expect(screen.getByTestId("list-status").textContent).toBe("DRAFT:v4")
    })

    // 1. Publish DRAFT v4 -> screen switches to PUBLISHED v5 & list refreshes
    fireEvent.click(screen.getByRole("button", { name: "Trigger Publish" }))
    await waitFor(() => {
      expect(screen.getByText("PUBLISHED")).toBeTruthy()
      expect(screen.getByText("v5")).toBeTruthy()
      expect(screen.getByTestId("list-status").textContent).toBe("PUBLISHED:v5")
    })

    // 2. Unpublish rejection (409 ASSESSMENT_IN_USE) -> dialog stays open with error
    fireEvent.click(screen.getByRole("button", { name: /^Unpublish$/i }))
    expect(screen.getByText("Unpublish assessment?")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Unpublish$/i }))

    await waitFor(() => {
      expect(
        screen.getAllByText(
          "Cannot unpublish an assessment that already has candidate attempts",
        ).length,
      ).toBeGreaterThanOrEqual(1)
    })

    // Retry Unpublish -> succeeds -> returns to DRAFT v6 & list refreshes
    fireEvent.click(screen.getByRole("button", { name: /^Unpublish$/i }))
    await waitFor(() => {
      expect(unpublishSpy).toHaveBeenCalledTimes(2)
      expect(screen.getByText("DRAFT-SCREEN:DRAFT:v6")).toBeTruthy()
      expect(screen.getByTestId("list-status").textContent).toBe("DRAFT:v6")
    })

    // 3. Re-publish to v7, then Archive -> confirmation states permanent, refreshes to ARCHIVED v8
    fireEvent.click(screen.getByRole("button", { name: "Trigger Publish" }))
    await waitFor(() => {
      expect(screen.getByText("v7")).toBeTruthy()
    })

    fireEvent.click(screen.getByRole("button", { name: /^Archive$/i }))
    expect(screen.getByText(/Archiving is permanent\./i)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Archive permanently$/i }))

    await waitFor(() => {
      expect(archiveSpy).toHaveBeenCalledWith("assess-pub-1", {
        lockVersion: 7,
      })
      expect(screen.getByText("ARCHIVED")).toBeTruthy()
      expect(screen.getByText("v8")).toBeTruthy()
      expect(screen.getByTestId("list-status").textContent).toBe("ARCHIVED:v8")
    })

    expect(getSpy).toHaveBeenCalled()
    expect(listSpy).toHaveBeenCalled()
  })

  it("warns before unpublishing when active invitations exist", () => {
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    const withInvites: AssessmentDetail = {
      ...PUBLISHED_SAMPLE,
      activeInvitationCount: 3,
    }

    renderWithProviders(
      <AssessmentReadonlyView assessment={withInvites} />,
      client,
    )

    fireEvent.click(screen.getByRole("button", { name: /^Unpublish$/i }))
    expect(screen.getByText("Invitations will require resend")).toBeTruthy()
    expect(
      screen.getByText(
        /remember to resend invitations after republishing\./i,
      ),
    ).toBeTruthy()
  })
})
