import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import {
  RouterProvider,
  createMemoryHistory,
  createRouter,
} from "@tanstack/react-router"
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react"
import { afterEach, describe, expect, it, vi } from "vitest"
import type { User } from "@/features/auth/types/auth"
import { routeTree } from "@/routeTree.gen"

const mockResumeAttemptApi = vi.fn()
const mockSubmitAttemptApi = vi.fn()
const mockGetAttemptStatusApi = vi.fn()
const mockGetAttemptReviewApi = vi.fn()

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

vi.mock("@/features/auth/hooks/use-auth-queries", async (importOriginal) => {
  const actual =
    await importOriginal<
      typeof import("@/features/auth/hooks/use-auth-queries")
    >()
  const user: User = {
    id: "cand-1",
    email: "candidate@example.com",
    fullName: "Candidate User",
    role: "CANDIDATE",
    enabled: true,
    emailVerified: true,
    mustChangePassword: false,
    createdAt: "2026-12-01T10:00:00Z",
  }
  return {
    ...actual,
    ensureSessionUser: vi.fn().mockResolvedValue(user),
  }
})

vi.mock("@/features/attempts/api/attempts-api", () => ({
  listCandidateAssessmentsApi: vi.fn(),
  startAttemptApi: vi.fn(),
  resumeAttemptApi: (...args: unknown[]) => mockResumeAttemptApi(...args),
  saveAnswerApi: vi.fn(),
  submitAttemptApi: (...args: unknown[]) => mockSubmitAttemptApi(...args),
  getAttemptStatusApi: (...args: unknown[]) => mockGetAttemptStatusApi(...args),
  getAttemptReviewApi: (...args: unknown[]) => mockGetAttemptReviewApi(...args),
}))

function renderAtPath(initialEntry: string) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  const router = createRouter({
    routeTree,
    history: createMemoryHistory({ initialEntries: [initialEntry] }),
    context: { queryClient },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
}

describe("Attempt workspace to review route resolution", () => {
  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
  })

  it("renders AttemptReviewPage directly at /attempts/$attemptId/review instead of swallowing it in $attemptId", async () => {
    mockGetAttemptStatusApi.mockResolvedValue({
      attemptId: "att-1",
      assessmentId: "assmt-1",
      title: "Architecture Exam",
      status: "SUBMITTED",
      startedAt: "2026-12-01T10:00:00Z",
      deadlineAt: "2026-12-01T10:30:00Z",
      submittedAt: "2026-12-01T10:15:00Z",
      finalizedAt: "2026-12-01T10:15:00Z",
      resultReleaseAt: "2026-12-01T11:00:00Z",
      resultsReleased: false,
      serverTime: "2026-12-01T10:20:00Z",
    })

    renderAtPath("/attempts/att-1/review")

    expect(
      await screen.findByText(/Results pending/i),
    ).toBeTruthy()
    expect(
      screen.getByText(/Results will be released after the assessment closes/i),
    ).toBeTruthy()
    expect(mockResumeAttemptApi).not.toHaveBeenCalled()
  })

  it("transitions from /attempts/$attemptId to /attempts/$attemptId/review when Confirm Submit succeeds", async () => {
    const now = Date.now()
    mockResumeAttemptApi.mockResolvedValue({
      attemptId: "att-1",
      assessmentId: "assmt-1",
      title: "Architecture Exam",
      description: null,
      instructionsMarkdown: null,
      status: "IN_PROGRESS",
      durationMinutes: 30,
      startsAt: new Date(now - 60_000).toISOString(),
      endsAt: new Date(now + 60 * 60_000).toISOString(),
      startedAt: new Date(now - 60_000).toISOString(),
      deadlineAt: new Date(now + 20 * 60_000).toISOString(),
      serverTime: new Date(now).toISOString(),
      sessionId: "sess-1",
      sessionEpoch: 1,
      answers: [],
      paper: {
        assessmentId: "assmt-1",
        publishedAt: new Date(now - 120_000).toISOString(),
        questions: [
          {
            questionSnapshotId: "q-1",
            questionOrder: 0,
            questionType: "MCQ",
            marks: 4,
            negativeMarks: 0,
            promptMarkdown: "First routed question",
            difficulty: "EASY",
            selectionMode: "SINGLE",
            options: [
              {
                optionSnapshotId: "opt-1",
                optionOrder: 0,
                labelMarkdown: "Yes",
              },
            ],
          },
        ],
      },
    })
    mockSubmitAttemptApi.mockResolvedValue({
      attemptId: "att-1",
      status: "SUBMITTED",
      submittedAt: new Date(now).toISOString(),
      finalizedAt: new Date(now).toISOString(),
    })
    mockGetAttemptStatusApi.mockResolvedValue({
      attemptId: "att-1",
      assessmentId: "assmt-1",
      title: "Architecture Exam",
      status: "SUBMITTED",
      startedAt: new Date(now - 60_000).toISOString(),
      deadlineAt: new Date(now + 20 * 60_000).toISOString(),
      submittedAt: new Date(now).toISOString(),
      finalizedAt: new Date(now).toISOString(),
      resultReleaseAt: new Date(now + 30 * 60_000).toISOString(),
      resultsReleased: false,
      serverTime: new Date(now).toISOString(),
    })

    renderAtPath("/attempts/att-1")

    expect(await screen.findByText("First routed question")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Submit$/i }))
    fireEvent.click(await screen.findByRole("button", { name: /Confirm Submit/i }))

    await waitFor(() => {
      expect(mockSubmitAttemptApi).toHaveBeenCalledWith("att-1", "sess-1")
    })

    expect(
      await screen.findByText(/Results pending/i),
    ).toBeTruthy()
    expect(
      screen.getByText(/Results will be released after the assessment closes/i),
    ).toBeTruthy()
  })
})
