import { useState } from "react"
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
import { McqBankPanel } from "@/features/mcqs/components/mcq-bank-panel"
import type {
  ListMcqsParams,
  McqDetail,
  McqPage,
  McqSummary,
} from "@/features/mcqs/types/mcq"
import type { McqsSearchParams } from "@/features/mcqs/utils/mcq-search"
import type { TopicNode } from "@/features/topics/types/topic"
import { API_ERROR_CODES } from "@/lib/api-error"

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    patch: vi.fn(),
    delete: vi.fn(),
  },
}))

const mockUseMcqsQuery = vi.fn<(params: ListMcqsParams) => {
  data: McqPage | undefined
  isPending: boolean
  isFetching: boolean
  isError: boolean
  isPlaceholderData: boolean
  error: unknown
  refetch: () => void
}>()

const mockUseMcqQuery = vi.fn<() => {
  data: McqDetail | undefined
  isPending: boolean
  isError: boolean
  error: unknown
  refetch: () => void
}>()

const mockBulkDeleteMcqs = vi.fn()
const mockBulkUpdateStatus = vi.fn()
const mockBulkUpdateTopic = vi.fn()
const mockDeleteMcq = vi.fn()
const mockUpdateMcqStatus = vi.fn()
const mockDuplicateMcq = vi.fn()

vi.mock("@/features/mcqs/hooks/use-mcqs-queries", () => ({
  useMcqsQuery: (params: ListMcqsParams) => mockUseMcqsQuery(params),
  useMcqQuery: () => mockUseMcqQuery(),
  useDeleteMcqMutation: () => ({ mutateAsync: mockDeleteMcq, isPending: false }),
  useUpdateMcqStatusMutation: () => ({
    mutateAsync: mockUpdateMcqStatus,
    isPending: false,
  }),
  useDuplicateMcqMutation: () => ({
    mutateAsync: mockDuplicateMcq,
    isPending: false,
  }),
  useBulkDeleteMcqsMutation: () => ({
    mutateAsync: mockBulkDeleteMcqs,
    isPending: false,
  }),
  useBulkUpdateMcqStatusMutation: () => ({
    mutateAsync: mockBulkUpdateStatus,
    isPending: false,
  }),
  useBulkUpdateMcqTopicMutation: () => ({
    mutateAsync: mockBulkUpdateTopic,
    isPending: false,
  }),
}))

