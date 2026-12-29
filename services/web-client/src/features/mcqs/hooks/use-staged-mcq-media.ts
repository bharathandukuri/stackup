import { useCallback, useEffect, useRef, useState } from "react"
import {
  calculateMcqMultipartBytes,
  MAX_MCQ_IMAGE_BYTES,
  MAX_MCQ_REQUEST_BYTES,
} from "@/features/mcqs/api/mcqs-api"
import type { StagedMcqImagePart } from "@/features/mcqs/types/mcq"
import { extractActiveUploadKeysFromFields } from "@/features/mcqs/utils/upload-scanner"

const ALLOWED_IMAGE_MIME_TYPES = new Set([
  "image/png",
  "image/jpeg",
  "image/gif",
  "image/webp",
])

export interface StagedMcqMediaItem extends StagedMcqImagePart {
  objectUrl: string
}

function createUploadKey(fallbackCounter: number): string {
  if (
    typeof crypto !== "undefined" &&
    typeof crypto.randomUUID === "function"
  ) {
    return crypto.randomUUID()
  }
  return `img-${Date.now()}-${fallbackCounter}`
}

function sanitizeAltText(filename: string): string {
  const base = filename.replace(/\.[^.]+$/, "").trim()
  const cleaned = base.replace(/[[\]()\r\n]+/g, " ").trim()
  return cleaned || "image"
}

export function validateMcqImageFile(file: File): void {
  const normalizedType = file.type.toLowerCase()
  if (!ALLOWED_IMAGE_MIME_TYPES.has(normalizedType)) {
    throw new Error(
      `Unsupported image format "${file.name || normalizedType}". Allowed: PNG, JPEG, GIF, WebP.`,
    )
  }
  if (file.size > MAX_MCQ_IMAGE_BYTES) {
    const sizeMb = (file.size / (1024 * 1024)).toFixed(1)
    throw new Error(
      `Image "${file.name}" (${sizeMb} MB) exceeds the 5 MB per-image limit.`,
    )
  }
}

export function useStagedMcqMedia() {
  const [stagedMap, setStagedMap] = useState<Map<string, StagedMcqMediaItem>>(
    () => new Map(),
  )
  const stagedMapRef = useRef(stagedMap)
  const counterRef = useRef(0)

  const revokeAll = useCallback(() => {
    for (const entry of stagedMapRef.current.values()) {
      URL.revokeObjectURL(entry.objectUrl)
    }
  }, [])

  useEffect(() => {
    return () => {
      revokeAll()
    }
  }, [revokeAll])

  const stageFile = useCallback((file: File): StagedMcqMediaItem => {
    validateMcqImageFile(file)

    counterRef.current += 1
    const uploadKey = createUploadKey(counterRef.current)
    const objectUrl = URL.createObjectURL(file)
    const item: StagedMcqMediaItem = { uploadKey, file, objectUrl }

    const next = new Map(stagedMapRef.current)
    next.set(uploadKey, item)
    stagedMapRef.current = next
    setStagedMap(next)

    return item
  }, [])

  const formatMarkdownSnippet = useCallback((item: StagedMcqMediaItem) => {
    const alt = sanitizeAltText(item.file.name)
    return `![${alt}](upload://${item.uploadKey})`
  }, [])

  const clearAll = useCallback(() => {
    revokeAll()
    const empty = new Map<string, StagedMcqMediaItem>()
    stagedMapRef.current = empty
    setStagedMap(empty)
  }, [revokeAll])

  const resolveUploadUrl = useCallback((uploadKey: string): string | null => {
    return stagedMapRef.current.get(uploadKey)?.objectUrl ?? null
  }, [])

  const getActiveStagedParts = useCallback(
    (markdownFields: readonly string[]): StagedMcqImagePart[] => {
      const activeKeys = extractActiveUploadKeysFromFields(markdownFields)
      const parts: StagedMcqImagePart[] = []
      for (const key of activeKeys) {
        const entry = stagedMapRef.current.get(key)
        if (entry) {
          parts.push({ uploadKey: entry.uploadKey, file: entry.file })
        }
      }
      return parts
    },
    [],
  )

  const getUploadMetrics = useCallback(
    (
      payloadObject: Record<string, unknown>,
      markdownFields: readonly string[],
    ) => {
      const activeParts = getActiveStagedParts(markdownFields)
      const totalBytes = calculateMcqMultipartBytes(payloadObject, activeParts)
      return {
        activeParts,
        activeCount: activeParts.length,
        totalBytes,
        maxBytes: MAX_MCQ_REQUEST_BYTES,
        exceedsLimit: totalBytes > MAX_MCQ_REQUEST_BYTES,
      }
    },
    [getActiveStagedParts],
  )

  return {
    stagedCount: stagedMap.size,
    stageFile,
    formatMarkdownSnippet,
    clearAll,
    resolveUploadUrl,
    getActiveStagedParts,
    getUploadMetrics,
  }
}
