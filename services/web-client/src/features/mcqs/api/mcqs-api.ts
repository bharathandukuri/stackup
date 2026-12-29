import type {
  BulkMcqActionResponse,
  CreateMcqInput,
  ListMcqsParams,
  McqDetail,
  McqPage,
  McqStatus,
  StagedMcqImagePart,
  UpdateMcqInput,
  UpdateMcqStatusInput,
} from "@/features/mcqs/types/mcq"
import apiClient from "@/lib/api-client"

export const MAX_MCQ_IMAGE_BYTES = 5 * 1024 * 1024
/**
 * Slightly under the 25 MB Nginx/Spring cap to leave room for multipart
 * boundaries and form headers.
 */
export const MAX_MCQ_REQUEST_BYTES = 24 * 1024 * 1024

const MULTIPART_UPLOAD_TIMEOUT_MS = 60_000

export class McqUploadLimitError extends Error {
  constructor(message: string) {
    super(message)
    this.name = "McqUploadLimitError"
  }
}

function sanitizePartFilename(rawName: string, fallbackExt = "png"): string {
  const cleaned = rawName
    .replace(/[^a-zA-Z0-9._-]/g, "_")
    .replace(/^_+/, "")
  if (!cleaned) {
    return `image.${fallbackExt}`
  }
  return cleaned.length <= 120 ? cleaned : cleaned.slice(-120)
}

export function calculateMcqMultipartBytes(
  payloadObject: Record<string, unknown>,
  stagedImages: readonly StagedMcqImagePart[] = [],
): number {
  const payloadJson = JSON.stringify(payloadObject)
  const payloadBytes = new TextEncoder().encode(payloadJson).byteLength
  const mediaBytes = stagedImages.reduce((sum, item) => sum + item.file.size, 0)
  return payloadBytes + mediaBytes
}

/**
 * Packages the JSON `payload` and unique-filename `images` parts for `POST /mcqs`
 * or `PUT /mcqs/{id}`, matching `MarkdownMediaService`'s manifest rules.
 */
export function buildMcqMultipartFormData(
  payloadWithoutManifest: Record<string, unknown>,
  stagedImages: readonly StagedMcqImagePart[] = [],
): FormData {
  const deduped = new Map<string, StagedMcqImagePart>()
  for (const entry of stagedImages) {
    if (!deduped.has(entry.uploadKey)) {
      deduped.set(entry.uploadKey, entry)
    }
  }

  const uniqueEntries = Array.from(deduped.values())
  const mediaManifest: Record<string, string> = {}
  const attachedFiles: Array<{ file: File; partFilename: string }> = []

  uniqueEntries.forEach((entry, index) => {
    if (entry.file.size > MAX_MCQ_IMAGE_BYTES) {
      throw new McqUploadLimitError(
        `Image "${entry.file.name || entry.uploadKey}" exceeds the 5 MB per-image limit.`,
      )
    }
    const baseName = sanitizePartFilename(entry.file.name || `${entry.uploadKey}.png`)
    const partFilename = `${index}-${sanitizePartFilename(entry.uploadKey, "bin")}-${baseName}`
    mediaManifest[entry.uploadKey] = partFilename
    attachedFiles.push({ file: entry.file, partFilename })
  })

  const fullPayload =
    Object.keys(mediaManifest).length > 0
      ? { ...payloadWithoutManifest, mediaManifest }
      : { ...payloadWithoutManifest, mediaManifest: {} }

  const totalBytes = calculateMcqMultipartBytes(fullPayload, uniqueEntries)
  if (totalBytes > MAX_MCQ_REQUEST_BYTES) {
    const totalMb = (totalBytes / (1024 * 1024)).toFixed(1)
    throw new McqUploadLimitError(
      `Total upload size (${totalMb} MB) exceeds the 24 MB safe request limit.`,
    )
  }

  const formData = new FormData()
  formData.append(
    "payload",
    new Blob([JSON.stringify(fullPayload)], { type: "application/json" }),
  )

  for (const { file, partFilename } of attachedFiles) {
    formData.append("images", file, partFilename)
  }

  return formData
}