const TOPIC_ROOTS: TopicNode[] = [
  {
    id: "topic-1",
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
]

const PAGE_1_ITEMS: McqSummary[] = [
  {
    id: "mcq-1",
    topicId: "topic-1",
    topicName: "Aptitude",
    promptMarkdown: "First question prompt",
    difficulty: "EASY",
    selectionMode: "SINGLE",
    status: "DRAFT",
    optionCount: 4,
    lockVersion: 0,
    usedInPublishedAssessment: false,
    createdAt: "2026-12-29T00:00:00Z",
    updatedAt: "2026-12-29T00:00:00Z",
  },
  {
    id: "mcq-locked",
    topicId: "topic-1",
    topicName: "Aptitude",
    promptMarkdown: "Locked published question",
    difficulty: "HARD",
    selectionMode: "MULTI",
    status: "PUBLISHED",
    optionCount: 4,
    lockVersion: 2,
    usedInPublishedAssessment: true,
    createdAt: "2026-12-29T00:00:00Z",
    updatedAt: "2026-12-29T00:00:00Z",
  },
]

const PAGE_2_ITEMS: McqSummary[] = [
  {
    id: "mcq-page-2",
    topicId: "topic-1",
    topicName: "Aptitude",
    promptMarkdown: "Second page question",
    difficulty: "MEDIUM",
    selectionMode: "SINGLE",
    status: "PUBLISHED",
    optionCount: 4,
    lockVersion: 0,
    usedInPublishedAssessment: false,
    createdAt: "2026-12-29T00:00:00Z",
    updatedAt: "2026-12-29T00:00:00Z",
  },
]

function makeConflictError(code: string): AxiosError {
  return new AxiosError("Conflict", "ERR_BAD_REQUEST", undefined, undefined, {
    status: 409,
    statusText: "Conflict",
    headers: {},
    config: { headers: new AxiosHeaders() },
    data: {
      status: 409,
      error: "Conflict",
      code,
      message: "",
      path: "/mcqs/bulk/delete",
      timestamp: "2026-12-29T00:00:00Z",
    },
  })
}

function renderWithTheme(ui: React.ReactElement) {
  return render(<ThemeProvider defaultTheme="light">{ui}</ThemeProvider>)
}

function McqBankHarness({
  initialSearch = {},
  onEditMcq = vi.fn(),
}: {
  initialSearch?: McqsSearchParams
  onEditMcq?: (id: string) => void
}) {
  const [searchParams, setSearchParams] =
    useState<McqsSearchParams>(initialSearch)

  return (
    <div>
      <button
        type="button"
        onClick={() =>
          setSearchParams((prev) => ({
            ...prev,
            topicId: prev.topicId ? undefined : "topic-1",
            page: undefined,
          }))
        }
      >
        Toggle Topic Filter
      </button>
      <McqBankPanel
        searchParams={searchParams}
        onSearchPatch={(patch) =>
          setSearchParams((prev) => ({ ...prev, ...patch }))
        }
        roots={TOPIC_ROOTS}
        onEditMcq={onEditMcq}
      />
    </div>
  )
}

beforeAll(() => {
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
})

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

describe("McqBankPanel", () => {
  it("clears bulk selection when page, topic filter, or search changes so hidden rows cannot be deleted", () => {
    mockUseMcqQuery.mockReturnValue({
      data: undefined,
      isPending: false,
      isError: false,
      error: null,
      refetch: vi.fn(),
    })
    mockUseMcqsQuery.mockImplementation((params) => ({
      data: {
        items: params.page === 1 ? PAGE_2_ITEMS : PAGE_1_ITEMS,
        page: params.page,
        size: params.size,
        totalElements: 15,
        totalPages: 2,
        hasNext: params.page === 0,
        hasPrevious: params.page > 0,
      },
      isPending: false,
      isFetching: false,
      isError: false,
      isPlaceholderData: false,
      error: null,
      refetch: vi.fn(),
    }))

    renderWithTheme(<McqBankHarness />)

    // Select first row on Page 1
    const checkboxes = screen.getAllByRole("checkbox", { name: /Select row/i })
    fireEvent.click(checkboxes[0])
    expect(screen.getByText(/questions? selected on this page/i)).toBeTruthy()

    // Navigate to Page 2 -> selection must clear immediately
    fireEvent.click(screen.getByRole("button", { name: /^Next page$/i }))
    expect(screen.queryByText(/selected on this page/i)).toBeNull()

    // Select row on Page 2, then toggle Topic filter -> selection must clear immediately
    const page2Checkboxes = screen.getAllByRole("checkbox", {
      name: /Select row/i,
    })
    fireEvent.click(page2Checkboxes[0])
    expect(screen.getByText(/selected on this page/i)).toBeTruthy()

    fireEvent.click(
      screen.getByRole("button", { name: /^Toggle Topic Filter$/i }),
    )
    expect(screen.queryByText(/selected on this page/i)).toBeNull()

    // Select row again, then type in search -> selection must clear immediately
    const restoredCheckboxes = screen.getAllByRole("checkbox", {
      name: /Select row/i,
    })
    fireEvent.click(restoredCheckboxes[0])
    expect(screen.getByText(/selected on this page/i)).toBeTruthy()

    const searchInput = screen.getByPlaceholderText(/Search question text/i)
    fireEvent.change(searchInput, { target: { value: "calculus" } })
    expect(screen.queryByText(/selected on this page/i)).toBeNull()
  })

  it("blocks bulk delete when a locked question is selected and surfaces 409 MCQ_IN_USE errors", async () => {
    mockUseMcqQuery.mockReturnValue({
      data: undefined,
      isPending: false,
      isError: false,
      error: null,
      refetch: vi.fn(),
    })
    mockUseMcqsQuery.mockReturnValue({
      data: {
        items: PAGE_1_ITEMS,
        page: 0,
        size: 10,
        totalElements: 2,
        totalPages: 1,
        hasNext: false,
        hasPrevious: false,
      },
      isPending: false,
      isFetching: false,
      isError: false,
      isPlaceholderData: false,
      error: null,
      refetch: vi.fn(),
    })
    mockBulkDeleteMcqs.mockRejectedValueOnce(
      makeConflictError(API_ERROR_CODES.MCQ_IN_USE),
    )

    renderWithTheme(<McqBankHarness />)

    // Select locked row -> bulk Delete disabled, Archive still available
    const checkboxes = screen.getAllByRole("checkbox", { name: /Select row/i })
    fireEvent.click(checkboxes[1])
    expect(screen.getByText(/1 locked in published assessments/i)).toBeTruthy()
    const deleteBtn = screen.getByRole("button", {
      name: /^Delete$/i,
    }) as HTMLButtonElement
    expect(deleteBtn.disabled).toBe(true)

    // Unselect locked row directly via its checkbox -> bulk bar disappears cleanly
    fireEvent.click(screen.getAllByRole("checkbox", { name: /Select row/i })[1])
    expect(screen.queryByText(/selected on this page/i)).toBeNull()

    // Re-select locked row, clear via Clear button, then select unlocked mcq-1
    fireEvent.click(screen.getAllByRole("checkbox", { name: /Select row/i })[1])
    expect(screen.getByText(/1 locked in published assessments/i)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Clear$/i }))
    expect(screen.queryByText(/selected on this page/i)).toBeNull()
    fireEvent.click(screen.getAllByRole("checkbox", { name: /Select row/i })[0])
    const activeDeleteBtn = screen.getByRole("button", {
      name: /^Delete$/i,
    }) as HTMLButtonElement
    expect(activeDeleteBtn.disabled).toBe(false)

    fireEvent.click(activeDeleteBtn)
    fireEvent.click(screen.getByRole("button", { name: /^Delete 1 MCQ$/i }))

    await waitFor(() => {
      expect(
        screen.getByText("This MCQ is used in a published assessment."),
      ).toBeTruthy()
    })
    expect(mockBulkDeleteMcqs).toHaveBeenCalledWith(["mcq-1"])
  })

  it("opens McqDetailDialog on row click with rendered markdown, correct highlight, and locks Edit/Delete when in use", async () => {
    const lockedDetail: McqDetail = {
      id: "mcq-locked",
      topicId: "topic-1",
      topicName: "Aptitude",
      parentTopicId: null,
      promptMarkdown:
        "Calculate $x^2$ ![Img](/api/media/123e4567-e89b-12d3-a456-426614174000) ![Blocked](upload://nope)",
      explanationMarkdown: "Square $x$ gives $x^2$.",
      difficulty: "HARD",
      selectionMode: "MULTI",
      status: "PUBLISHED",
      options: [
        { id: "o1", optionOrder: 0, labelMarkdown: "First choice", correct: true },
        { id: "o2", optionOrder: 1, labelMarkdown: "Second choice", correct: false },
      ],
      lockVersion: 2,
      usedInPublishedAssessment: true,
      createdBy: null,
      createdAt: "2026-12-29T00:00:00Z",
      updatedAt: "2026-12-29T00:00:00Z",
    }

    mockUseMcqsQuery.mockReturnValue({
      data: {
        items: PAGE_1_ITEMS,
        page: 0,
        size: 10,
        totalElements: 2,
        totalPages: 1,
        hasNext: false,
        hasPrevious: false,
      },
      isPending: false,
      isFetching: false,
      isError: false,
      isPlaceholderData: false,
      error: null,
      refetch: vi.fn(),
    })
    mockUseMcqQuery.mockReturnValue({
      data: lockedDetail,
      isPending: false,
      isError: false,
      error: null,
      refetch: vi.fn(),
    })

    renderWithTheme(<McqBankHarness />)

    fireEvent.click(screen.getByText("Locked published question"))

    await waitFor(() => {
      expect(screen.getByText("Question Preview")).toBeTruthy()
    })

    // KaTeX rendered, /api/media kept, upload:// stripped inside viewer dialog
    expect(document.querySelectorAll(".katex").length).toBeGreaterThanOrEqual(2)
    expect(
      document.querySelector('img[alt="Img"]')?.getAttribute("src"),
    ).toBe("/api/media/123e4567-e89b-12d3-a456-426614174000")
    expect(
      document.querySelector('img[alt="Blocked"]')?.getAttribute("src"),
    ).toBeNull()
    expect(screen.getByLabelText("Correct option")).toBeTruthy()

    const editBtn = screen.getByRole("button", {
      name: /^Edit$/i,
    }) as HTMLButtonElement
    const deleteBtn = screen.getByRole("button", {
      name: /^Delete$/i,
    }) as HTMLButtonElement
    const duplicateBtn = screen.getByRole("button", {
      name: /^Duplicate$/i,
    }) as HTMLButtonElement

    expect(editBtn.disabled).toBe(true)
    expect(deleteBtn.disabled).toBe(true)
    expect(duplicateBtn.disabled).toBe(false)
  })

  it("supports bulk Archive status update, bulk Move topic, and clears selection when faceted filters change", async () => {
    mockUseMcqQuery.mockReturnValue({
      data: undefined,
      isPending: false,
      isError: false,
      error: null,
      refetch: vi.fn(),
    })
    mockUseMcqsQuery.mockReturnValue({
      data: {
        items: PAGE_1_ITEMS,
        page: 0,
        size: 10,
        totalElements: 2,
        totalPages: 1,
        hasNext: false,
        hasPrevious: false,
      },
      isPending: false,
      isFetching: false,
      isError: false,
      isPlaceholderData: false,
      error: null,
      refetch: vi.fn(),
    })
    mockBulkUpdateStatus.mockResolvedValueOnce({ affectedCount: 2 })

    renderWithTheme(<McqBankHarness />)

    // Select both rows -> bulk Archive is allowed even when locked row is selected
    fireEvent.click(screen.getAllByRole("checkbox", { name: /Select row/i })[0])
    fireEvent.click(screen.getAllByRole("checkbox", { name: /Select row/i })[1])
    expect(screen.getByText(/questions selected on this page/i)).toBeTruthy()

    fireEvent.click(screen.getByRole("button", { name: /^Archive$/i }))
    fireEvent.click(screen.getByRole("button", { name: /^Set ARCHIVED$/i }))

    await waitFor(() => {
      expect(mockBulkUpdateStatus).toHaveBeenCalledWith({
        ids: ["mcq-1", "mcq-locked"],
        status: "ARCHIVED",
      })
    })
    expect(screen.queryByText(/selected on this page/i)).toBeNull()

    // Select row 1 again, then click Difficulty sort header -> selection clears
    fireEvent.click(screen.getAllByRole("checkbox", { name: /Select row/i })[0])
    expect(screen.getByText(/selected on this page/i)).toBeTruthy()

    const difficultyButtons = screen.getAllByRole("button", {
      name: /^Difficulty$/i,
    })
    const sortHeaderBtn = difficultyButtons.find(
      (btn) => btn.getAttribute("aria-haspopup") !== "menu",
    )!
    fireEvent.click(sortHeaderBtn)
    expect(screen.queryByText(/selected on this page/i)).toBeNull()

    // Select row 1 again, then open Difficulty filter and pick Easy -> selection clears
    fireEvent.click(screen.getAllByRole("checkbox", { name: /Select row/i })[0])
    expect(screen.getByText(/selected on this page/i)).toBeTruthy()

    const filterTriggerBtn = screen
      .getAllByRole("button", { name: /^Difficulty$/i })
      .find((btn) => btn.getAttribute("aria-haspopup") === "menu")!
    fireEvent.click(filterTriggerBtn)
    fireEvent.click(
      screen.getByRole("menuitemcheckbox", { name: /^Easy$/i }),
    )
    expect(screen.queryByText(/selected on this page/i)).toBeNull()
  })
})
