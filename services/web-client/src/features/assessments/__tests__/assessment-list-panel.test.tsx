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
import { AssessmentListPanel } from "@/features/assessments/components/assessment-list-panel"
import type {
  AssessmentPage,
  AssessmentSummary,
  ListAssessmentsParams,
} from "@/features/assessments/types/assessment"
import {
  cleanAssessmentsSearchParams,
  type AssessmentsSearchParams,
} from "@/features/assessments/utils/assessment-search"
import { API_ERROR_CODES } from "@/lib/api-error"

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const mockUseAssessmentsQuery = vi.fn<(params: ListAssessmentsParams) => {
  data: AssessmentPage | undefined
  isPending: boolean
  isFetching: boolean
  isError: boolean
  isPlaceholderData: boolean
  error: unknown
  refetch: () => void
}>()

const mockDeleteAssessment = vi.fn()
const mockUnpublishAssessment = vi.fn()
const mockArchiveAssessment = vi.fn()

vi.mock("@/features/assessments/hooks/use-assessments-queries", () => ({
  useAssessmentsQuery: (params: ListAssessmentsParams) =>
    mockUseAssessmentsQuery(params),
  useDeleteAssessmentMutation: () => ({
    mutateAsync: mockDeleteAssessment,
    isPending: false,
  }),
  useUnpublishAssessmentMutation: () => ({
    mutateAsync: mockUnpublishAssessment,
    isPending: false,
  }),
  useArchiveAssessmentMutation: () => ({
    mutateAsync: mockArchiveAssessment,
    isPending: false,
  }),
}))

const SAMPLE_ITEMS: AssessmentSummary[] = [
  {
    id: "assess-draft",
    title: "Draft Aptitude Quiz",
    status: "DRAFT",
    windowState: "UNSCHEDULED",
    durationMinutes: 30,
    startsAt: null,
    endsAt: null,
    publishedAt: null,
    archivedAt: null,
    questionCount: 4,
    totalMarks: 10,
    lockVersion: 1,
    createdAt: "2026-12-28T00:00:00Z",
    updatedAt: "2026-12-29T00:00:00Z",
  },
  {
    id: "assess-pub",
    title: "Published Midterm",
    status: "PUBLISHED",
    windowState: "LIVE",
    durationMinutes: 60,
    startsAt: "2026-12-29T10:00:00Z",
    endsAt: "2026-12-30T10:00:00Z",
    publishedAt: "2026-12-29T09:00:00Z",
    archivedAt: null,
    questionCount: 15,
    totalMarks: 50,
    lockVersion: 4,
    createdAt: "2026-12-28T00:00:00Z",
    updatedAt: "2026-12-29T09:00:00Z",
  },
  {
    id: "assess-arch",
    title: "Archived Screening",
    status: "ARCHIVED",
    windowState: "ENDED",
    durationMinutes: 45,
    startsAt: "2026-12-01T10:00:00Z",
    endsAt: "2026-12-02T10:00:00Z",
    publishedAt: "2026-11-30T10:00:00Z",
    archivedAt: "2026-12-03T10:00:00Z",
    questionCount: 10,
    totalMarks: 20,
    lockVersion: 7,
    createdAt: "2026-11-29T00:00:00Z",
    updatedAt: "2026-12-03T10:00:00Z",
  },
]

function makeError(status: number, code: string, message = ""): AxiosError {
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
      path: "/assessments",
      timestamp: new Date().toISOString(),
    },
  })
}

