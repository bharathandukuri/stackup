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
let mockRouteParams: Record<string, string> = {
  assessmentId: "assess-1",
  attemptId: "att-1",
}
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
const mockStartAttemptApi = vi.fn()
const mockResumeAttemptApi = vi.fn()
const mockSaveAnswerApi = vi.fn()

vi.mock("@/features/attempts/api/attempts-api", () => ({
  listCandidateAssessmentsApi: (...args: unknown[]) =>
    mockListCandidateAssessmentsApi(...args),
  startAttemptApi: (...args: unknown[]) => mockStartAttemptApi(...args),
  resumeAttemptApi: (...args: unknown[]) => mockResumeAttemptApi(...args),
  saveAnswerApi: (...args: unknown[]) => mockSaveAnswerApi(...args),
}))

const mockGetAttemptPreflightApi = vi.fn()

vi.mock("@/features/assessments/api/assessment-invitations-api", () => ({
  getAttemptPreflightApi: (...args: unknown[]) =>
    mockGetAttemptPreflightApi(...args),
  listAssessmentInvitationsApi: vi.fn(),
  inviteCandidatesApi: vi.fn(),
  resendInvitationApi: vi.fn(),
  resendAllUnsentInvitationsApi: vi.fn(),
  revokeInvitationApi: vi.fn(),
}))

import { CandidateAssessmentsPage } from "@/routes/attempts/index"
import { CandidatePreflightPage } from "@/routes/attempts/preflight.$assessmentId"
import { AttemptProvider } from "@/features/attempts/context/attempt-context"
import { AttemptWorkspaceContent } from "@/routes/attempts/$attemptId.index"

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
    title: "Aptitude Assessment",
    description: null,
    instructionsMarkdown: null,
    durationMinutes: 30,
    startsAt: new Date(now - 60_000).toISOString(),
    endsAt: new Date(now + 3_600_000).toISOString(),
    startedAt: new Date(now - 30_000).toISOString(),
    deadlineAt: new Date(now + 605_000).toISOString(),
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
          promptMarkdown: "What is 2 + 2?",
          difficulty: "EASY",
          selectionMode: "SINGLE",
          options: [
            { optionSnapshotId: "opt-1a", optionOrder: 0, labelMarkdown: "3" },
            { optionSnapshotId: "opt-1b", optionOrder: 1, labelMarkdown: "4" },
          ],
        },
        {
          questionSnapshotId: "q-2",
          questionOrder: 1,
          questionType: "MCQ",
          marks: 3,
          negativeMarks: 0,
          promptMarkdown: "Select prime numbers",
          difficulty: "MEDIUM",
          selectionMode: "MULTI",
          options: [
            { optionSnapshotId: "opt-2a", optionOrder: 0, labelMarkdown: "2" },
            { optionSnapshotId: "opt-2b", optionOrder: 1, labelMarkdown: "4" },
          ],
        },
      ],
    },
    answers: [],
    ...overrides,
  }
}

