import type { ReactNode } from "react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AxiosError, AxiosHeaders } from "axios"
import { afterEach, describe, expect, it, vi } from "vitest"
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react"
import type { AttemptSessionResponse } from "@/features/attempts/types/attempt"
import { API_ERROR_CODES } from "@/lib/api-error"

const mockNavigate = vi.fn()
let mockRouteParams: Record<string, string> = { attemptId: "att-1" }
let mockRouteSearch: { q?: number } = { q: 1 }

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
    useParams: () => mockRouteParams,
    useSearch: () => mockRouteSearch,
  }),
  Link: ({
    children,
    to,
    params,
    ...rest
  }: {
    children?: ReactNode
    to: string
    params?: Record<string, string>
    [key: string]: unknown
  }) => {
    let href = to
    if (params) {
      for (const [k, v] of Object.entries(params)) {
        href = href.replace(`$${k}`, v)
      }
    }
    return (
      <a href={href} {...rest}>
        {children}
      </a>
    )
  },
  useNavigate: () => mockNavigate,
}))

vi.mock("@/components/ui/markdown-renderer", () => ({
  MarkdownRenderer: ({ content }: { content: string }) => (
    <div data-testid="md-renderer">{content}</div>
  ),
}))

const mockListCandidateAssessmentsApi = vi.fn()
const mockResumeAttemptApi = vi.fn()
const mockSaveAnswerApi = vi.fn()
const mockSubmitAttemptApi = vi.fn()
const mockGetAttemptStatusApi = vi.fn()
const mockGetAttemptReviewApi = vi.fn()

vi.mock("@/features/attempts/api/attempts-api", () => ({
  listCandidateAssessmentsApi: (...args: unknown[]) =>
    mockListCandidateAssessmentsApi(...args),
  startAttemptApi: vi.fn(),
  resumeAttemptApi: (...args: unknown[]) => mockResumeAttemptApi(...args),
  saveAnswerApi: (...args: unknown[]) => mockSaveAnswerApi(...args),
  submitAttemptApi: (...args: unknown[]) => mockSubmitAttemptApi(...args),
  getAttemptStatusApi: (...args: unknown[]) => mockGetAttemptStatusApi(...args),
  getAttemptReviewApi: (...args: unknown[]) => mockGetAttemptReviewApi(...args),
}))

import { AttemptProvider } from "@/features/attempts/context/attempt-context"
import { AttemptWorkspaceContent } from "@/routes/attempts/$attemptId.index"
import { AttemptReviewPage } from "@/routes/attempts/$attemptId.review"
import { CandidateAssessmentsPage } from "@/routes/attempts/index"

function makeAxiosError(status: number, code: string, message: string) {
  const headers = new AxiosHeaders()
  return new AxiosError(message, "ERR_BAD_REQUEST", undefined, undefined, {
    status,
    statusText: "Conflict",
    headers,
    config: { headers },
    data: { status, error: "Conflict", code, message, path: "/attempts" },
  })
}

function renderWithQuery(ui: ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>{ui}</QueryClientProvider>,
  )
}

function makeSession(overrides?: Partial<AttemptSessionResponse>): AttemptSessionResponse {
  const now = Date.now()
  return {
    attemptId: "att-1",
    assessmentId: "assess-1",
    title: "Final Exam",
    description: null,
    instructionsMarkdown: null,
    durationMinutes: 30,
    startsAt: new Date(now - 60_000).toISOString(),
    endsAt: new Date(now + 3_600_000).toISOString(),
    startedAt: new Date(now - 30_000).toISOString(),
    deadlineAt: new Date(now + 900_000).toISOString(),
    serverTime: new Date(now).toISOString(),
    sessionId: "sess-1",
    sessionEpoch: 1,
    status: "IN_PROGRESS",
    paper: {
      assessmentId: "assess-1",
      publishedAt: new Date(now - 120_000).toISOString(),
      questions: [
        {
          questionSnapshotId: "q-1",
          questionOrder: 0,
          questionType: "MCQ",
          marks: 2,
          negativeMarks: 0.5,
          promptMarkdown: "Question One Prompt",
          difficulty: "EASY",
          selectionMode: "SINGLE",
          options: [
            { optionSnapshotId: "opt-1a", optionOrder: 0, labelMarkdown: "Alpha" },
            { optionSnapshotId: "opt-1b", optionOrder: 1, labelMarkdown: "Beta" },
          ],
        },
        {
          questionSnapshotId: "q-2",
          questionOrder: 1,
          questionType: "MCQ",
          marks: 3,
          negativeMarks: 0,
          promptMarkdown: "Question Two Prompt",
          difficulty: "MEDIUM",
          selectionMode: "MULTI",
          options: [
            { optionSnapshotId: "opt-2a", optionOrder: 0, labelMarkdown: "Gamma" },
            { optionSnapshotId: "opt-2b", optionOrder: 1, labelMarkdown: "Delta" },
          ],
        },
      ],
    },
    answers: [],
    ...overrides,
  }
}

