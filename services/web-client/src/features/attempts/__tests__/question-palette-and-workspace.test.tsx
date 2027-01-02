import type { ReactNode } from "react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from "@testing-library/react"
import { afterEach, describe, expect, it, vi } from "vitest"
import type { AttemptSessionResponse } from "@/features/attempts/types/attempt"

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
  useNavigate: () => mockNavigate,
}))

vi.mock("@/components/ui/markdown-renderer", () => ({
  MarkdownRenderer: ({ content }: { content: string }) => (
    <div data-testid="md-renderer">{content}</div>
  ),
}))

const mockResumeAttemptApi = vi.fn()

vi.mock("@/features/attempts/api/attempts-api", () => ({
  listCandidateAssessmentsApi: vi.fn(),
  startAttemptApi: vi.fn(),
  resumeAttemptApi: (...args: unknown[]) => mockResumeAttemptApi(...args),
  saveAnswerApi: vi.fn(),
  submitAttemptApi: vi.fn(),
  getAttemptStatusApi: vi.fn(),
  getAttemptReviewApi: vi.fn(),
}))

import { QuestionPaletteSidebar } from "@/features/attempts/components/question-palette-sidebar"
import { AttemptProvider } from "@/features/attempts/context/attempt-context"
import { AttemptWorkspaceContent } from "@/routes/attempts/$attemptId.index"

function renderWithQuery(ui: ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>{ui}</QueryClientProvider>,
  )
}

function makeThreeQuestionSession(
  overrides?: Partial<AttemptSessionResponse>,
): AttemptSessionResponse {
  const now = Date.now()
  return {
    attemptId: "att-1",
    assessmentId: "assess-1",
    title: "Algorithms Round",
    description: null,
    instructionsMarkdown: null,
    durationMinutes: 45,
    startsAt: new Date(now - 60_000).toISOString(),
    endsAt: new Date(now + 3_600_000).toISOString(),
    startedAt: new Date(now - 30_000).toISOString(),
    deadlineAt: new Date(now + 240_000).toISOString(),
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
          negativeMarks: 0,
          promptMarkdown: "First Question",
          difficulty: "EASY",
          selectionMode: "SINGLE",
          options: [
            { optionSnapshotId: "o-1a", optionOrder: 0, labelMarkdown: "A1" },
          ],
        },
        {
          questionSnapshotId: "q-2",
          questionOrder: 1,
          questionType: "MCQ",
          marks: 3,
          negativeMarks: 0,
          promptMarkdown: "Second Question",
          difficulty: "MEDIUM",
          selectionMode: "MULTI",
          options: [
            { optionSnapshotId: "o-2a", optionOrder: 0, labelMarkdown: "B1" },
          ],
        },
        {
          questionSnapshotId: "q-3",
          questionOrder: 2,
          questionType: "MCQ",
          marks: 5,
          negativeMarks: 1,
          promptMarkdown: "Third Question",
          difficulty: "HARD",
          selectionMode: "SINGLE",
          options: [
            { optionSnapshotId: "o-3a", optionOrder: 0, labelMarkdown: "C1" },
          ],
        },
      ],
    },
    answers: [
      {
        questionSnapshotId: "q-2",
        questionType: "MCQ",
        answerPayload: { selectedOptionIds: ["o-2a"] },
        clientSeq: 1,
      },
    ],
    ...overrides,
  }
}

describe("QuestionPaletteSidebar & HackerRank-style Attempt Workspace", () => {
  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
    mockRouteSearch = { q: 1 }
    mockRouteParams = { attemptId: "att-1" }
  })

  it("supports grid and list layouts, displays Answered/Remaining stats, and selects questions", () => {
    const onSelectQuestion = vi.fn()
    const items = [
      { id: "q-1", number: 1, answered: false, marks: 2 },
      { id: "q-2", number: 2, answered: true, marks: 3 },
      { id: "q-3", number: 3, answered: false, marks: 5 },
    ]

    const { rerender } = render(
      <QuestionPaletteSidebar
        items={items}
        currentIndex={0}
        onSelectQuestion={onSelectQuestion}
        layout="grid"
        columns={5}
        showStats={true}
      />,
    )

    expect(screen.getByText("1 answered")).toBeTruthy()
    expect(screen.getByText("2 remaining")).toBeTruthy()
    const q1 = screen.getByRole("button", { name: /Question 1, Current/i })
    expect(q1.getAttribute("aria-current")).toBe("step")
    const q2 = screen.getByRole("button", { name: /Question 2, Answered/i })
    expect(screen.getByRole("button", { name: /Question 3, Unanswered/i })).toBeTruthy()

    const listContainer = q1.parentElement
    expect(listContainer?.className).toContain("grid-cols-5")

    fireEvent.click(q2)
    expect(onSelectQuestion).toHaveBeenCalledWith(2)

    rerender(
      <QuestionPaletteSidebar
        items={items}
        currentIndex={1}
        onSelectQuestion={onSelectQuestion}
        layout="list"
        showStats={false}
      />,
    )

    expect(screen.queryByText("1 answered")).toBeNull()
    expect(screen.getByText(/Question 3/i)).toBeTruthy()
    expect(screen.getByRole("button", { name: /Question 2, Current/i })).toBeTruthy()
  })

  it("renders left sidebar palette, slim top alert strip, single Submit in header, and mobile sheet drawer", async () => {
    mockResumeAttemptApi.mockResolvedValue(makeThreeQuestionSession())

    renderWithQuery(
      <AttemptProvider attemptId="att-1">
        <AttemptWorkspaceContent attemptId="att-1" />
      </AttemptProvider>,
    )

    expect(await screen.findByText("First Question")).toBeTruthy()

    // Distraction-free header holds the only Submit button
    expect(screen.getAllByRole("button", { name: /^Submit$/i })).toHaveLength(1)

    // Slim warning strip rendered for < 5 min deadline
    expect(screen.getByText("Less than 5 minutes remaining")).toBeTruthy()

    // Left sidebar shows Current, Answered, Unanswered states and navigates via ?q=
    const q3Btn = screen.getByRole("button", {
      name: /Question 3, Unanswered/i,
    })
    fireEvent.click(q3Btn)
    await waitFor(() => {
      expect(mockNavigate).toHaveBeenCalledWith({
        to: "/attempts/$attemptId",
        params: { attemptId: "att-1" },
        search: { q: 3 },
        replace: true,
      })
    })

    // Mobile palette trigger opens Sheet and closes when a question is selected
    const mobileTrigger = screen.getByRole("button", {
      name: /Questions \(1\/3\)/i,
    })
    fireEvent.click(mobileTrigger)
    const drawer = await screen.findByRole("dialog")
    const drawerQ2Btn = within(drawer).getByRole("button", {
      name: /Question 2, Answered/i,
    })
    fireEvent.click(drawerQ2Btn)
    await waitFor(() => {
      expect(mockNavigate).toHaveBeenCalledWith({
        to: "/attempts/$attemptId",
        params: { attemptId: "att-1" },
        search: { q: 2 },
        replace: true,
      })
    })
  })
})