function AssessmentListHarness({
  initialSearch = {},
  onOpenAssessment,
}: {
  initialSearch?: AssessmentsSearchParams
  onOpenAssessment?: (id: string) => void
}) {
  const [search, setSearch] = useState<AssessmentsSearchParams>(initialSearch)
  return (
    <AssessmentListPanel
      searchParams={search}
      onSearchPatch={(patch) =>
        setSearch((prev) => cleanAssessmentsSearchParams({ ...prev, ...patch }))
      }
      onOpenAssessment={onOpenAssessment}
    />
  )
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

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

describe("AssessmentListPanel", () => {
  it("renders loading, empty, and error states with retry support", () => {
    const refetch = vi.fn()

    mockUseAssessmentsQuery.mockReturnValue({
      data: undefined,
      isPending: true,
      isFetching: true,
      isError: false,
      isPlaceholderData: false,
      error: null,
      refetch,
    })

    const { rerender } = renderWithTheme(<AssessmentListHarness />)
    expect(document.querySelectorAll('[data-slot="skeleton"]').length).toBeGreaterThan(0)

    mockUseAssessmentsQuery.mockReturnValue({
      data: {
        items: [],
        page: 0,
        size: 10,
        totalElements: 0,
        totalPages: 0,
        hasNext: false,
        hasPrevious: false,
      },
      isPending: false,
      isFetching: false,
      isError: false,
      isPlaceholderData: false,
      error: null,
      refetch,
    })
    rerender(
      <ThemeProvider defaultTheme="light" storageKey="test-theme">
        <AssessmentListHarness />
      </ThemeProvider>,
    )
    expect(screen.getByText("No matching assessments")).toBeTruthy()

    mockUseAssessmentsQuery.mockReturnValue({
      data: undefined,
      isPending: false,
      isFetching: false,
      isError: true,
      isPlaceholderData: false,
      error: makeError(500, API_ERROR_CODES.SERVICE_UNAVAILABLE, "Backend offline"),
      refetch,
    })
    rerender(
      <ThemeProvider defaultTheme="light" storageKey="test-theme">
        <AssessmentListHarness />
      </ThemeProvider>,
    )
    expect(screen.getByText("Backend offline")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /Try again/i }))
    expect(refetch).toHaveBeenCalledTimes(1)
  })

  it("synchronizes URL search, status, windowState, sorting, and pagination filters", async () => {
    mockUseAssessmentsQuery.mockReturnValue({
      data: {
        items: SAMPLE_ITEMS,
        page: 1,
        size: 20,
        totalElements: 40,
        totalPages: 2,
        hasNext: false,
        hasPrevious: true,
      },
      isPending: false,
      isFetching: false,
      isError: false,
      isPlaceholderData: false,
      error: null,
      refetch: vi.fn(),
    })

    renderWithTheme(
      <AssessmentListHarness
        initialSearch={{
          page: 2,
          size: 20,
          q: "midterm",
          status: "PUBLISHED",
          windowState: "LIVE",
          sort: "startsAt",
          dir: "asc",
        }}
      />,
    )

    expect(mockUseAssessmentsQuery).toHaveBeenCalledWith({
      page: 1,
      size: 20,
      search: "midterm",
      status: "PUBLISHED",
      windowState: "LIVE",
      sortBy: "startsAt",
      sortDir: "asc",
    })

    // Switch Status filter to Draft -> resets page to 1 (page=0 in API) and updates status
    fireEvent.click(screen.getByRole("button", { name: /^Status/i }))
    fireEvent.click(screen.getByRole("menuitemcheckbox", { name: /^Draft$/i }))

    await waitFor(() => {
      expect(mockUseAssessmentsQuery).toHaveBeenLastCalledWith(
        expect.objectContaining({
          page: 0,
          status: "DRAFT",
          windowState: "LIVE",
        }),
      )
    })

    // Switch Window filter to Upcoming
    fireEvent.click(screen.getByRole("button", { name: /^Window/i }))
    fireEvent.click(screen.getByRole("menuitemcheckbox", { name: /^Upcoming$/i }))

    await waitFor(() => {
      expect(mockUseAssessmentsQuery).toHaveBeenLastCalledWith(
        expect.objectContaining({
          page: 0,
          status: "DRAFT",
          windowState: "UPCOMING",
        }),
      )
    })

    // Search input debounces into query params
    const searchInput = screen.getByPlaceholderText(/Search assessment titles/i)
    fireEvent.change(searchInput, { target: { value: "aptitude" } })

    await waitFor(() => {
      expect(mockUseAssessmentsQuery).toHaveBeenLastCalledWith(
        expect.objectContaining({
          page: 0,
          search: "aptitude",
        }),
      )
    })
  })

  it("offers only valid row actions per status and disables Edit/View when route callback is not wired", async () => {
    mockUseAssessmentsQuery.mockReturnValue({
      data: {
        items: SAMPLE_ITEMS,
        page: 0,
        size: 10,
        totalElements: 3,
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

    renderWithTheme(<AssessmentListHarness />)

    // DRAFT row: Edit (disabled when no onOpenAssessment) + Delete only
    fireEvent.click(
      screen.getByRole("button", { name: "Actions for assessment Draft Aptitude Quiz" }),
    )
    const editItem = screen.getByRole("menuitem", { name: /^Edit$/i })
    expect(editItem.getAttribute("aria-disabled")).toBe("true")
    expect(screen.getByRole("menuitem", { name: /^Delete$/i })).toBeTruthy()
    expect(screen.queryByRole("menuitem", { name: /^Unpublish$/i })).toBeNull()
    expect(screen.queryByRole("menuitem", { name: /^Archive$/i })).toBeNull()
    expect(screen.queryByRole("menuitem", { name: /^View$/i })).toBeNull()

    // Close menu via Escape
    fireEvent.keyDown(editItem, { key: "Escape" })

    // PUBLISHED row: View + Unpublish + Archive only
    fireEvent.click(
      screen.getByRole("button", { name: "Actions for assessment Published Midterm" }),
    )
    const pubViewItem = screen.getByRole("menuitem", { name: /^View$/i })
    expect(screen.getByRole("menuitem", { name: /^Unpublish$/i })).toBeTruthy()
    expect(screen.getByRole("menuitem", { name: /^Archive$/i })).toBeTruthy()
    expect(screen.queryByRole("menuitem", { name: /^Edit$/i })).toBeNull()
    expect(screen.queryByRole("menuitem", { name: /^Delete$/i })).toBeNull()

    fireEvent.keyDown(pubViewItem, { key: "Escape" })

    // ARCHIVED row: View only
    fireEvent.click(
      screen.getByRole("button", { name: "Actions for assessment Archived Screening" }),
    )
    expect(screen.getByRole("menuitem", { name: /^View$/i })).toBeTruthy()
    expect(screen.queryByRole("menuitem", { name: /^Edit$/i })).toBeNull()
    expect(screen.queryByRole("menuitem", { name: /^Delete$/i })).toBeNull()
    expect(screen.queryByRole("menuitem", { name: /^Unpublish$/i })).toBeNull()
    expect(screen.queryByRole("menuitem", { name: /^Archive$/i })).toBeNull()
  })

  it("confirms delete, unpublish, and archive and surfaces 409 conflict errors", async () => {
    mockUseAssessmentsQuery.mockReturnValue({
      data: {
        items: SAMPLE_ITEMS,
        page: 0,
        size: 10,
        totalElements: 3,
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

    mockDeleteAssessment.mockResolvedValueOnce(undefined)
    mockUnpublishAssessment.mockRejectedValueOnce(
      makeError(
        409,
        API_ERROR_CODES.ASSESSMENT_IN_USE,
        "Cannot unpublish an assessment that already has candidate attempts",
      ),
    )
    mockArchiveAssessment.mockResolvedValueOnce(undefined)

    renderWithTheme(<AssessmentListHarness onOpenAssessment={vi.fn()} />)

    // 1. Delete DRAFT with confirmation
    fireEvent.click(
      screen.getByRole("button", { name: "Actions for assessment Draft Aptitude Quiz" }),
    )
    fireEvent.click(screen.getByRole("menuitem", { name: /^Delete$/i }))
    expect(screen.getByText("Delete draft assessment?")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Delete assessment$/i }))

    await waitFor(() => {
      expect(mockDeleteAssessment).toHaveBeenCalledWith("assess-draft")
    })

    // 2. Unpublish PUBLISHED -> surfaces 409 ASSESSMENT_IN_USE error inside dialog
    fireEvent.click(
      screen.getByRole("button", { name: "Actions for assessment Published Midterm" }),
    )
    fireEvent.click(screen.getByRole("menuitem", { name: /^Unpublish$/i }))
    expect(screen.getByText("Unpublish assessment?")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Unpublish$/i }))

    await waitFor(() => {
      expect(
        screen.getByText(
          "Cannot unpublish an assessment that already has candidate attempts",
        ),
      ).toBeTruthy()
    })
    expect(mockUnpublishAssessment).toHaveBeenCalledWith({
      assessmentId: "assess-pub",
      input: { lockVersion: 4 },
    })

    // Close failed unpublish dialog and test Archive confirmation
    fireEvent.click(screen.getByRole("button", { name: /^Cancel$/i }))

    fireEvent.click(
      screen.getByRole("button", { name: "Actions for assessment Published Midterm" }),
    )
    fireEvent.click(screen.getByRole("menuitem", { name: /^Archive$/i }))
    expect(screen.getByText("Archive assessment?")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Archive permanently$/i }))

    await waitFor(() => {
      expect(mockArchiveAssessment).toHaveBeenCalledWith({
        assessmentId: "assess-pub",
        input: { lockVersion: 4 },
      })
    })
  })
})
