import { AxiosError, AxiosHeaders } from "axios"
import { afterEach, describe, expect, it, vi } from "vitest"
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react"
import { DeleteTopicDialog } from "@/features/topics/components/delete-topic-dialog"
import { TopicFormDialog } from "@/features/topics/components/topic-form-dialog"
import type { TopicNode } from "@/features/topics/types/topic"
import { API_ERROR_CODES } from "@/lib/api-error"

const mockCreateTopic = vi.fn()
const mockUpdateTopic = vi.fn()
const mockDeleteTopic = vi.fn()

vi.mock("@/features/topics/hooks/use-topics-queries", () => ({
  useCreateTopicMutation: () => ({
    mutateAsync: mockCreateTopic,
    isPending: false,
  }),
  useUpdateTopicMutation: () => ({
    mutateAsync: mockUpdateTopic,
    isPending: false,
  }),
  useDeleteTopicMutation: () => ({
    mutateAsync: mockDeleteTopic,
    isPending: false,
  }),
}))

function makeAxiosConflict(code: string, message?: string): AxiosError {
  const response = {
    status: 409,
    statusText: "Conflict",
    headers: {},
    config: { headers: new AxiosHeaders() },
    data: {
      status: 409,
      error: "Conflict",
      code,
      message: message ?? "",
      path: "/topics",
      timestamp: "2026-12-29T00:00:00Z",
    },
  }
  return new AxiosError("Conflict", "ERR_BAD_REQUEST", undefined, undefined, response)
}

const SAMPLE_SUBJECT: TopicNode = {
  id: "subj-1",
  name: "Aptitude",
  slug: "aptitude",
  description: "Math & logic",
  parentId: null,
  depth: 0,
  displayOrder: 1,
  lockVersion: 3,
  createdBy: null,
  createdAt: "2026-12-29T00:00:00Z",
  updatedAt: "2026-12-29T00:00:00Z",
  children: [],
}

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

describe("TopicFormDialog & DeleteTopicDialog", () => {
  it("renames an existing topic with its lockVersion and closes on success", async () => {
    const updated: TopicNode = {
      ...SAMPLE_SUBJECT,
      name: "Quantitative Aptitude",
      lockVersion: 4,
    }
    mockUpdateTopic.mockResolvedValueOnce(updated)

    const onOpenChange = vi.fn()
    const onSaved = vi.fn()

    render(
      <TopicFormDialog
        open
        mode="edit"
        topic={SAMPLE_SUBJECT}
        rootSubjects={[SAMPLE_SUBJECT]}
        onOpenChange={onOpenChange}
        onSaved={onSaved}
      />,
    )

    const nameInput = screen.getByLabelText(/Name/i) as HTMLInputElement
    expect(nameInput.value).toBe("Aptitude")

    fireEvent.change(nameInput, {
      target: { value: "Quantitative Aptitude" },
    })
    fireEvent.click(screen.getByRole("button", { name: /^Save changes$/i }))

    await waitFor(() => {
      expect(mockUpdateTopic).toHaveBeenCalledWith({
        topicId: "subj-1",
        input: {
          name: "Quantitative Aptitude",
          slug: "aptitude",
          description: "Math & logic",
          parentId: null,
          displayOrder: 1,
          lockVersion: 3,
        },
      })
    })
    expect(onOpenChange).toHaveBeenCalledWith(false)
    expect(onSaved).toHaveBeenCalledWith(updated)
  })

  it("shows the duplicate-name error message on TOPIC_ALREADY_EXISTS conflict", async () => {
    mockCreateTopic.mockRejectedValueOnce(
      makeAxiosConflict(API_ERROR_CODES.TOPIC_ALREADY_EXISTS),
    )

    const onOpenChange = vi.fn()
    render(
      <TopicFormDialog
        open
        mode="create"
        rootSubjects={[SAMPLE_SUBJECT]}
        onOpenChange={onOpenChange}
      />,
    )

    fireEvent.change(screen.getByLabelText(/Name/i), {
      target: { value: "Aptitude" },
    })
    fireEvent.click(screen.getByRole("button", { name: /^Create topic$/i }))

    await waitFor(() => {
      expect(
        screen.getByText(
          "A topic with this name or slug already exists under that parent.",
        ),
      ).toBeTruthy()
    })
    expect(onOpenChange).not.toHaveBeenCalledWith(false)
  })

  it("shows the stale-lockVersion error message on OPTIMISTIC_LOCK_CONFLICT", async () => {
    mockUpdateTopic.mockRejectedValueOnce(
      makeAxiosConflict(API_ERROR_CODES.OPTIMISTIC_LOCK_CONFLICT),
    )

    const onOpenChange = vi.fn()
    render(
      <TopicFormDialog
        open
        mode="edit"
        topic={SAMPLE_SUBJECT}
        rootSubjects={[SAMPLE_SUBJECT]}
        onOpenChange={onOpenChange}
      />,
    )

    fireEvent.change(screen.getByLabelText(/Name/i), {
      target: { value: "Renamed Subject" },
    })
    fireEvent.click(screen.getByRole("button", { name: /^Save changes$/i }))

    await waitFor(() => {
      expect(
        screen.getByText(
          "This record was modified elsewhere. Refresh and try again.",
        ),
      ).toBeTruthy()
    })
    expect(onOpenChange).not.toHaveBeenCalledWith(false)
  })

  it("deletes a topic and calls onDeleted on success", async () => {
    mockDeleteTopic.mockResolvedValueOnce(undefined)

    const onOpenChange = vi.fn()
    const onDeleted = vi.fn()

    render(
      <DeleteTopicDialog
        topic={SAMPLE_SUBJECT}
        onOpenChange={onOpenChange}
        onDeleted={onDeleted}
      />,
    )

    fireEvent.click(screen.getByRole("button", { name: /^Delete topic$/i }))

    await waitFor(() => {
      expect(mockDeleteTopic).toHaveBeenCalledWith("subj-1")
    })
    expect(onDeleted).toHaveBeenCalledWith("subj-1")
    expect(onOpenChange).toHaveBeenCalledWith(false)
  })

  it("shows the topic in-use error message when deleting fails with TOPIC_IN_USE", async () => {
    mockDeleteTopic.mockRejectedValueOnce(
      makeAxiosConflict(API_ERROR_CODES.TOPIC_IN_USE),
    )

    const onOpenChange = vi.fn()
    const onDeleted = vi.fn()

    render(
      <DeleteTopicDialog
        topic={SAMPLE_SUBJECT}
        onOpenChange={onOpenChange}
        onDeleted={onDeleted}
      />,
    )

    fireEvent.click(screen.getByRole("button", { name: /^Delete topic$/i }))

    await waitFor(() => {
      expect(
        screen.getByText(
          "This topic cannot be modified or deleted while it is in use.",
        ),
      ).toBeTruthy()
    })
    expect(onDeleted).not.toHaveBeenCalled()
    expect(onOpenChange).not.toHaveBeenCalledWith(false)
  })
})
