import { AxiosError, AxiosHeaders } from "axios"
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest"
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react"
import { ThemeProvider } from "@/components/theme-provider"
import { AssessmentForm } from "@/features/assessments/components/assessment-form"
import type {
  AssessmentActionInput,
  AssessmentDetail,
  CreateAssessmentInput,
  ReplaceAssessmentQuestionsInput,
  UpdateAssessmentInput,
} from "@/features/assessments/types/assessment"
import type { ListMcqsParams, McqPage, McqSummary } from "@/features/mcqs/types/mcq"
import type { TopicNode } from "@/features/topics/types/topic"
import { API_ERROR_CODES } from "@/lib/api-error"

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const mockCreateAssessment = vi.fn<
  (input: CreateAssessmentInput) => Promise<AssessmentDetail>
>()
const mockUpdateAssessment = vi.fn<
  (vars: {
    assessmentId: string
    input: UpdateAssessmentInput
  }) => Promise<AssessmentDetail>
>()
const mockReplaceQuestions = vi.fn<
  (vars: {
    assessmentId: string
    input: ReplaceAssessmentQuestionsInput
  }) => Promise<AssessmentDetail>
>()
const mockPublishAssessment = vi.fn<
  (vars: {
    assessmentId: string
    input: AssessmentActionInput
  }) => Promise<AssessmentDetail>
>()

interface CapturedBlockerOpts {
  shouldBlockFn: () => boolean
  enableBeforeUnload: () => boolean
}

let capturedBlockerOpts: CapturedBlockerOpts | null = null

vi.mock("@tanstack/react-router", async () => {
  const actual = await vi.importActual<typeof import("@tanstack/react-router")>(
    "@tanstack/react-router",
  )
  return {
    ...actual,
    useBlocker: (opts: CapturedBlockerOpts) => {
      capturedBlockerOpts = opts
      return { status: "idle" as const, proceed: undefined, reset: undefined }
    },
  }
})

vi.mock("@/features/assessments/hooks/use-assessments-queries", () => ({
  useCreateAssessmentMutation: () => ({
    mutateAsync: mockCreateAssessment,
    isPending: false,
  }),
  useUpdateAssessmentMutation: () => ({
    mutateAsync: mockUpdateAssessment,
    isPending: false,
  }),
  useReplaceAssessmentQuestionsMutation: () => ({
    mutateAsync: mockReplaceQuestions,
    isPending: false,
  }),
  usePublishAssessmentMutation: () => ({
    mutateAsync: mockPublishAssessment,
    isPending: false,
  }),
}))

const mockUseMcqsQuery = vi.fn<(params: ListMcqsParams) => {
  data: McqPage | undefined
  isPending: boolean
  isError: boolean
  error: unknown
  refetch: () => void
}>()

vi.mock("@/features/mcqs/hooks/use-mcqs-queries", () => ({
  useMcqsQuery: (params: ListMcqsParams) => mockUseMcqsQuery(params),
}))

const TOPIC_1_ID = "11111111-1111-4111-8111-111111111111"
const TOPIC_2_ID = "22222222-2222-4222-8222-222222222222"

const SAMPLE_TOPICS: TopicNode[] = [
  {
    id: TOPIC_1_ID,
    name: "Aptitude",
    slug: "aptitude",
    description: null,
    parentId: null,
    depth: 0,
    displayOrder: 0,
    lockVersion: 0,
    createdBy: null,
    createdAt: "2026-12-29T00:00:00Z",
    updatedAt: "2026-12-29T00:00:00Z",
    children: [],
  },
  {
    id: TOPIC_2_ID,
    name: "Reasoning",
    slug: "reasoning",
    description: null,
    parentId: null,
    depth: 0,
    displayOrder: 1,
    lockVersion: 0,
    createdBy: null,
    createdAt: "2026-12-29T00:00:00Z",
    updatedAt: "2026-12-29T00:00:00Z",
    children: [],
  },
]

vi.mock("@/features/topics/hooks/use-topics-queries", () => ({
  useTopicsQuery: () => ({
    data: { roots: SAMPLE_TOPICS, flat: SAMPLE_TOPICS },
    isPending: false,
    isError: false,
  }),
}))

