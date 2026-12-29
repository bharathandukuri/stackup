import { useCallback, useEffect, useRef, useState } from "react"
import {
  DEFAULT_ALLOWED_IMAGE_MIME_TYPES,
  DEFAULT_MAX_IMAGE_BYTES,
  DEFAULT_MAX_REQUEST_BYTES,
  extractActiveUploadKeysFromFields,
} from "@/lib/markdown-media"

export interface StagedMediaPart {
  uploadKey: string
  file: File
}

export interface StagedMediaItem extends StagedMediaPart {
  objectUrl: string
}

export interface UseStagedMarkdownMediaOptions {
  maxImageBytes?: number
  maxRequestBytes?: number
  allowedMimeTypes?: ReadonlySet<string>
}

export function validateStagedImageFile(
  file: File,
  options: UseStagedMarkdownMediaOptions = {},
): void {
  const allowedTypes =
    options.allowedMimeTypes ?? DEFAULT_ALLOWED_IMAGE_MIME_TYPES
  const maxBytes = options.maxImageBytes ?? DEFAULT_MAX_IMAGE_BYTES

  const normalizedType = file.type.toLowerCase()
  if (!allowedTypes.has(normalizedType)) {
    throw new Error(
      `Unsupported image format "${file.name || normalizedType}". Allowed: PNG, JPEG, GIF, WebP.`,
    )
  }
  if (file.size > maxBytes) {
    const sizeMb = (file.size / (1024 * 1024)).toFixed(1)
    const maxMb = (maxBytes / (1024 * 1024)).toFixed(0)
    throw new Error(
      `Image "${file.name}" (${sizeMb} MB) exceeds the ${maxMb} MB per-image limit.`,
    )
  }
}

export function calculateMultipartPayloadBytes(
  payloadObject: Record<string, unknown>,
  stagedImages: readonly StagedMediaPart[] = [],
): number {
  const payloadBytes = new TextEncoder().encode(
    JSON.stringify(payloadObject),
  ).byteLength
  const mediaBytes = stagedImages.reduce((sum, item) => sum + item.file.size, 0)
  return payloadBytes + mediaBytes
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

/**
 * Generic hidden session-media manager for Markdown editors.
 * Keeps `blob:` Object URLs alive for the editing session (preserving `Ctrl+Z` Undo),
 * filtering to only referenced `upload://<key>` images on submit and revoking URLs on
 * explicit clear/save or unmount.
 */
export function useStagedMarkdownMedia(
  options: UseStagedMarkdownMediaOptions = {},
) {
  const maxImageBytes = options.maxImageBytes ?? DEFAULT_MAX_IMAGE_BYTES
  const maxRequestBytes = options.maxRequestBytes ?? DEFAULT_MAX_REQUEST_BYTES
  const allowedMimeTypes =
    options.allowedMimeTypes ?? DEFAULT_ALLOWED_IMAGE_MIME_TYPES

  const [stagedMap, setStagedMap] = useState<Map<string, StagedMediaItem>>(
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

  const stageFile = useCallback(
    (file: File): StagedMediaItem => {
      validateStagedImageFile(file, {
        maxImageBytes,
        allowedMimeTypes,
      })

      counterRef.current += 1
      const uploadKey = createUploadKey(counterRef.current)
      const objectUrl = URL.createObjectURL(file)
      const item: StagedMediaItem = { uploadKey, file, objectUrl }

      const next = new Map(stagedMapRef.current)
      next.set(uploadKey, item)
      stagedMapRef.current = next
      setStagedMap(next)

      return item
    },
    [allowedMimeTypes, maxImageBytes],
  )

  const formatMarkdownSnippet = useCallback((item: StagedMediaItem) => {
    const alt = sanitizeAltText(item.file.name)
    return `![${alt}](upload://${item.uploadKey})`
  }, [])

  const clearAll = useCallback(() => {
    revokeAll()
    const empty = new Map<string, StagedMediaItem>()
    stagedMapRef.current = empty
    setStagedMap(empty)
  }, [revokeAll])

  const resolveUploadUrl = useCallback((uploadKey: string): string | null => {
    return stagedMapRef.current.get(uploadKey)?.objectUrl ?? null
  }, [])

  const getActiveStagedParts = useCallback(
    (markdownFields: readonly string[]): StagedMediaPart[] => {
      const activeKeys = extractActiveUploadKeysFromFields(markdownFields)
      const parts: StagedMediaPart[] = []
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
      const totalBytes = calculateMultipartPayloadBytes(
        payloadObject,
        activeParts,
      )
      return {
        activeParts,
        activeCount: activeParts.length,
        totalBytes,
        maxBytes: maxRequestBytes,
        exceedsLimit: totalBytes > maxRequestBytes,
      }
    },
    [getActiveStagedParts, maxRequestBytes],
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
