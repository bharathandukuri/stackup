import type { ReactNode } from "react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { afterEach, describe, expect, it, vi } from "vitest"
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react"
import type { AssessmentDetail } from "@/features/assessments/types/assessment"

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

vi.mock("@/components/ui/markdown-renderer", () => ({
  MarkdownRenderer: ({ content }: { content: string }) => (
    <div data-testid="md-renderer">{content}</div>
  ),
}))

const mockListAttempts = vi.fn()
const mockGetAttemptDetail = vi.fn()
const mockStopAssessment = vi.fn()
const mockRemoveCandidate = vi.fn()
const mockResetAttempt = vi.fn()
const mockExportCsv = vi.fn()

vi.mock("@/features/assessments/api/assessment-attempts-api", () => ({
  listAssessmentAttemptsApi: (...args: unknown[]) => mockListAttempts(...args),
  getAdminAttemptDetailApi: (...args: unknown[]) => mockGetAttemptDetail(...args),
  stopAssessmentApi: (...args: unknown[]) => mockStopAssessment(...args),
  removeCandidateAttemptApi: (...args: unknown[]) => mockRemoveCandidate(...args),
  resetCandidateAttemptApi: (...args: unknown[]) => mockResetAttempt(...args),
  exportAssessmentAttemptsCsvApi: (...args: unknown[]) => mockExportCsv(...args),
}))

import { AssessmentAttemptsPanel } from "@/features/assessments/components/assessment-attempts-panel"

function renderWithQuery(ui: ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>{ui}</QueryClientProvider>,
  )
}

function makeAssessment(overrides?: Partial<AssessmentDetail>): AssessmentDetail {
  return {
    id: "assess-1",
    title: "Aptitude Final",
    description: null,
    instructionsMarkdown: null,
    status: "PUBLISHED",
    windowState: "LIVE",
    durationMinutes: 45,
    startsAt: "2026-12-30T08:00:00Z",
    endsAt: "2099-12-31T18:00:00Z",
    publishedAt: "2026-12-30T07:00:00Z",
    archivedAt: null,
    stoppedAt: null,
    lockVersion: 3,
    hasUnpublishedQuestions: false,
    activeInvitationCount: 3,
    totalMarks: 10,
    questions: [],
    createdBy: "admin-1",
    createdAt: "2026-12-30T06:00:00Z",
    updatedAt: "2026-12-30T07:00:00Z",
    ...overrides,
  }
}

