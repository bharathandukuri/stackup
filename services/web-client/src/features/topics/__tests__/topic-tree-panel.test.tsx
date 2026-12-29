import { afterEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { TopicTreePanel } from "@/features/topics/components/topic-tree-panel"
import type { TopicNode } from "@/features/topics/types/topic"

const mockUseTopicsQuery = vi.fn()

vi.mock("@/features/topics/hooks/use-topics-queries", () => ({
  useTopicsQuery: (search: string) => mockUseTopicsQuery(search),
}))

const SAMPLE_ROOTS: TopicNode[] = [
  {
    id: "subj-aptitude",
    name: "Aptitude",
    slug: "aptitude",
    description: "Quantitative reasoning",
    parentId: null,
    depth: 0,
    displayOrder: 0,
    lockVersion: 0,
    createdBy: null,
    createdAt: "2026-12-29T00:00:00Z",
    updatedAt: "2026-12-29T00:00:00Z",
    children: [
      {
        id: "sub-numbers",
        name: "Number System",
        slug: "number-system",
        description: null,
        parentId: "subj-aptitude",
        depth: 1,
        displayOrder: 1,
        lockVersion: 0,
        createdBy: null,
        createdAt: "2026-12-29T00:00:00Z",
        updatedAt: "2026-12-29T00:00:00Z",
        children: [],
      },
    ],
  },
]

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

describe("TopicTreePanel", () => {
  it("renders All Topics, subject folder, subtopic leaf, and handles selection and creation", () => {
    mockUseTopicsQuery.mockReturnValue({
      data: { roots: SAMPLE_ROOTS },
      isLoading: false,
      isError: false,
      isFetching: false,
      refetch: vi.fn(),
    })

    const onSelectTopic = vi.fn()
    const onCreateSubject = vi.fn()
    const onAddSubtopic = vi.fn()
    const onEditTopic = vi.fn()
    const onDeleteTopic = vi.fn()

    render(
      <TopicTreePanel
        selectedTopicId="sub-numbers"
        onSelectTopic={onSelectTopic}
        onCreateSubject={onCreateSubject}
        onAddSubtopic={onAddSubtopic}
        onEditTopic={onEditTopic}
        onDeleteTopic={onDeleteTopic}
      />,
    )

    const allButton = screen.getByRole("button", { name: /^All Topics$/i })
    const toggleButton = screen.getByRole("button", {
      name: /^Toggle Aptitude$/i,
    })
    const subjectButton = screen.getByRole("button", {
      name: /^Aptitude/i,
    })
    const subtopicButton = screen.getByRole("button", {
      name: /^Number System$/i,
    })

    expect(subtopicButton.getAttribute("aria-current")).toBe("true")
    expect(subjectButton.getAttribute("aria-current")).toBeNull()
    expect(toggleButton.getAttribute("aria-expanded")).toBe("true")

    fireEvent.click(allButton)
    expect(onSelectTopic).toHaveBeenCalledWith(null)

    fireEvent.click(subjectButton)
    expect(onSelectTopic).toHaveBeenCalledWith("subj-aptitude")

    fireEvent.click(subtopicButton)
    expect(onSelectTopic).toHaveBeenCalledWith("sub-numbers")

    fireEvent.click(toggleButton)
    expect(toggleButton.getAttribute("aria-expanded")).toBe("false")
    expect(screen.queryByRole("button", { name: /^Number System$/i })).toBeNull()

    fireEvent.click(screen.getByRole("button", { name: /^Subject$/i }))
    expect(onCreateSubject).toHaveBeenCalledTimes(1)
  })

  it("shows empty state when no subjects exist and triggers Create subject callback", () => {
    mockUseTopicsQuery.mockReturnValue({
      data: { roots: [] },
      isLoading: false,
      isError: false,
      isFetching: false,
      refetch: vi.fn(),
    })

    const onCreateSubject = vi.fn()

    render(
      <TopicTreePanel
        selectedTopicId={null}
        onSelectTopic={vi.fn()}
        onCreateSubject={onCreateSubject}
        onAddSubtopic={vi.fn()}
        onEditTopic={vi.fn()}
        onDeleteTopic={vi.fn()}
      />,
    )

    expect(screen.getByText(/No subjects created yet\./i)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Create subject$/i }))
    expect(onCreateSubject).toHaveBeenCalledTimes(1)
  })
})