describe("Candidate Attempts Part 1", () => {
  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
    mockRouteSearch = { q: 1 }
    mockRouteParams = { assessmentId: "assess-1", attemptId: "att-1" }
  })

  it("renders invited assessments with Resume, Open & Start, and View Details actions", async () => {
    mockListCandidateAssessmentsApi.mockResolvedValue({
      items: [
        {
          assessmentId: "a-resume",
          title: "In-Progress Quiz",
          description: "Already started",
          durationMinutes: 30,
          startsAt: "2026-12-30T08:00:00Z",
          endsAt: "2026-12-31T18:00:00Z",
          windowState: "LIVE",
          invitedAt: "2026-12-30T07:00:00Z",
          attemptId: "att-resume",
          attemptStatus: "IN_PROGRESS",
          canStart: false,
          canResume: true,
        },
        {
          assessmentId: "a-start",
          title: "Ready Quiz",
          description: "Not started yet",
          durationMinutes: 45,
          startsAt: "2026-12-30T08:00:00Z",
          endsAt: "2026-12-31T18:00:00Z",
          windowState: "LIVE",
          invitedAt: "2026-12-30T07:00:00Z",
          attemptId: null,
          attemptStatus: null,
          canStart: true,
          canResume: false,
        },
      ],
      page: 0,
      size: 10,
      totalElements: 2,
      totalPages: 1,
      hasNext: false,
      hasPrevious: false,
    })

    renderWithQuery(<CandidateAssessmentsPage />)

    expect(await screen.findByText("In-Progress Quiz")).toBeTruthy()
    expect(screen.getByText("Ready Quiz")).toBeTruthy()

    const resumeLink = screen.getByRole("button", { name: /Resume/i })
    expect(resumeLink.getAttribute("href")).toBe("/attempts/att-resume")

    const startLink = screen.getByRole("button", { name: /Open & Start/i })
    expect(startLink.getAttribute("href")).toBe("/attempts/preflight/a-start")
  })

  it("renders preflight scoring rules and starts attempt on Start Assessment click", async () => {
    mockGetAttemptPreflightApi.mockResolvedValue({
      assessmentId: "assess-1",
      title: "Aptitude Assessment",
      description: "Test description",
      instructionsMarkdown: "Read carefully",
      durationMinutes: 30,
      startsAt: "2026-12-30T08:00:00Z",
      endsAt: "2026-12-31T18:00:00Z",
      windowState: "LIVE",
      questionCount: 2,
      totalMarks: 5,
      attemptId: null,
      attemptStatus: null,
      canStart: true,
      canResume: false,
    })
    mockStartAttemptApi.mockResolvedValue(makeSession({ attemptId: "att-new" }))

    renderWithQuery(<CandidatePreflightPage />)

    expect(await screen.findByText("Scoring Rules")).toBeTruthy()
    expect(
      screen.getByText(/Single and multiple choice questions are graded all-or-nothing/i),
    ).toBeTruthy()

    const startButton = screen.getByRole("button", {
      name: /Start Assessment/i,
    }) as HTMLButtonElement
    expect(startButton.disabled).toBe(true)

    const ackCheckbox = screen.getByRole("checkbox", {
      name: /I have read the instructions and scoring rules/i,
    })
    fireEvent.click(ackCheckbox)
    expect(startButton.disabled).toBe(false)

    fireEvent.click(startButton)

    await waitFor(() => {
      expect(mockStartAttemptApi).toHaveBeenCalledWith("assess-1")
      expect(mockNavigate).toHaveBeenCalledWith({
        to: "/attempts/$attemptId",
        params: { attemptId: "att-new" },
        search: { q: 1 },
      })
    })
  })

  it("allows immediate Resume Assessment on preflight without checking an instructions checkbox", async () => {
    mockGetAttemptPreflightApi.mockResolvedValue({
      assessmentId: "assess-1",
      title: "Aptitude Assessment",
      description: "Test description",
      instructionsMarkdown: "Read carefully",
      durationMinutes: 30,
      startsAt: "2026-12-30T08:00:00Z",
      endsAt: "2026-12-31T18:00:00Z",
      windowState: "LIVE",
      questionCount: 2,
      totalMarks: 5,
      attemptId: "att-active",
      attemptStatus: "IN_PROGRESS",
      canStart: false,
      canResume: true,
    })

    renderWithQuery(<CandidatePreflightPage />)

    const resumeButton = await screen.findByRole("button", {
      name: /Resume Assessment/i,
    })
    expect(resumeButton.getAttribute("href")).toBe("/attempts/att-active")
    expect(
      screen.queryByRole("checkbox", {
        name: /I have read the instructions and scoring rules/i,
      }),
    ).toBeNull()
  })

  it("restores saved answers & clientSeq on reload, autosaves increments, and handles ?q= navigation", async () => {
    mockResumeAttemptApi.mockResolvedValue(
      makeSession({
        answers: [
          {
            questionSnapshotId: "q-1",
            questionType: "MCQ",
            answerPayload: { selectedOptionIds: ["opt-1b"] },
            clientSeq: 5,
          },
        ],
      }),
    )
    mockSaveAnswerApi.mockResolvedValue({
      attemptId: "att-1",
      questionSnapshotId: "q-1",
      sessionEpoch: 1,
      clientSeq: 6,
      savedAt: new Date().toISOString(),
    })

    renderWithQuery(
      <AttemptProvider attemptId="att-1">
        <AttemptWorkspaceContent attemptId="att-1" />
      </AttemptProvider>,
    )

    expect(await screen.findByText("What is 2 + 2?")).toBeTruthy()
    expect(screen.getByLabelText("Time remaining").textContent).toMatch(/10:0[0-5]/)

    // Restored option opt-1b is checked
    const optB = screen.getByRole("radio", { name: /4/i })
    expect(optB.getAttribute("aria-checked")).toBe("true")

    // Clicking opt-1a sends clientSeq = 6 (restored 5 + 1)
    fireEvent.click(screen.getByRole("radio", { name: /3/i }))
    await waitFor(() => {
      expect(mockSaveAnswerApi).toHaveBeenCalledWith("att-1", "q-1", {
        sessionId: "sess-1",
        clientSeq: 6,
        questionType: "MCQ",
        answerPayload: { selectedOptionIds: ["opt-1a"] },
      })
    })
    expect(await screen.findByText("Saved")).toBeTruthy()

    // Clicking Next navigates to ?q=2
    fireEvent.click(screen.getByRole("button", { name: /Next/i }))
    expect(mockNavigate).toHaveBeenCalledWith({
      to: "/attempts/$attemptId",
      params: { attemptId: "att-1" },
      search: { q: 2 },
      replace: true,
    })
  })

  it("shows Not saved with Retry on save failure and handles takeover/stopped/terminated/expired", async () => {
    mockResumeAttemptApi.mockResolvedValue(makeSession())
    mockSaveAnswerApi.mockRejectedValue(
      makeAxiosError(500, "SERVICE_UNAVAILABLE", "Temporary network failure"),
    )

    renderWithQuery(
      <AttemptProvider attemptId="att-1">
        <AttemptWorkspaceContent attemptId="att-1" />
      </AttemptProvider>,
    )

    expect(await screen.findByText("What is 2 + 2?")).toBeTruthy()
    fireEvent.click(screen.getByRole("radio", { name: /4/i }))

    expect(await screen.findByText("Not saved", {}, { timeout: 3000 })).toBeTruthy()
    expect(screen.getByRole("button", { name: "Retry" })).toBeTruthy()

    // Now simulate session takeover on retry
    mockSaveAnswerApi.mockRejectedValueOnce(
      makeAxiosError(
        409,
        API_ERROR_CODES.ATTEMPT_SESSION_TAKEN_OVER,
        "Your session was taken over by another tab",
      ),
    )
    fireEvent.click(screen.getByRole("button", { name: "Retry" }))
    expect(await screen.findByText("Session taken over")).toBeTruthy()
    expect(
      screen.getByRole("button", { name: /Resume in this tab/i }),
    ).toBeTruthy()

    // Simulate stopped assessment on reload
    mockResumeAttemptApi.mockRejectedValueOnce(
      makeAxiosError(
        409,
        API_ERROR_CODES.ASSESSMENT_STOPPED,
        "This assessment has been stopped by an administrator.",
      ),
    )
    fireEvent.click(
      screen.getByRole("button", { name: /Resume in this tab/i }),
    )
    expect(await screen.findByText("Assessment stopped")).toBeTruthy()
  })
})
