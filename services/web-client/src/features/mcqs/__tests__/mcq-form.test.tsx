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
import { McqForm } from "@/features/mcqs/components/mcq-form"
import type { CreateMcqInput, McqDetail, UpdateMcqInput } from "@/features/mcqs/types/mcq"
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

const mockCreateMcq = vi.fn<(input: CreateMcqInput) => Promise<McqDetail>>()
const mockUpdateMcq = vi.fn<
  (vars: { mcqId: string; input: UpdateMcqInput }) => Promise<McqDetail>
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

vi.mock("@/features/mcqs/hooks/use-mcqs-queries", () => ({
  useCreateMcqMutation: () => ({
    mutateAsync: mockCreateMcq,
    isPending: false,
  }),
  useUpdateMcqMutation: () => ({
    mutateAsync: mockUpdateMcq,
    isPending: false,
  }),
}))

const TOPIC_ID = "11111111-1111-4111-8111-111111111111"

const SAMPLE_ROOTS: TopicNode[] = [
  {
    id: TOPIC_ID,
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

function makeImageFile(name: string, sizeBytes = 512, type = "image/png"): File {
  const file = new File(["img-bytes"], name, { type })
  Object.defineProperty(file, "size", { value: sizeBytes })
  return file
}

function pasteImage(textarea: HTMLTextAreaElement, file: File) {
  fireEvent.paste(textarea, {
    clipboardData: {
      files: [file],
    },
  })
}

function makeConflictError(): AxiosError {
  return new AxiosError("Conflict", "ERR_BAD_REQUEST", undefined, undefined, {
    status: 409,
    statusText: "Conflict",
    headers: {},
    config: { headers: new AxiosHeaders() },
    data: {
      status: 409,
      error: "Conflict",
      code: API_ERROR_CODES.OPTIMISTIC_LOCK_CONFLICT,
      message: "Question was modified elsewhere.",
      path: "/mcqs/mcq-1",
      timestamp: "2026-12-29T00:00:00Z",
    },
  })
}

function renderWithTheme(ui: React.ReactElement) {
  return render(<ThemeProvider defaultTheme="light">{ui}</ThemeProvider>)
}

let blobCounter = 0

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

beforeEach(() => {
  blobCounter = 0
  capturedBlockerOpts = null
  vi.spyOn(URL, "createObjectURL").mockImplementation((obj) => {
    blobCounter += 1
    const label = obj instanceof File ? obj.name : "blob"
    return `blob:http://localhost/staged-${blobCounter}-${label}`
  })
  vi.spyOn(URL, "revokeObjectURL").mockImplementation(() => {})
})

afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  vi.clearAllMocks()
})