export async function listMcqsApi(params: ListMcqsParams): Promise<McqPage> {
  const queryParams: Record<string, unknown> = {
    page: params.page,
    size: params.size,
    sortBy: params.sortBy ?? "createdAt",
    sortDir: params.sortDir ?? "desc",
  }

  if (params.search && params.search.trim().length > 0) {
    queryParams.search = params.search.trim()
  }
  if (params.topicId) {
    queryParams.topicId = params.topicId
  }
  if (params.difficulty) {
    queryParams.difficulty = params.difficulty
  }
  if (params.status) {
    queryParams.status = params.status
  }

  const { data } = await apiClient.get<McqPage>("/mcqs", { params: queryParams })
  return data
}

export async function getMcqApi(mcqId: string): Promise<McqDetail> {
  const { data } = await apiClient.get<McqDetail>(`/mcqs/${mcqId}`)
  return data
}

export async function createMcqApi(input: CreateMcqInput): Promise<McqDetail> {
  const formData = buildMcqMultipartFormData(
    {
      topicId: input.topicId,
      promptMarkdown: input.promptMarkdown,
      explanationMarkdown: input.explanationMarkdown ?? null,
      options: input.options,
      difficulty: input.difficulty,
      selectionMode: input.selectionMode,
      status: input.status,
    },
    input.stagedImages,
  )

  const { data } = await apiClient.post<McqDetail>("/mcqs", formData, {
    timeout: MULTIPART_UPLOAD_TIMEOUT_MS,
  })
  return data
}

export async function updateMcqApi(
  mcqId: string,
  input: UpdateMcqInput,
): Promise<McqDetail> {
  const formData = buildMcqMultipartFormData(
    {
      topicId: input.topicId,
      promptMarkdown: input.promptMarkdown,
      explanationMarkdown: input.explanationMarkdown ?? null,
      options: input.options,
      difficulty: input.difficulty,
      selectionMode: input.selectionMode,
      status: input.status,
      lockVersion: input.lockVersion,
    },
    input.stagedImages,
  )

  const { data } = await apiClient.put<McqDetail>(`/mcqs/${mcqId}`, formData, {
    timeout: MULTIPART_UPLOAD_TIMEOUT_MS,
  })
  return data
}

export async function updateMcqStatusApi(
  mcqId: string,
  input: UpdateMcqStatusInput,
): Promise<McqDetail> {
  const { data } = await apiClient.patch<McqDetail>(
    `/mcqs/${mcqId}/status`,
    input,
  )
  return data
}

export async function duplicateMcqApi(
  mcqId: string,
  topicId?: string | null,
): Promise<McqDetail> {
  const body = topicId ? { topicId } : {}
  const { data } = await apiClient.post<McqDetail>(
    `/mcqs/${mcqId}/duplicate`,
    body,
  )
  return data
}

export async function deleteMcqApi(mcqId: string): Promise<void> {
  await apiClient.delete(`/mcqs/${mcqId}`)
}

export async function bulkDeleteMcqsApi(
  ids: string[],
): Promise<BulkMcqActionResponse> {
  const { data } = await apiClient.post<BulkMcqActionResponse>(
    "/mcqs/bulk/delete",
    { ids },
  )
  return data
}

export async function bulkUpdateMcqStatusApi(
  ids: string[],
  status: McqStatus,
): Promise<BulkMcqActionResponse> {
  const { data } = await apiClient.post<BulkMcqActionResponse>(
    "/mcqs/bulk/status",
    { ids, status },
  )
  return data
}

export async function bulkUpdateMcqTopicApi(
  ids: string[],
  topicId: string,
): Promise<BulkMcqActionResponse> {
  const { data } = await apiClient.post<BulkMcqActionResponse>(
    "/mcqs/bulk/topic",
    { ids, topicId },
  )
  return data
}