describe("Candidate Attempts Part 2", () => {
  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
    mockRouteSearch = { q: 1 }
    mockRouteParams = { attemptId: "att-1" }
  })

  it("confirms submit with unanswered count, blocks on failed saves naming which question failed, retries, and submits", async () => {
    mockResumeAttemptApi.mockResolvedValue(makeSession())
    mockSaveAnswerApi.mockRejectedValue(
      makeAxiosError(500, "SERVICE_UNAVAILABLE", "Network drop"),
    )
    mockSubmitAttemptApi.mockResolvedValue({
      attemptId: "att-1",
      status: "SUBMITTED",
      submittedAt: new Date().toISOString(),
      finalizedAt: new Date().toISOString(),
    })

    renderWithQuery(
      <AttemptProvider attemptId="att-1">
        <AttemptWorkspaceContent attemptId="att-1" />
      </AttemptProvider>,
    )

    expect(await screen.findByText("Question One Prompt")).toBeTruthy()

    // Trigger an edit that fails after retries
    fireEvent.click(screen.getByRole("radio", { name: /Alpha/i }))
    expect(await screen.findByText("Not saved", {}, { timeout: 3000 })).toBeTruthy()

    // Open Submit confirmation -> shows unanswered count (1 unanswered out of 2)
    fireEvent.click(screen.getByRole("button", { name: /^Submit$/i }))
    expect(await screen.findByText(/1 unanswered question out of 2/i)).toBeTruthy()

    // Trying to Confirm Submit while Question 1 failed blocks submit and names Question 1
    fireEvent.click(screen.getByRole("button", { name: /Confirm Submit/i }))
    expect(
      await screen.findByText(/Could not save Question 1\. Retry saving before submitting\./i),
    ).toBeTruthy()
    expect(mockSubmitAttemptApi).not.toHaveBeenCalled()

    // Retry failed saves succeeds, then Confirm Submit succeeds and navigates to review
    mockSaveAnswerApi.mockResolvedValueOnce({
      attemptId: "att-1",
      questionSnapshotId: "q-1",
      sessionEpoch: 1,
      clientSeq: 2,
      savedAt: new Date().toISOString(),
    })
    fireEvent.click(screen.getByRole("button", { name: /Retry failed saves/i }))
    await waitFor(() => {
      expect(screen.getByText("Saved")).toBeTruthy()
    })

    fireEvent.click(screen.getByRole("button", { name: /Confirm Submit/i }))
    await waitFor(() => {
      expect(mockSubmitAttemptApi).toHaveBeenCalledWith("att-1", "sess-1")
      expect(mockNavigate).toHaveBeenCalledWith({
        to: "/attempts/$attemptId/review",
        params: { attemptId: "att-1" },
        replace: true,
      })
    })
  })

  it("shows timer warnings, locks and auto-submits at zero, and warns on beforeunload when unsaved", async () => {
    const now = Date.now()
    // 40 seconds remaining -> critical (< 1 min) warning
    mockResumeAttemptApi.mockResolvedValue(
      makeSession({
        serverTime: new Date(now).toISOString(),
        deadlineAt: new Date(now + 40_000).toISOString(),
      }),
    )

    let resolveSave!: (v: unknown) => void
    mockSaveAnswerApi.mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveSave = resolve
        }),
    )

    renderWithQuery(
      <AttemptProvider attemptId="att-1">
        <AttemptWorkspaceContent attemptId="att-1" />
      </AttemptProvider>,
    )

    expect(await screen.findByText("Less than 1 minute remaining")).toBeTruthy()

    // Trigger in-flight save -> beforeunload should call preventDefault()
    fireEvent.click(screen.getByRole("radio", { name: /Alpha/i }))
    expect(await screen.findByText("Saving...")).toBeTruthy()

    const unloadEvent = new Event("beforeunload", { cancelable: true })
    window.dispatchEvent(unloadEvent)
    expect(unloadEvent.defaultPrevented).toBe(true)

    resolveSave({
      attemptId: "att-1",
      questionSnapshotId: "q-1",
      sessionEpoch: 1,
      clientSeq: 1,
      savedAt: new Date().toISOString(),
    })
    expect(await screen.findByText("Saved")).toBeTruthy()

    // Now test timer at zero: locks screen and auto-submits
    cleanup()
    vi.clearAllMocks()
    const expiredNow = Date.now()
    mockResumeAttemptApi.mockResolvedValue(
      makeSession({
        serverTime: new Date(expiredNow).toISOString(),
        deadlineAt: new Date(expiredNow).toISOString(),
      }),
    )
    mockSubmitAttemptApi.mockResolvedValue({
      attemptId: "att-1",
      status: "SUBMITTED",
      submittedAt: new Date().toISOString(),
      finalizedAt: new Date().toISOString(),
    })

    renderWithQuery(
      <AttemptProvider attemptId="att-1">
        <AttemptWorkspaceContent attemptId="att-1" />
      </AttemptProvider>,
    )

    expect(await screen.findByText("Time is up")).toBeTruthy()
    await waitFor(() => {
      expect(mockSubmitAttemptApi).toHaveBeenCalledWith("att-1", "sess-1")
    })
  })

  it("detects admin stop and removal via periodic status poll and handles expired on save", async () => {
    mockResumeAttemptApi.mockResolvedValue(makeSession())
    mockGetAttemptStatusApi.mockResolvedValueOnce({
      attemptId: "att-1",
      assessmentId: "assess-1",
      title: "Final Exam",
      durationMinutes: 30,
      status: "TERMINATED",
      startedAt: new Date().toISOString(),
      deadlineAt: new Date(Date.now() + 600_000).toISOString(),
      serverTime: new Date().toISOString(),
      submittedAt: null,
      finalizedAt: new Date().toISOString(),
      resultReleaseAt: null,
      resultsReleased: false,
    })

    renderWithQuery(
      <AttemptProvider attemptId="att-1" statusPollIntervalMs={30}>
        <AttemptWorkspaceContent attemptId="att-1" />
      </AttemptProvider>,
    )

    expect(await screen.findByText("Question One Prompt")).toBeTruthy()
    expect(await screen.findByText("Attempt terminated")).toBeTruthy()

    // Expired on save
    cleanup()
    vi.clearAllMocks()
    mockResumeAttemptApi.mockResolvedValue(makeSession())
    mockSaveAnswerApi.mockRejectedValueOnce(
      makeAxiosError(409, API_ERROR_CODES.ATTEMPT_EXPIRED, "Attempt deadline has expired"),
    )

    renderWithQuery(
      <AttemptProvider attemptId="att-1" statusPollIntervalMs={60_000}>
        <AttemptWorkspaceContent attemptId="att-1" />
      </AttemptProvider>,
    )

    expect(await screen.findByText("Question One Prompt")).toBeTruthy()
    fireEvent.click(screen.getByRole("radio", { name: /Alpha/i }))
    expect(await screen.findByText("Time expired")).toBeTruthy()
  })

  it("renders pending Assessment Submitted confirmation summary, refreshes into released Score + Review, and shows immediate review", async () => {
    // 1. Pre-release: Submitted confirmation summary without score, transitions via "Refresh status"
    mockGetAttemptStatusApi
      .mockResolvedValueOnce({
        attemptId: "att-1",
        assessmentId: "assess-1",
        title: "Final Exam",
        durationMinutes: 30,
        status: "SUBMITTED",
        startedAt: "2026-12-31T10:00:00Z",
        deadlineAt: "2026-12-31T10:30:00Z",
        serverTime: "2026-12-31T10:15:00Z",
        submittedAt: "2026-12-31T10:14:00Z",
        finalizedAt: "2026-12-31T10:14:00Z",
        resultReleasePolicy: "SCHEDULED_AT",
        resultReleaseAt: "2026-12-31T18:00:00Z",
        resultsReleased: false,
        answeredCount: 1,
        questionCount: 2,
      })
      .mockResolvedValueOnce({
        attemptId: "att-1",
        assessmentId: "assess-1",
        title: "Final Exam",
        durationMinutes: 30,
        status: "SUBMITTED",
        startedAt: "2026-12-31T10:00:00Z",
        deadlineAt: "2026-12-31T10:30:00Z",
        serverTime: "2026-12-31T19:00:00Z",
        submittedAt: "2026-12-31T10:14:00Z",
        finalizedAt: "2026-12-31T10:14:00Z",
        resultReleasePolicy: "SCHEDULED_AT",
        resultReleaseAt: "2026-12-31T18:00:00Z",
        resultsReleased: true,
        answeredCount: 1,
        questionCount: 2,
      })
    mockGetAttemptReviewApi.mockResolvedValueOnce({
      attemptId: "att-1",
      assessmentId: "assess-1",
      title: "Final Exam",
      status: "SUBMITTED",
      startedAt: "2026-12-31T10:00:00Z",
      deadlineAt: "2026-12-31T10:30:00Z",
      submittedAt: "2026-12-31T10:14:00Z",
      finalizedAt: "2026-12-31T10:14:00Z",
      resultReleaseAt: "2026-12-31T18:00:00Z",
      score: 2,
      maxScore: 2,
      questions: [
        {
          questionSnapshotId: "q-1",
          questionOrder: 0,
          questionType: "MCQ",
          marks: 2,
          negativeMarks: 0.5,
          promptMarkdown: "Question One Prompt",
          difficulty: "EASY",
          selectionMode: "SINGLE",
          explanationMarkdown: "Alpha is correct because...",
          options: [
            {
              optionSnapshotId: "opt-1a",
              optionOrder: 0,
              labelMarkdown: "Alpha",
              correct: true,
            },
            {
              optionSnapshotId: "opt-1b",
              optionOrder: 1,
              labelMarkdown: "Beta",
              correct: false,
            },
          ],
          candidateAnswer: { selectedOptionIds: ["opt-1a"] },
          gradingStatus: "GRADED",
          marksAwarded: 2,
        },
      ],
    })

    renderWithQuery(<AttemptReviewPage />)
    expect(await screen.findByText("Assessment Submitted")).toBeTruthy()
    expect(screen.getByText("Results pending")).toBeTruthy()
    expect(screen.getByText("1 / 2")).toBeTruthy()
    expect(screen.getByText("14m 00s")).toBeTruthy()
    expect(
      screen
        .getAllByRole("button", { name: /Back to Assessments/i })[0]
        ?.getAttribute("href"),
    ).toBe("/attempts")
    expect(
      screen
        .getAllByRole("button", { name: /Dashboard/i })[0]
        ?.getAttribute("href"),
    ).toBe("/")
    expect(screen.queryByText(/Total Score/i)).toBeNull()
    expect(mockGetAttemptReviewApi).not.toHaveBeenCalled()

    // Click Refresh status -> transitions into released Score + Review
    fireEvent.click(screen.getByRole("button", { name: /Refresh status/i }))
    expect(await screen.findByText("2 / 2")).toBeTruthy()
    expect(screen.getByText("Assessment Submitted")).toBeTruthy()
    expect(screen.getByText("Alpha is correct because...")).toBeTruthy()
    expect(screen.getByText("Your choice")).toBeTruthy()

    // 2. Immediate post-submit arrival when resultsReleased is already true
    cleanup()
    vi.clearAllMocks()
    mockGetAttemptStatusApi.mockResolvedValueOnce({
      attemptId: "att-2",
      assessmentId: "assess-2",
      title: "Practice Quiz",
      durationMinutes: 15,
      status: "SUBMITTED",
      startedAt: "2026-12-31T10:00:00Z",
      deadlineAt: "2026-12-31T10:15:00Z",
      serverTime: "2026-12-31T10:05:30Z",
      submittedAt: "2026-12-31T10:05:30Z",
      finalizedAt: "2026-12-31T10:05:30Z",
      resultReleasePolicy: "IMMEDIATELY_ON_SUBMIT",
      resultReleaseAt: "2026-12-31T10:05:30Z",
      resultsReleased: true,
      answeredCount: 2,
      questionCount: 2,
    })
    mockGetAttemptReviewApi.mockResolvedValueOnce({
      attemptId: "att-2",
      assessmentId: "assess-2",
      title: "Practice Quiz",
      status: "SUBMITTED",
      startedAt: "2026-12-31T10:00:00Z",
      deadlineAt: "2026-12-31T10:15:00Z",
      submittedAt: "2026-12-31T10:05:30Z",
      finalizedAt: "2026-12-31T10:05:30Z",
      resultReleaseAt: "2026-12-31T10:05:30Z",
      score: 4,
      maxScore: 5,
      questions: [],
    })

    mockRouteParams = { attemptId: "att-2" }
    renderWithQuery(<AttemptReviewPage />)
    expect(await screen.findByText("4 / 5")).toBeTruthy()
    expect(screen.getByText("Assessment Submitted")).toBeTruthy()
    expect(screen.getByText("5m 30s")).toBeTruthy()
  })

  it("renders 'View Submission' when pending and 'View Results' when released on Invited Assessments list", async () => {
    mockListCandidateAssessmentsApi.mockResolvedValueOnce({
      items: [
        {
          assessmentId: "assess-pending",
          title: "Pending Exam",
          description: null,
          durationMinutes: 60,
          startsAt: "2026-12-31T08:00:00Z",
          endsAt: "2026-12-31T12:00:00Z",
          windowState: "LIVE",
          invitedAt: "2026-12-30T10:00:00Z",
          attemptId: "att-pending",
          attemptStatus: "SUBMITTED",
          canStart: false,
          canResume: false,
          resultReleaseAt: "2026-12-31T12:00:00Z",
          resultsReleased: false,
        },
        {
          assessmentId: "assess-released",
          title: "Practice Quiz",
          description: null,
          durationMinutes: 30,
          startsAt: "2026-12-31T08:00:00Z",
          endsAt: "2026-12-31T12:00:00Z",
          windowState: "LIVE",
          invitedAt: "2026-12-30T10:00:00Z",
          attemptId: "att-released",
          attemptStatus: "SUBMITTED",
          canStart: false,
          canResume: false,
          resultReleaseAt: "2026-12-31T09:00:00Z",
          resultsReleased: true,
        },
        {
          assessmentId: "assess-term",
          title: "Terminated Exam",
          description: null,
          durationMinutes: 30,
          startsAt: "2026-12-31T08:00:00Z",
          endsAt: "2026-12-31T12:00:00Z",
          windowState: "ENDED",
          invitedAt: "2026-12-30T10:00:00Z",
          attemptId: "att-term",
          attemptStatus: "TERMINATED",
          canStart: false,
          canResume: false,
          resultReleaseAt: null,
          resultsReleased: false,
        },
      ],
      page: 0,
      size: 10,
      totalElements: 3,
      totalPages: 1,
      hasNext: false,
      hasPrevious: false,
    })

    renderWithQuery(<CandidateAssessmentsPage />)

    expect(await screen.findByText("Pending Exam")).toBeTruthy()
    expect(
      screen
        .getByRole("button", { name: /View Submission/i })
        .getAttribute("href"),
    ).toBe("/attempts/att-pending/review")
    expect(
      screen
        .getByRole("button", { name: /View Results/i })
        .getAttribute("href"),
    ).toBe("/attempts/att-released/review")
    // Terminated row does not get View Results or View Submission
    expect(
      screen
        .getByRole("button", { name: /View Details/i })
        .getAttribute("href"),
    ).toBe("/attempts/preflight/assess-term")
  })
})
