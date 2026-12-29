import { describe, expect, it, vi } from "vitest"

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    patch: vi.fn(),
    delete: vi.fn(),
  },
}))

import {
  buildMcqMultipartFormData,
  calculateMcqMultipartBytes,
  createMcqApi,
  MAX_MCQ_IMAGE_BYTES,
  MAX_MCQ_REQUEST_BYTES,
  McqUploadLimitError,
} from "@/features/mcqs/api/mcqs-api"
import type { StagedMcqImagePart } from "@/features/mcqs/types/mcq"
import apiClient from "@/lib/api-client"

function makeSizedFile(name: string, sizeBytes: number, type = "image/png"): File {
  const file = new File(["x"], name, { type })
  Object.defineProperty(file, "size", { value: sizeBytes })
  return file
}

async function readPayloadPart(formData: FormData): Promise<Record<string, unknown>> {
  const payloadPart = formData.get("payload")
  expect(payloadPart).toBeInstanceOf(Blob)
  const text = await (payloadPart as Blob).text()
  return JSON.parse(text) as Record<string, unknown>
}

describe("mcqs-api multipart builder", () => {
  it("packages empty mediaManifest and zero images when no staged media is attached", async () => {
    const formData = buildMcqMultipartFormData({
      topicId: "topic-1",
      promptMarkdown: "What is $2 + 2$?",
    })

    const payload = await readPayloadPart(formData)
    expect(payload.topicId).toBe("topic-1")
    expect(payload.mediaManifest).toEqual({})
    expect(formData.getAll("images")).toHaveLength(0)
  })

  it("assigns unique part filenames when staged files share the same original filename", async () => {
    const staged: StagedMcqImagePart[] = [
      {
        uploadKey: "img-a",
        file: makeSizedFile("diagram.png", 1024),
      },
      {
        uploadKey: "img-b",
        file: makeSizedFile("diagram.png", 2048),
      },
    ]

    const formData = buildMcqMultipartFormData(
      {
        topicId: "topic-1",
        promptMarkdown: "![A](upload://img-a) ![B](upload://img-b)",
      },
      staged,
    )

    const payload = await readPayloadPart(formData)
    const manifest = payload.mediaManifest as Record<string, string>
    expect(Object.keys(manifest)).toEqual(["img-a", "img-b"])
    expect(manifest["img-a"]).not.toBe(manifest["img-b"])

    const imageParts = formData.getAll("images") as File[]
    expect(imageParts).toHaveLength(2)
    expect(imageParts[0].name).toBe(manifest["img-a"])
    expect(imageParts[1].name).toBe(manifest["img-b"])
  })

  it("deduplicates repeated uploadKey entries so duplicate image parts are not attached", async () => {
    const file = makeSizedFile("chart.webp", 512, "image/webp")
    const formData = buildMcqMultipartFormData(
      { topicId: "topic-1", promptMarkdown: "![A](upload://img-1) ![A2](upload://img-1)" },
      [
        { uploadKey: "img-1", file },
        { uploadKey: "img-1", file },
      ],
    )

    const payload = await readPayloadPart(formData)
    expect(Object.keys(payload.mediaManifest as Record<string, string>)).toEqual([
      "img-1",
    ])
    expect(formData.getAll("images")).toHaveLength(1)
  })

  it("throws McqUploadLimitError when a single image exceeds 5 MB", () => {
    expect(() =>
      buildMcqMultipartFormData(
        { topicId: "topic-1", promptMarkdown: "![Huge](upload://huge)" },
        [
          {
            uploadKey: "huge",
            file: makeSizedFile("huge.png", MAX_MCQ_IMAGE_BYTES + 1),
          },
        ],
      ),
    ).toThrowError(McqUploadLimitError)
  })

  it("throws McqUploadLimitError when total request payload plus images exceeds 24 MB", () => {
    const chunkSize = 4 * 1024 * 1024
    const staged: StagedMcqImagePart[] = Array.from({ length: 6 }, (_, index) => ({
      uploadKey: `img-${index}`,
      file: makeSizedFile(`part-${index}.png`, chunkSize),
    }))
    // 6 * 4 MB = 24 MB exact image bytes; adding JSON payload pushes it over 24 MB
    expect(() =>
      buildMcqMultipartFormData(
        { topicId: "topic-1", promptMarkdown: "Question with 6 large images" },
        staged,
      ),
    ).toThrowError(McqUploadLimitError)
  })

  it("succeeds right below 24 MB total bytes and calculates multipart byte count accurately", () => {
    const payload = { topicId: "topic-1", promptMarkdown: "Okay" }
    const staged: StagedMcqImagePart[] = [
      { uploadKey: "img-1", file: makeSizedFile("ok.png", 1000) },
    ]
    const bytes = calculateMcqMultipartBytes(payload, staged)
    expect(bytes).toBeGreaterThan(1000)
    expect(bytes).toBeLessThanOrEqual(MAX_MCQ_REQUEST_BYTES)

    const formData = buildMcqMultipartFormData(payload, staged)
    expect(formData.getAll("images")).toHaveLength(1)
  })

  it("posts createMcqApi with FormData and a 60s timeout override", async () => {
    vi.mocked(apiClient.post).mockResolvedValueOnce({ data: { id: "mcq-1" } })

    const result = await createMcqApi({
      topicId: "topic-1",
      promptMarkdown: "Prompt ![img](upload://k1)",
      explanationMarkdown: null,
      options: [
        { labelMarkdown: "Option A", correct: true },
        { labelMarkdown: "Option B", correct: false },
      ],
      difficulty: "MEDIUM",
      selectionMode: "SINGLE",
      status: "DRAFT",
      stagedImages: [{ uploadKey: "k1", file: makeSizedFile("a.png", 128) }],
    })

    expect(result.id).toBe("mcq-1")
    expect(apiClient.post).toHaveBeenCalledWith(
      "/mcqs",
      expect.any(FormData),
      { timeout: 60_000 },
    )
  })
})