describe("McqForm deferred media & navigation safety", () => {
  it("preserves form data and staged images when save fails, keeps blocker active, then navigates cleanly on retry success", async () => {
    mockCreateMcq.mockRejectedValueOnce(new Error("Server unavailable"))
    const savedMcq: McqDetail = {
      id: "mcq-created-1",
      topicId: TOPIC_ID,
      topicName: "Aptitude",
      parentTopicId: null,
      promptMarkdown: "Saved",
      explanationMarkdown: null,
      difficulty: "MEDIUM",
      selectionMode: "SINGLE",
      status: "DRAFT",
      options: [],
      lockVersion: 0,
      usedInPublishedAssessment: false,
      createdBy: null,
      createdAt: "2026-12-29T00:00:00Z",
      updatedAt: "2026-12-29T00:00:00Z",
    }
    mockCreateMcq.mockResolvedValueOnce(savedMcq)

    let blockedDuringSuccessCallback: boolean | null = null
    let beforeUnloadDuringSuccessCallback: boolean | null = null
    const onSuccess = vi.fn(() => {
      blockedDuringSuccessCallback =
        capturedBlockerOpts?.shouldBlockFn() ?? null
      beforeUnloadDuringSuccessCallback =
        capturedBlockerOpts?.enableBeforeUnload() ?? null
    })

    renderWithTheme(
      <McqForm
        mode="create"
        initialTopicId={TOPIC_ID}
        roots={SAMPLE_ROOTS}
        onSuccess={onSuccess}
      />,
    )

    const promptTextarea = screen.getByLabelText(
      /Prompt Markdown/i,
    ) as HTMLTextAreaElement
    const optionATextarea = screen.getByLabelText(
      /Option A Markdown/i,
    ) as HTMLTextAreaElement
    const optionBTextarea = screen.getByLabelText(
      /Option B Markdown/i,
    ) as HTMLTextAreaElement

    // Paste an image into prompt without triggering any upload
    pasteImage(promptTextarea, makeImageFile("graph.png", 2048))

    await waitFor(() => {
      expect(promptTextarea.value).toMatch(/!\[graph\]\(upload:\/\/[^)]+\)/)
    })
    expect(mockCreateMcq).not.toHaveBeenCalled()

    // Preview pane resolves the upload:// key into a blob: URL
    await waitFor(() => {
      const previewImg = document.querySelector('img[alt="graph"]')
      expect(previewImg?.getAttribute("src")).toMatch(/^blob:http:\/\/localhost\/staged-1-graph\.png$/)
    })

    // Remove remaining empty options C and D down to 2 options and populate A & B
    fireEvent.click(screen.getByRole("button", { name: /^Remove Option D$/i }))
    fireEvent.click(screen.getByRole("button", { name: /^Remove Option C$/i }))
    fireEvent.change(optionATextarea, { target: { value: "Alpha" } })
    fireEvent.change(optionBTextarea, { target: { value: "Beta" } })
    fireEvent.click(
      screen.getByRole("button", { name: /^Mark Option A as correct$/i }),
    )

    // Dirty check before save should block leaving
    expect(capturedBlockerOpts?.shouldBlockFn()).toBe(true)

    // First submit fails
    fireEvent.click(screen.getByRole("button", { name: /^Create MCQ$/i }))

    await waitFor(() => {
      expect(screen.getByText(/Server unavailable/i)).toBeTruthy()
    })

    // All inputs, staged image markdown, and unsaved-changes blocker remain intact
    expect(promptTextarea.value).toMatch(/upload:\/\//)
    expect(optionATextarea.value).toBe("Alpha")
    expect(screen.getByText(/1 staged image/i)).toBeTruthy()
    expect(capturedBlockerOpts?.shouldBlockFn()).toBe(true)
    expect(onSuccess).not.toHaveBeenCalled()

    // Retry submit succeeds and bypasses blocker before navigation
    fireEvent.click(screen.getByRole("button", { name: /^Create MCQ$/i }))

    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledWith(savedMcq)
    })
    expect(blockedDuringSuccessCallback).toBe(false)
    expect(beforeUnloadDuringSuccessCallback).toBe(false)
    expect(mockCreateMcq).toHaveBeenCalledTimes(2)
    expect(mockCreateMcq.mock.calls[1][0].stagedImages).toHaveLength(1)
  })

  it("uploads an image referenced in two fields once and omits removed staged images", async () => {
    mockCreateMcq.mockResolvedValueOnce({
      id: "mcq-dedup",
      topicId: TOPIC_ID,
      topicName: "Aptitude",
      parentTopicId: null,
      promptMarkdown: "Saved",
      explanationMarkdown: null,
      difficulty: "MEDIUM",
      selectionMode: "SINGLE",
      status: "DRAFT",
      options: [],
      lockVersion: 0,
      usedInPublishedAssessment: false,
      createdBy: null,
      createdAt: "2026-12-29T00:00:00Z",
      updatedAt: "2026-12-29T00:00:00Z",
    })

    renderWithTheme(
      <McqForm mode="create" initialTopicId={TOPIC_ID} roots={SAMPLE_ROOTS} />,
    )

    const promptTextarea = screen.getByLabelText(
      /Prompt Markdown/i,
    ) as HTMLTextAreaElement
    const optionATextarea = screen.getByLabelText(
      /Option A Markdown/i,
    ) as HTMLTextAreaElement
    const optionBTextarea = screen.getByLabelText(
      /Option B Markdown/i,
    ) as HTMLTextAreaElement
    const explanationTextarea = screen.getByLabelText(
      /Explanation Markdown/i,
    ) as HTMLTextAreaElement

    // Stage image 1 in prompt, then reuse its exact upload:// URL in explanation
    const sharedFile = makeImageFile("shared-diagram.png", 1024)
    pasteImage(promptTextarea, sharedFile)
    await waitFor(() => {
      expect(promptTextarea.value).toMatch(/upload:\/\/\S+/)
    })
    const sharedMarkdown = promptTextarea.value
    fireEvent.change(explanationTextarea, {
      target: { value: `As seen again:\n${sharedMarkdown}` },
    })

    // Stage image 2 in Option B, then delete its markdown before saving
    pasteImage(optionBTextarea, makeImageFile("unused.png", 1024))
    await waitFor(() => {
      expect(optionBTextarea.value).toMatch(/upload:\/\/\S+/)
    })
    fireEvent.change(optionBTextarea, {
      target: { value: "Plain text Option B" },
    })

    fireEvent.click(screen.getByRole("button", { name: /^Remove Option D$/i }))
    fireEvent.click(screen.getByRole("button", { name: /^Remove Option C$/i }))
    fireEvent.change(optionATextarea, { target: { value: "Option A text" } })
    fireEvent.click(
      screen.getByRole("button", { name: /^Mark Option A as correct$/i }),
    )

    fireEvent.click(screen.getByRole("button", { name: /^Create MCQ$/i }))

    await waitFor(() => {
      expect(mockCreateMcq).toHaveBeenCalledTimes(1)
    })

    const submitted = mockCreateMcq.mock.calls[0][0]
    expect(submitted.stagedImages).toHaveLength(1)
    expect(submitted.stagedImages?.[0].file.name).toBe("shared-diagram.png")
  })

  it("keeps existing /api/media images in edit mode without re-uploading and handles optimistic lock conflicts", async () => {
    const existingMcq: McqDetail = {
      id: "mcq-edit-1",
      topicId: TOPIC_ID,
      topicName: "Aptitude",
      parentTopicId: null,
      promptMarkdown:
        "Existing ![Fig](/api/media/123e4567-e89b-12d3-a456-426614174000)",
      explanationMarkdown: "Check `/api/media` figure.",
      difficulty: "HARD",
      selectionMode: "SINGLE",
      status: "PUBLISHED",
      options: [
        {
          id: "o1",
          optionOrder: 0,
          labelMarkdown: "Yes",
          correct: true,
        },
        {
          id: "o2",
          optionOrder: 1,
          labelMarkdown: "No",
          correct: false,
        },
      ],
      lockVersion: 7,
      usedInPublishedAssessment: false,
      createdBy: null,
      createdAt: "2026-12-29T00:00:00Z",
      updatedAt: "2026-12-29T00:00:00Z",
    }

    mockUpdateMcq.mockRejectedValueOnce(makeConflictError())
    mockUpdateMcq.mockResolvedValueOnce({ ...existingMcq, lockVersion: 8 })
    const onSuccess = vi.fn()

    renderWithTheme(
      <McqForm
        mode="edit"
        initialMcq={existingMcq}
        roots={SAMPLE_ROOTS}
        onReloadLatest={vi.fn()}
        onSuccess={onSuccess}
      />,
    )

    const promptTextarea = screen.getByLabelText(
      /Prompt Markdown/i,
    ) as HTMLTextAreaElement
    expect(promptTextarea.value).toContain(
      "/api/media/123e4567-e89b-12d3-a456-426614174000",
    )

    fireEvent.change(promptTextarea, {
      target: {
        value: `${promptTextarea.value}\n\nUpdated note`,
      },
    })

    fireEvent.click(screen.getByRole("button", { name: /^Save changes$/i }))

    await waitFor(() => {
      expect(screen.getByText(/Edit conflict detected/i)).toBeTruthy()
      expect(screen.getByRole("button", { name: /Reload latest question/i })).toBeTruthy()
    })

    fireEvent.click(screen.getByRole("button", { name: /^Save changes$/i }))

    await waitFor(() => {
      expect(onSuccess).toHaveBeenCalledTimes(1)
    })

    const updateCall = mockUpdateMcq.mock.calls[1][0]
    expect(updateCall.mcqId).toBe("mcq-edit-1")
    expect(updateCall.input.lockVersion).toBe(7)
    expect(updateCall.input.stagedImages).toEqual([])
    expect(updateCall.input.promptMarkdown).toContain(
      "/api/media/123e4567-e89b-12d3-a456-426614174000",
    )
  })

  it("blocks submit locally before uploading when total staged size exceeds 24 MB and preserves data", async () => {
    renderWithTheme(
      <McqForm mode="create" initialTopicId={TOPIC_ID} roots={SAMPLE_ROOTS} />,
    )

    const promptTextarea = screen.getByLabelText(
      /Prompt Markdown/i,
    ) as HTMLTextAreaElement
    const optionATextarea = screen.getByLabelText(
      /Option A Markdown/i,
    ) as HTMLTextAreaElement
    const optionBTextarea = screen.getByLabelText(
      /Option B Markdown/i,
    ) as HTMLTextAreaElement

    // Five 4.9 MB files = 24.5 MB (> 24 MB limit, while each <= 5 MB)
    const oversizedSet = Array.from({ length: 5 }, (_, idx) =>
      makeImageFile(`big-${idx}.png`, Math.floor(4.9 * 1024 * 1024)),
    )
    fireEvent.paste(promptTextarea, {
      clipboardData: { files: oversizedSet },
    })

    await waitFor(() => {
      expect(screen.getByText(/5 staged images/i)).toBeTruthy()
    })

    fireEvent.click(screen.getByRole("button", { name: /^Remove Option D$/i }))
    fireEvent.click(screen.getByRole("button", { name: /^Remove Option C$/i }))
    fireEvent.change(optionATextarea, { target: { value: "Choice A" } })
    fireEvent.change(optionBTextarea, { target: { value: "Choice B" } })
    fireEvent.click(
      screen.getByRole("button", { name: /^Mark Option A as correct$/i }),
    )

    fireEvent.click(screen.getByRole("button", { name: /^Create MCQ$/i }))

    await waitFor(() => {
      expect(
        screen.getByText(/exceeds the 24 MB safe upload limit/i),
      ).toBeTruthy()
    })
    expect(mockCreateMcq).not.toHaveBeenCalled()
    expect(promptTextarea.value).toContain("upload://")
    expect(optionATextarea.value).toBe("Choice A")
  })
})