const MCQ_1: McqSummary = {
  id: "aaaa1111-1111-4111-8111-111111111111",
  topicId: TOPIC_1_ID,
  topicName: "Aptitude",
  promptMarkdown: "Existing question in draft",
  difficulty: "EASY",
  selectionMode: "SINGLE",
  status: "PUBLISHED",
  optionCount: 4,
  lockVersion: 0,
  usedInPublishedAssessment: false,
  createdAt: "2026-12-29T00:00:00Z",
  updatedAt: "2026-12-29T00:00:00Z",
}

const MCQ_2: McqSummary = {
  id: "bbbb2222-2222-4222-8222-222222222222",
  topicId: TOPIC_1_ID,
  topicName: "Aptitude",
  promptMarkdown: "Page 1 published MCQ",
  difficulty: "MEDIUM",
  selectionMode: "SINGLE",
  status: "PUBLISHED",
  optionCount: 4,
  lockVersion: 0,
  usedInPublishedAssessment: false,
  createdAt: "2026-12-29T00:00:00Z",
  updatedAt: "2026-12-29T00:00:00Z",
}

const MCQ_3: McqSummary = {
  id: "cccc3333-3333-4333-8333-333333333333",
  topicId: TOPIC_2_ID,
  topicName: "Reasoning",
  promptMarkdown: "Filtered reasoning MCQ",
  difficulty: "HARD",
  selectionMode: "MULTI",
  status: "PUBLISHED",
  optionCount: 4,
  lockVersion: 0,
  usedInPublishedAssessment: false,
  createdAt: "2026-12-29T00:00:00Z",
  updatedAt: "2026-12-29T00:00:00Z",
}

function makeDraftDetail(overrides?: Partial<AssessmentDetail>): AssessmentDetail {
  return {
    id: "assess-1",
    title: "Initial Draft Title",
    description: "Initial desc",
    instructionsMarkdown: "Follow rules",
    status: "DRAFT",
    windowState: "UNSCHEDULED",
    durationMinutes: 45,
    startsAt: null,
    endsAt: null,
    publishedAt: null,
    archivedAt: null,
    lockVersion: 3,
    hasUnpublishedQuestions: false,
    totalMarks: 2,
    questions: [
      {
        id: "aq-1",
        sourceMcqId: MCQ_1.id,
        questionOrder: 0,
        marks: 2,
        negativeMarks: 0,
        promptMarkdown: MCQ_1.promptMarkdown,
        explanationMarkdown: null,
        difficulty: "EASY",
        selectionMode: "SINGLE",
        sourceMcqStatus: "PUBLISHED",
        unpublishedWarning: false,
        options: [],
      },
    ],
    createdBy: null,
    createdAt: "2026-12-29T00:00:00Z",
    updatedAt: "2026-12-29T00:00:00Z",
    ...overrides,
  }
}

function makeAxiosError(status: number, code: string, message: string): AxiosError {
  return new AxiosError("Error", "ERR_BAD_REQUEST", undefined, undefined, {
    status,
    statusText: "Error",
    headers: new AxiosHeaders(),
    config: { headers: new AxiosHeaders() },
    data: {
      status,
      error: "Error",
      code,
      message,
      path: "/assessments/assess-1",
      timestamp: "2026-12-30T00:00:00Z",
    },
  })
}