describe("AssessmentAttemptsPanel", () => {
  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
  })

  it("renders status counts, Not started rows, scores, View Answers dialog, Remove/Reset confirmations, and CSV export", async () => {
    mockListAttempts.mockResolvedValue({
      items: [
        {
          attemptId: "att-1",
          assessmentId: "assess-1",
          userId: "u-1",
          candidateEmail: "alice@example.com",
          candidateName: "Alice",
          attemptNumber: 1,
          status: "IN_PROGRESS",
          startedAt: "2026-12-31T10:00:00Z",
          deadlineAt: "2026-12-31T10:45:00Z",
          submittedAt: null,
          finalizedAt: null,
          terminatedAt: null,
          terminatedBy: null,
          terminationReason: null,
          resetAt: null,
          resetBy: null,
          score: null,
          maxScore: null,
        },
        {
          attemptId: "att-2",
          assessmentId: "assess-1",
          userId: "u-2",
          candidateEmail: "bob@example.com",
          candidateName: "Bob",
          attemptNumber: 1,
          status: "TERMINATED",
          startedAt: "2026-12-31T10:00:00Z",
          deadlineAt: "2026-12-31T10:45:00Z",
          submittedAt: null,
          finalizedAt: "2026-12-31T10:15:00Z",
          terminatedAt: "2026-12-31T10:15:00Z",
          terminatedBy: "admin-1",
          terminationReason: "Tab switching",
          resetAt: null,
          resetBy: null,
          score: 2,
          maxScore: 5,
        },
        {
          attemptId: null,
          assessmentId: "assess-1",
          userId: "u-3",
          candidateEmail: "carol@example.com",
          candidateName: "Carol",
          attemptNumber: null,
          status: "NOT_STARTED",
          startedAt: null,
          deadlineAt: null,
          submittedAt: null,
          finalizedAt: null,
          terminatedAt: null,
          terminatedBy: null,
          terminationReason: null,
          resetAt: null,
          resetBy: null,
          score: null,
          maxScore: null,
        },
      ],
      page: 0,
      size: 20,
      totalElements: 3,
      totalPages: 1,
      hasNext: false,
      hasPrevious: false,
      notStartedCount: 1,
      inProgressCount: 1,
      submittedCount: 0,
      expiredCount: 0,
      stoppedCount: 0,
      terminatedCount: 1,
      resetCount: 0,
    })

    mockGetAttemptDetail.mockResolvedValue({
      attemptId: "att-2",
      assessmentId: "assess-1",
      userId: "u-2",
      candidateEmail: "bob@example.com",
      candidateName: "Bob",
      attemptNumber: 1,
      status: "TERMINATED",
      startedAt: "2026-12-31T10:00:00Z",
      deadlineAt: "2026-12-31T10:45:00Z",
      submittedAt: null,
      finalizedAt: "2026-12-31T10:15:00Z",
      terminatedAt: "2026-12-31T10:15:00Z",
      terminatedBy: "admin-1",
      terminationReason: "Tab switching",
      resetAt: null,
      resetBy: null,
      score: 2,
      maxScore: 5,
      questions: [
        {
          questionSnapshotId: "q-1",
          questionOrder: 0,
          questionType: "MCQ",
          marks: 5,
          negativeMarks: 0,
          promptMarkdown: "What is 1 + 1?",
          difficulty: "EASY",
          selectionMode: "SINGLE",
          explanationMarkdown: "1 + 1 equals 2",
          options: [
            { optionSnapshotId: "opt-1", optionOrder: 0, labelMarkdown: "2", correct: true },
            { optionSnapshotId: "opt-2", optionOrder: 1, labelMarkdown: "3", correct: false },
          ],
          candidateAnswer: { selectedOptionIds: ["opt-2"] },
          gradingStatus: "GRADED",
          marksAwarded: 0,
        },
      ],
    })

    mockRemoveCandidate.mockResolvedValue({ attemptId: "att-1", status: "TERMINATED" })
    mockResetAttempt.mockResolvedValue({ attemptId: "att-2", status: "RESET" })
    mockStopAssessment.mockResolvedValue({
      assessmentId: "assess-1",
      stoppedAt: "2026-12-31T10:20:00Z",
      stoppedAttemptCount: 1,
      lockVersion: 4,
    })

    const createObjectUrlSpy = vi
      .spyOn(URL, "createObjectURL")
      .mockReturnValue("blob:csv")
    const revokeObjectUrlSpy = vi
      .spyOn(URL, "revokeObjectURL")
      .mockImplementation(() => {})
    mockExportCsv.mockResolvedValue(new Blob(["a,b\n"], { type: "text/csv" }))

    renderWithQuery(<AssessmentAttemptsPanel assessment={makeAssessment()} />)

    expect(await screen.findByText("Alice")).toBeTruthy()
    expect(screen.getByText("Carol")).toBeTruthy()
    expect(screen.getByText("Not started: 1")).toBeTruthy()
    expect(screen.getByText("2 / 5")).toBeTruthy()

    // View Answers dialog for Bob
    const viewButtons = screen.getAllByRole("button", { name: /View Answers/i })
    fireEvent.click(viewButtons[1])
    expect(await screen.findByText("What is 1 + 1?")).toBeTruthy()
    expect(screen.getByText("1 + 1 equals 2")).toBeTruthy()
    expect(screen.getByText("Selected")).toBeTruthy()

    // Close dialog by pressing Escape
    fireEvent.keyDown(document, { key: "Escape" })

    // Remove Alice with reason
    fireEvent.click(screen.getByRole("button", { name: /^Remove$/i }))
    fireEvent.change(screen.getByLabelText("Removal reason"), {
      target: { value: "Left exam screen" },
    })
    fireEvent.click(screen.getByRole("button", { name: /Confirm Remove/i }))
    await waitFor(() => {
      expect(mockRemoveCandidate).toHaveBeenCalledWith("assess-1", "att-1", "Left exam screen")
    })

    // Reset Bob displays previous termination reason
    const resetButtons = screen.getAllByRole("button", { name: /^Reset$/i })
    fireEvent.click(resetButtons[1])
    expect(await screen.findByText("Tab switching")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /Confirm Reset/i }))
    await waitFor(() => {
      expect(mockResetAttempt).toHaveBeenCalledWith("assess-1", "att-2")
    })

    // Stop assessment confirmation
    fireEvent.click(screen.getByRole("button", { name: /Stop Assessment/i }))
    fireEvent.click(screen.getByRole("button", { name: /Confirm Stop/i }))
    await waitFor(() => {
      expect(mockStopAssessment).toHaveBeenCalledWith("assess-1", 3)
    })

    // Export CSV
    fireEvent.click(screen.getByRole("button", { name: /Export CSV/i }))
    await waitFor(() => {
      expect(mockExportCsv).toHaveBeenCalledWith("assess-1", {
        status: "ALL",
        search: "",
      })
    })
    createObjectUrlSpy.mockRestore()
    revokeObjectUrlSpy.mockRestore()
  })

  it("disables Reset once the assessment window has ended", async () => {
    mockListAttempts.mockResolvedValue({
      items: [
        {
          attemptId: "att-1",
          assessmentId: "assess-1",
          userId: "u-1",
          candidateEmail: "alice@example.com",
          candidateName: "Alice",
          attemptNumber: 1,
          status: "SUBMITTED",
          startedAt: "2026-12-30T10:00:00Z",
          deadlineAt: "2026-12-30T10:45:00Z",
          submittedAt: "2026-12-30T10:30:00Z",
          finalizedAt: "2026-12-30T10:30:00Z",
          terminatedAt: null,
          terminatedBy: null,
          terminationReason: null,
          resetAt: null,
          resetBy: null,
          score: 4,
          maxScore: 5,
        },
      ],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      hasNext: false,
      hasPrevious: false,
      notStartedCount: 0,
      inProgressCount: 0,
      submittedCount: 1,
      expiredCount: 0,
      stoppedCount: 0,
      terminatedCount: 0,
      resetCount: 0,
    })

    renderWithQuery(
      <AssessmentAttemptsPanel
        assessment={makeAssessment({
          windowState: "ENDED",
          endsAt: "2026-12-30T18:00:00Z",
        })}
      />,
    )

    expect(await screen.findByText("Alice")).toBeTruthy()
    const resetBtn = screen.getByRole("button", { name: /^Reset$/i }) as HTMLButtonElement
    expect(resetBtn.disabled).toBe(true)
  })
})
