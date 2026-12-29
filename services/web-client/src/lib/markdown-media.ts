const UPLOAD_PREFIX = "upload://"

export const DEFAULT_ALLOWED_IMAGE_MIME_TYPES = new Set([
  "image/png",
  "image/jpeg",
  "image/gif",
  "image/webp",
])

export const DEFAULT_MAX_IMAGE_BYTES = 5 * 1024 * 1024
export const DEFAULT_MAX_REQUEST_BYTES = 24 * 1024 * 1024

function normalizeReferenceLabel(label: string): string {
  return label.trim().toLowerCase().replace(/\s+/g, " ")
}

/**
 * Strips fenced code blocks (` ``` ` / `~~~`), 4-space/tab indented code blocks,
 * and inline backtick code spans while preserving non-code Markdown and raw HTML.
 */
export function stripMarkdownCode(markdown: string): string {
  const normalized = markdown.replace(/\r\n?/g, "\n")
  const lines = normalized.split("\n")
  const nonCodeLines: string[] = []

  let activeFenceChar: "`" | "~" | null = null
  let activeFenceLen = 0
  let previousWasBlankOrCode = true

  for (const line of lines) {
    if (activeFenceChar !== null) {
      const closeMatch = line.match(
        new RegExp(`^ {0,3}(${activeFenceChar}{${activeFenceLen},})\\s*$`),
      )
      if (closeMatch) {
        activeFenceChar = null
        activeFenceLen = 0
      }
      nonCodeLines.push("")
      previousWasBlankOrCode = true
      continue
    }

    const openMatch = line.match(/^ {0,3}(`{3,}|~{3,})(.*)$/)
    if (openMatch) {
      const fence = openMatch[1]
      const info = openMatch[2]
      const char = fence[0] as "`" | "~"
      if (char === "~" || !info.includes("`")) {
        activeFenceChar = char
        activeFenceLen = fence.length
        nonCodeLines.push("")
        previousWasBlankOrCode = true
        continue
      }
    }

    if (previousWasBlankOrCode && /^(?: {4}|\t)/.test(line) && line.trim() !== "") {
      nonCodeLines.push("")
      previousWasBlankOrCode = true
      continue
    }

    previousWasBlankOrCode = line.trim() === ""
    nonCodeLines.push(line)
  }

  const blockStripped = nonCodeLines.join("\n")
  return blockStripped.replace(/(`+)([\s\S]*?)\1/g, (full, _ticks, inner: string) =>
    inner.includes("\n\n") ? full : " ",
  )
}

function parseReferenceDefinitions(scrubbedMarkdown: string): Map<string, string> {
  const map = new Map<string, string>()
  const defPattern = /^[ ]{0,3}\[([^\]]+)\]:[ \t]*(?:<([^>\n]+)>|([^\s\n]+))/gm
  for (const match of scrubbedMarkdown.matchAll(defPattern)) {
    const label = normalizeReferenceLabel(match[1])
    const url = (match[2] ?? match[3] ?? "").trim()
    if (label && url && !map.has(label)) {
      map.set(label, url)
    }
  }
  return map
}

function extractInlineImageDestinations(scrubbedMarkdown: string): string[] {
  const urls: string[] = []
  let index = 0

  while (index < scrubbedMarkdown.length) {
    const markerIndex = scrubbedMarkdown.indexOf("![", index)
    if (markerIndex === -1) {
      break
    }
    const closeBracket = scrubbedMarkdown.indexOf("]", markerIndex + 2)
    if (closeBracket === -1) {
      break
    }
    if (scrubbedMarkdown[closeBracket + 1] !== "(") {
      index = markerIndex + 2
      continue
    }

    let cursor = closeBracket + 2
    while (cursor < scrubbedMarkdown.length && /\s/.test(scrubbedMarkdown[cursor])) {
      cursor++
    }

    if (scrubbedMarkdown[cursor] === "<") {
      const endAngle = scrubbedMarkdown.indexOf(">", cursor + 1)
      if (endAngle !== -1) {
        urls.push(scrubbedMarkdown.slice(cursor + 1, endAngle).trim())
        index = endAngle + 1
        continue
      }
    }

    let depth = 0
    const destStart = cursor
    while (cursor < scrubbedMarkdown.length) {
      const ch = scrubbedMarkdown[cursor]
      if (ch === "\\") {
        cursor += 2
        continue
      }
      if (ch === "(") {
        depth++
      } else if (ch === ")") {
        if (depth === 0) {
          break
        }
        depth--
      } else if (/\s/.test(ch) && depth === 0) {
        break
      }
      cursor++
    }

    const dest = scrubbedMarkdown.slice(destStart, cursor).trim()
    if (dest) {
      urls.push(dest)
    }
    index = cursor + 1
  }

  return urls
}

function extractHtmlImgSrcs(scrubbedMarkdown: string): string[] {
  if (typeof DOMParser === "undefined") {
    return []
  }
  const doc = new DOMParser().parseFromString(scrubbedMarkdown, "text/html")
  const imgs = Array.from(doc.querySelectorAll("img[src]"))
  const urls: string[] = []
  for (const img of imgs) {
    if (img.closest("pre, code")) {
      continue
    }
    const src = img.getAttribute("src")?.trim()
    if (src) {
      urls.push(src)
    }
  }
  return urls
}

/**
 * Extracts active `upload://<key>` placeholders from Markdown (inline images,
 * reference images/definitions, and HTML `<img>` elements outside code blocks/spans).
 */
export function extractUploadKeys(markdown: string): string[] {
  if (!markdown || !markdown.includes(UPLOAD_PREFIX)) {
    return []
  }

  const scrubbed = stripMarkdownCode(markdown)
  const refDefs = parseReferenceDefinitions(scrubbed)
  const foundUrls: string[] = []

  foundUrls.push(...extractInlineImageDestinations(scrubbed))

  for (const match of scrubbed.matchAll(/!\[([^\]]*)\]\[([^\]]*)\]/g)) {
    const label = normalizeReferenceLabel(match[2] || match[1])
    const resolved = refDefs.get(label)
    if (resolved) {
      foundUrls.push(resolved)
    }
  }

  for (const match of scrubbed.matchAll(/!\[([^\]]+)\](?![[(])/g)) {
    const label = normalizeReferenceLabel(match[1])
    const resolved = refDefs.get(label)
    if (resolved) {
      foundUrls.push(resolved)
    }
  }

  foundUrls.push(...extractHtmlImgSrcs(scrubbed))

  const keys: string[] = []
  const seen = new Set<string>()
  for (const url of foundUrls) {
    const trimmed = url.trim()
    if (!trimmed.startsWith(UPLOAD_PREFIX)) {
      continue
    }
    const key = trimmed.slice(UPLOAD_PREFIX.length).trim()
    if (key && !seen.has(key)) {
      seen.add(key)
      keys.push(key)
    }
  }

  return keys
}

export function extractActiveUploadKeysFromFields(fields: readonly string[]): string[] {
  const uniqueKeys = new Set<string>()
  for (const field of fields) {
    for (const key of extractUploadKeys(field)) {
      uniqueKeys.add(key)
    }
  }
  return Array.from(uniqueKeys)
}