function renderWithTheme(ui: React.ReactElement) {
  return render(
    <ThemeProvider defaultTheme="light" storageKey="test-theme">
      {ui}
    </ThemeProvider>,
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

beforeEach(() => {
  capturedBlockerOpts = null
  mockUseMcqsQuery.mockImplementation((params) => {
    // Verify picker always restricts to PUBLISHED
    if (params.topicId === TOPIC_2_ID) {
      return {
        data: {
          items: [MCQ_3],
          page: 0,
          size: 10,
          totalElements: 1,
          totalPages: 1,
          hasNext: false,
          hasPrevious: false,
        },
        isPending: false,
        isError: false,
        error: null,
        refetch: vi.fn(),
      }
    }
    if (params.page === 1) {
      return {
        data: {
          items: [MCQ_3],
          page: 1,
          size: 10,
          totalElements: 3,
          totalPages: 2,
          hasNext: false,
          hasPrevious: true,
        },
        isPending: false,
        isError: false,
        error: null,
        refetch: vi.fn(),
      }
    }
    return {
      data: {
        items: [MCQ_1, MCQ_2],
        page: 0,
        size: 10,
        totalElements: 3,
        totalPages: 2,
        hasNext: true,
        hasPrevious: false,
      },
      isPending: false,
      isError: false,
      error: null,
      refetch: vi.fn(),
    }
  })
})

afterEach(() => {
  cleanup()
  vi.resetAllMocks()
})

describe("AssessmentForm", () => {
  it("preserves question edits and uses updated lockVersion when details save succeeds but questions fail", async () => {
    const initial = makeDraftDetail({ lockVersion: 3 })
    const afterDetails = makeDraftDetail({
      title: "Updated Draft Title",
      lockVersion: 4,
    })
    const afterQuestions = makeDraftDetail({
      title: "Updated Draft Title",
      lockVersion: 5,
      totalMarks: 5,
      questions: [
        {
          id: "aq-1",
          sourceMcqId: MCQ_1.id,
          questionOrder: 0,
          marks: 5,
          negativeMarks: 0,
          promptMarkdown: MCQ_1.promptMarkdown,
          explanationMarkdown: null,
          difficulty: "EASY",
          selectionMode: "SINGLE",
          sourceMcqStatus: "PUBLISHED",
          unpublishedWarning: false,
          options: [],
        },
      ],
    })

    mockUpdateAssessment.mockResolvedValueOnce(afterDetails)
    mockReplaceQuestions
      .mockRejectedValueOnce(
        makeAxiosError(
          409,
          API_ERROR_CODES.MCQ_NOT_PUBLISHED,
          "All questions must be published",
        ),
      )
      .mockResolvedValueOnce(afterQuestions)

    const onSuccess = vi.fn()
    renderWithTheme(
      <AssessmentForm mode="edit" initialAssessment={initial} onSuccess={onSuccess} />,
    )

    // Edit title AND change marks on Q1
    fireEvent.change(screen.getByLabelText(/Title/i), {
      target: { value: "Updated Draft Title" },
    })
    const marksInput = screen.getByLabelText(/Marks \*/i) as HTMLInputElement
    fireEvent.change(marksInput, { target: { value: "5" } })

    fireEvent.click(screen.getByRole("button", { name: /^Save draft$/i }))

    await waitFor(() => {
      expect(
        screen.getByText(/Details saved cleanly and version updated/i),
      ).toBeTruthy()
      expect(screen.getByText(/All questions must be published/i)).toBeTruthy()
    })

    expect(mockUpdateAssessment).toHaveBeenCalledTimes(1)
    expect(mockUpdateAssessment).toHaveBeenCalledWith({
      assessmentId: "assess-1",
      input: expect.objectContaining({
        title: "Updated Draft Title",
        lockVersion: 3,
      }),
    })
    expect(mockReplaceQuestions).toHaveBeenNthCalledWith(1, {
      assessmentId: "assess-1",
      input: {
        lockVersion: 4,
        questions: [{ mcqId: MCQ_1.id, marks: 5, negativeMarks: 0 }],
      },
    })
    // Edited question marks value is preserved and dirty blocker stays active
    expect((screen.getByLabelText(/Marks \*/i) as HTMLInputElement).value).toBe("5")
    expect(capturedBlockerOpts?.shouldBlockFn()).toBe(true)

    // Retry Save draft -> details NOT re-PUT; replaceQuestions uses updated lockVersion=4
    fireEvent.click(screen.getByRole("button", { name: /^Save draft$/i }))

    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledWith(afterQuestions)
    })
    expect(mockUpdateAssessment).toHaveBeenCalledTimes(1)
    expect(mockReplaceQuestions).toHaveBeenNthCalledWith(2, {
      assessmentId: "assess-1",
      input: {
        lockVersion: 4,
        questions: [{ mcqId: MCQ_1.id, marks: 5, negativeMarks: 0 }],
      },
    })
    expect(capturedBlockerOpts?.shouldBlockFn()).toBe(false)
  })

  it("picks only published MCQs, retains selections across pages/filters, and prevents duplicates", async () => {
    const initial = makeDraftDetail()
    renderWithTheme(<AssessmentForm mode="edit" initialAssessment={initial} />)

    fireEvent.click(screen.getByRole("button", { name: /Add MCQs/i }))

    await waitFor(() => {
      expect(screen.getByText("Pick Published MCQs")).toBeTruthy()
    })

    // Query locked to status: "PUBLISHED"
    expect(mockUseMcqsQuery).toHaveBeenCalledWith(
      expect.objectContaining({ status: "PUBLISHED", page: 0 }),
    )

    // Already-added MCQ_1 checkbox is disabled so duplicates cannot be added
    const existingCheckbox = screen.getByRole("checkbox", {
      name: /Select MCQ Existing question in draft/i,
    })
    expect(existingCheckbox.getAttribute("aria-disabled")).toBe("true")
    fireEvent.click(existingCheckbox)
    expect(screen.queryByRole("button", { name: /Add selected \(1\)/i })).toBeNull()
    expect(screen.getByText("Already added")).toBeTruthy()

    // Select MCQ_2 on page 1
    fireEvent.click(
      screen.getByRole("checkbox", {
        name: /Select MCQ Page 1 published MCQ/i,
      }),
    )
    expect(screen.getByRole("button", { name: /Add selected \(1\)/i })).toBeTruthy()

    // Switch to page 2 -> selection of MCQ_2 persists
    fireEvent.click(screen.getByRole("button", { name: /Next/i }))
    await waitFor(() => {
      expect(screen.getByText("Filtered reasoning MCQ")).toBeTruthy()
    })

    // Filter by topic Reasoning -> selection still persists, add MCQ_3
    fireEvent.click(screen.getByRole("combobox", { name: /Filter by topic/i }))
    const reasoningOption = await screen.findByRole("option", { name: "Reasoning" })
    fireEvent.pointerDown(reasoningOption)
    fireEvent.mouseDown(reasoningOption)
    fireEvent.click(reasoningOption)
    await waitFor(() => {
      expect(mockUseMcqsQuery).toHaveBeenLastCalledWith(
        expect.objectContaining({
          status: "PUBLISHED",
          topicId: TOPIC_2_ID,
          page: 0,
        }),
      )
    })

    fireEvent.click(
      screen.getByRole("checkbox", {
        name: /Select MCQ Filtered reasoning MCQ/i,
      }),
    )
    const addBtn = screen.getByRole("button", { name: /Add selected \(2\)/i })
    fireEvent.click(addBtn)

    await waitFor(() => {
      expect(screen.queryByText("Pick Published MCQs")).toBeNull()
    })

    // All 3 unique MCQs are now in the draft editor
    expect(screen.getByText("3 questions")).toBeTruthy()
    expect(screen.getByText("Total marks: 4")).toBeTruthy()
  })

  it("reorders questions with Up/Down, updates total marks, and flags non-published MCQs", async () => {
    const draftWithNonPublished = makeDraftDetail({
      hasUnpublishedQuestions: true,
      totalMarks: 5.5,
      questions: [
        {
          id: "aq-1",
          sourceMcqId: MCQ_1.id,
          questionOrder: 0,
          marks: 2,
          negativeMarks: 0.5,
          promptMarkdown: "Draft status prompt",
          explanationMarkdown: null,
          difficulty: "EASY",
          selectionMode: "SINGLE",
          sourceMcqStatus: "DRAFT",
          unpublishedWarning: true,
          options: [],
        },
        {
          id: "aq-2",
          sourceMcqId: MCQ_2.id,
          questionOrder: 1,
          marks: 3.5,
          negativeMarks: 0,
          promptMarkdown: "Archived status prompt",
          explanationMarkdown: null,
          difficulty: "HARD",
          selectionMode: "MULTI",
          sourceMcqStatus: "ARCHIVED",
          unpublishedWarning: true,
          options: [],
        },
      ],
    })

    mockReplaceQuestions.mockResolvedValueOnce(draftWithNonPublished)

    renderWithTheme(
      <AssessmentForm mode="edit" initialAssessment={draftWithNonPublished} />,
    )

    expect(screen.getByText("Non-published questions in draft")).toBeTruthy()
    expect(screen.getByText("DRAFT MCQ")).toBeTruthy()
    expect(screen.getByText("ARCHIVED MCQ")).toBeTruthy()
    expect(screen.getByText("Total marks: 5.5")).toBeTruthy()

    // Move question 2 up -> order swaps to [MCQ_2, MCQ_1]
    fireEvent.click(screen.getByRole("button", { name: "Move question 2 up" }))
    fireEvent.click(screen.getByRole("button", { name: /^Save draft$/i }))

    await waitFor(() => {
      expect(mockReplaceQuestions).toHaveBeenCalledWith({
        assessmentId: "assess-1",
        input: {
          lockVersion: 3,
          questions: [
            { mcqId: MCQ_2.id, marks: 3.5, negativeMarks: 0 },
            { mcqId: MCQ_1.id, marks: 2, negativeMarks: 0.5 },
          ],
        },
      })
    })
  })

  it("warns before navigation when dirty and warns before conflict reload discards edits", async () => {
    const initial = makeDraftDetail()
    const onReloadLatest = vi.fn().mockResolvedValue(undefined)
    mockUpdateAssessment.mockRejectedValueOnce(
      makeAxiosError(
        409,
        API_ERROR_CODES.OPTIMISTIC_LOCK_CONFLICT,
        "Assessment was modified elsewhere.",
      ),
    )

    renderWithTheme(
      <AssessmentForm
        mode="edit"
        initialAssessment={initial}
        onReloadLatest={onReloadLatest}
      />,
    )

    expect(capturedBlockerOpts?.shouldBlockFn()).toBe(false)

    fireEvent.change(screen.getByLabelText(/Title/i), {
      target: { value: "Conflicting Edit" },
    })
    expect(capturedBlockerOpts?.shouldBlockFn()).toBe(true)

    fireEvent.click(screen.getByRole("button", { name: /^Save draft$/i }))

    await waitFor(() => {
      expect(screen.getByText("Edit conflict detected")).toBeTruthy()
    })

    // Clicking reload while edits are unsaved shows confirmation dialog first
    fireEvent.click(
      screen.getByRole("button", { name: /Reload latest assessment/i }),
    )
    expect(screen.getByText("Discard unsaved edits and reload?")).toBeTruthy()
    expect(onReloadLatest).not.toHaveBeenCalled()

    // Confirming triggers reload
    fireEvent.click(screen.getByRole("button", { name: /Discard edits & reload/i }))
    await waitFor(() => {
      expect(onReloadLatest).toHaveBeenCalledTimes(1)
    })
  })

  it("uses the browser time zone and does not shift schedule times across save and reopen", async () => {
    mockCreateAssessment.mockImplementationOnce(async (input) => {
      return makeDraftDetail({
        id: "assess-new",
        title: input.title,
        durationMinutes: input.durationMinutes,
        startsAt: input.startsAt ?? null,
        endsAt: input.endsAt ?? null,
        lockVersion: 0,
        questions: [],
      })
    })

    const { unmount } = renderWithTheme(<AssessmentForm mode="create" />)

    // Shows active browser time zone
    expect(screen.getByText(/Browser time zone:/i)).toBeTruthy()

    fireEvent.change(screen.getByLabelText(/Title/i), {
      target: { value: "Scheduled Exam" },
    })
    // Pick calendar dates via popover + change time inputs
    fireEvent.click(screen.getByRole("button", { name: /Start time date/i }))
    const startDayBtn = screen
      .getAllByRole("button")
      .find((b) => b.dataset.day && !b.hasAttribute("disabled"))
    expect(startDayBtn).toBeTruthy()
    fireEvent.click(startDayBtn!)

    const startTimeInput = screen.getByLabelText("Start time") as HTMLInputElement
    fireEvent.change(startTimeInput, { target: { value: "09:30" } })

    fireEvent.click(screen.getByRole("button", { name: /End time date/i }))
    const endDayBtn = screen
      .getAllByRole("button")
      .find((b) => b.dataset.day && !b.hasAttribute("disabled"))
    expect(endDayBtn).toBeTruthy()
    fireEvent.click(endDayBtn!)

    const endTimeInput = screen.getByLabelText("End time") as HTMLInputElement
    fireEvent.change(endTimeInput, { target: { value: "11:45" } })

    const pickedStartDate = screen
      .getByRole("button", { name: /Start time date/i })
      .textContent?.trim()
    const pickedEndDate = screen
      .getByRole("button", { name: /End time date/i })
      .textContent?.trim()

    fireEvent.click(screen.getByRole("button", { name: /^Save draft$/i }))

    await waitFor(() => {
      expect(mockCreateAssessment).toHaveBeenCalledTimes(1)
    })

    const savedPayload = mockCreateAssessment.mock.calls[0]?.[0]
    expect(savedPayload?.startsAt).toBeTruthy()
    expect(savedPayload?.endsAt).toBeTruthy()

    unmount()

    // Reopen saved draft from server ISO timestamps -> exact same date and HH:mm!
    const reopened = makeDraftDetail({
      id: "assess-new",
      title: "Scheduled Exam",
      durationMinutes: 60,
      startsAt: savedPayload?.startsAt ?? null,
      endsAt: savedPayload?.endsAt ?? null,
      questions: [],
    })

    renderWithTheme(<AssessmentForm mode="edit" initialAssessment={reopened} />)

    expect(
      (screen.getByLabelText("Start time") as HTMLInputElement).value,
    ).toBe("09:30")
    expect(
      (screen.getByLabelText("End time") as HTMLInputElement).value,
    ).toBe("11:45")
    expect(
      screen.getByRole("button", { name: /Start time date/i }).textContent?.trim(),
    ).toBe(pickedStartDate)
    expect(
      screen.getByRole("button", { name: /End time date/i }).textContent?.trim(),
    ).toBe(pickedEndDate)
  })

  it("shows pre-publish checklist, disables publish while unsaved changes exist, and publishes when clean", async () => {
    const futureStart = new Date(Date.now() + 2 * 60 * 60_000).toISOString()
    const futureEnd = new Date(Date.now() + 4 * 60 * 60_000).toISOString()
    const readyDraft = makeDraftDetail({
      startsAt: futureStart,
      endsAt: futureEnd,
      durationMinutes: 45,
      lockVersion: 3,
    })
    const updatedDraft = makeDraftDetail({
      title: "Renamed Ready Exam",
      startsAt: futureStart,
      endsAt: futureEnd,
      durationMinutes: 45,
      lockVersion: 4,
    })
    const publishedResult = makeDraftDetail({
      title: "Renamed Ready Exam",
      status: "PUBLISHED",
      startsAt: futureStart,
      endsAt: futureEnd,
      durationMinutes: 45,
      lockVersion: 5,
    })

    mockUpdateAssessment.mockResolvedValueOnce(updatedDraft)
    mockPublishAssessment.mockResolvedValueOnce(publishedResult)
    const onPublished = vi.fn()

    renderWithTheme(
      <AssessmentForm
        mode="edit"
        initialAssessment={readyDraft}
        onPublished={onPublished}
      />,
    )

    expect(screen.getByText("Ready to publish")).toBeTruthy()
    const publishBtn = screen.getByRole("button", {
      name: /^Publish assessment$/i,
    }) as HTMLButtonElement
    expect(publishBtn.disabled).toBe(false)

    // Making an unsaved edit disables Publish and flags unsaved changes in checklist
    fireEvent.change(screen.getByLabelText(/Title/i), {
      target: { value: "Renamed Ready Exam" },
    })
    expect(
      (
        screen.getByRole("button", {
          name: /^Publish assessment$/i,
        }) as HTMLButtonElement
      ).disabled,
    ).toBe(true)
    expect(screen.getByText(/Unsaved draft changes/i)).toBeTruthy()

    // Saving draft re-enables Publish with new lockVersion=4
    fireEvent.click(screen.getByRole("button", { name: /^Save draft$/i }))
    await waitFor(() => {
      expect(
        (
          screen.getByRole("button", {
            name: /^Publish assessment$/i,
          }) as HTMLButtonElement
        ).disabled,
      ).toBe(false)
    })

    // Confirm publish dialog
    fireEvent.click(
      screen.getByRole("button", { name: /^Publish assessment$/i }),
    )
    expect(screen.getByText("Publish assessment?")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Confirm publish$/i }))

    await waitFor(() => {
      expect(mockPublishAssessment).toHaveBeenCalledWith({
        assessmentId: "assess-1",
        input: { lockVersion: 4 },
      })
      expect(onPublished).toHaveBeenCalledWith(publishedResult)
    })
  })

  it("shows clear publish rejection errors and names specific non-published questions", async () => {
    const futureStart = new Date(Date.now() + 2 * 60 * 60_000).toISOString()
    const futureEnd = new Date(Date.now() + 4 * 60 * 60_000).toISOString()

    // Draft with Q1 DRAFT and Q2 PUBLISHED
    const blockedDraft = makeDraftDetail({
      startsAt: futureStart,
      endsAt: futureEnd,
      hasUnpublishedQuestions: true,
      questions: [
        {
          id: "aq-1",
          sourceMcqId: MCQ_1.id,
          questionOrder: 0,
          marks: 2,
          negativeMarks: 0,
          promptMarkdown: "Draft fraction question",
          explanationMarkdown: null,
          difficulty: "EASY",
          selectionMode: "SINGLE",
          sourceMcqStatus: "DRAFT",
          unpublishedWarning: true,
          options: [],
        },
        {
          id: "aq-2",
          sourceMcqId: MCQ_2.id,
          questionOrder: 1,
          marks: 2,
          negativeMarks: 0,
          promptMarkdown: "Published geometry question",
          explanationMarkdown: null,
          difficulty: "MEDIUM",
          selectionMode: "SINGLE",
          sourceMcqStatus: "PUBLISHED",
          unpublishedWarning: false,
          options: [],
        },
      ],
    })

    mockPublishAssessment
      .mockRejectedValueOnce(
        makeAxiosError(
          409,
          API_ERROR_CODES.MCQ_NOT_PUBLISHED,
          "All questions in an assessment must be published before publishing the assessment",
        ),
      )
      .mockRejectedValueOnce(
        makeAxiosError(
          400,
          API_ERROR_CODES.BAD_REQUEST,
          "Start time and end time are required before publishing",
        ),
      )

    const onReloadLatest = vi.fn().mockResolvedValue(undefined)
    renderWithTheme(
      <AssessmentForm
        mode="edit"
        initialAssessment={blockedDraft}
        onReloadLatest={onReloadLatest}
      />,
    )

    // Pre-publish checklist calls out Q1 explicitly
    expect(screen.getByText(/Publish blocked by non-published MCQs/i)).toBeTruthy()
    expect(screen.getByText("Draft fraction question")).toBeTruthy()

    // Attempt publish -> 409 MCQ_NOT_PUBLISHED surfaces exact Q1 (DRAFT) reference + reload button
    fireEvent.click(
      screen.getByRole("button", { name: /^Publish assessment$/i }),
    )
    fireEvent.click(screen.getByRole("button", { name: /^Confirm publish$/i }))

    await waitFor(() => {
      expect(screen.getByText("Publish failed")).toBeTruthy()
      expect(screen.getByText(/Non-published: Q1 \(DRAFT\)\./i)).toBeTruthy()
    })
    expect(
      screen.getByRole("button", { name: /Reload latest assessment/i }),
    ).toBeTruthy()

    // Attempt publish again -> 400 BAD_REQUEST surfaces clear schedule error message
    fireEvent.click(
      screen.getByRole("button", { name: /^Publish assessment$/i }),
    )
    fireEvent.click(screen.getByRole("button", { name: /^Confirm publish$/i }))

    await waitFor(() => {
      expect(
        screen.getByText(
          "Start time and end time are required before publishing",
        ),
      ).toBeTruthy()
    })
  })

  it("warns in draft edit mode when retained active invitations must be resent after republishing", () => {
    const draftWithInvites = makeDraftDetail({
      activeInvitationCount: 2,
      questions: [],
    })

    renderWithTheme(
      <AssessmentForm mode="edit" initialAssessment={draftWithInvites} />,
    )

    expect(
      screen.getByText("2 active invitations retained in draft"),
    ).toBeTruthy()
    expect(
      screen.getByText(
        /After republishing, remember to resend invitations from the assessment view\./i,
      ),
    ).toBeTruthy()
  })

  it("defaults Result Release Policy to After Assessment Closes, validates SCHEDULED_AT >= endsAt, and submits selected policy", async () => {
    mockCreateAssessment.mockImplementation(async (input) =>
      makeDraftDetail({
        id: "assess-policy-new",
        title: input.title,
        durationMinutes: input.durationMinutes,
        startsAt: input.startsAt ?? null,
        endsAt: input.endsAt ?? null,
        resultReleasePolicy: input.resultReleasePolicy ?? "AFTER_WINDOW_ENDS",
        resultsReleaseAt: input.resultsReleaseAt ?? null,
        resultsReleasedAt: null,
        questions: [],
        lockVersion: 0,
      }),
    )

    renderWithTheme(<AssessmentForm mode="create" />)

    // Default policy is After Assessment Closes
    const afterClosesRadio = screen.getByRole("radio", {
      name: /After Assessment Closes/i,
    })
    expect(afterClosesRadio.getAttribute("aria-checked")).toBe("true")

    fireEvent.change(screen.getByLabelText(/^Title/i), {
      target: { value: "Policy Draft Exam" },
    })

    // Set schedule window on today's date: 09:00 to 11:00
    fireEvent.change(screen.getByLabelText("Start time"), {
      target: { value: "09:00" },
    })
    fireEvent.change(screen.getByLabelText("End time"), {
      target: { value: "11:00" },
    })

    // Select Custom Date & Time without setting reveal timestamp -> inline validation blocks submit
    fireEvent.click(
      screen.getByRole("radio", { name: /Custom Date & Time/i }),
    )
    fireEvent.click(screen.getByRole("button", { name: /Save draft/i }))

    await waitFor(() => {
      expect(
        screen.getByText(/Result release time is required/i),
      ).toBeTruthy()
    })
    expect(mockCreateAssessment).not.toHaveBeenCalled()

    // Set reveal timestamp earlier than endsAt (10:00 < 11:00) -> inline validation blocks submit
    fireEvent.change(screen.getByLabelText("Result release time"), {
      target: { value: "10:00" },
    })
    fireEvent.click(screen.getByRole("button", { name: /Save draft/i }))

    await waitFor(() => {
      expect(
        screen.getByText(/must not be earlier than end time/i),
      ).toBeTruthy()
    })
    expect(mockCreateAssessment).not.toHaveBeenCalled()

    // Fix reveal timestamp to 13:00 (>= 11:00) -> submits SCHEDULED_AT + resultsReleaseAt
    fireEvent.change(screen.getByLabelText("Result release time"), {
      target: { value: "13:00" },
    })
    fireEvent.click(screen.getByRole("button", { name: /Save draft/i }))

    await waitFor(() => {
      expect(mockCreateAssessment).toHaveBeenCalledTimes(1)
    })
    const firstCall = mockCreateAssessment.mock.calls[0]?.[0]
    expect(firstCall?.resultReleasePolicy).toBe("SCHEDULED_AT")
    expect(firstCall?.resultsReleaseAt).toBeTruthy()
    expect(Date.parse(firstCall!.resultsReleaseAt!)).toBeGreaterThan(
      Date.parse(firstCall!.endsAt!),
    )
  })
})
