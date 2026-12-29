export type ToolbarItem =
  | "undo"
  | "redo"
  | "heading"
  | "bold"
  | "italic"
  | "strikethrough"
  | "code"
  | "inlineMath"
  | "blockMath"
  | "math"
  | "bulletList"
  | "orderedList"
  | "checklist"
  | "quote"
  | "codeBlock"
  | "link"
  | "image"
  | "table"
  | "callout"
  | "separator"

export type ToolbarPreset = "all" | "simple" | "minimal"

export type ToolbarConfig = ToolbarPreset | ToolbarItem[]

const MINIMAL_ITEMS: readonly ToolbarItem[] = [
  "undo",
  "redo",
  "separator",
  "bold",
  "italic",
  "code",
  "inlineMath",
  "separator",
  "link",
  "image",
]

const SIMPLE_ITEMS: readonly ToolbarItem[] = [
  "undo",
  "redo",
  "separator",
  "bold",
  "italic",
  "code",
  "inlineMath",
  "blockMath",
  "separator",
  "bulletList",
  "orderedList",
  "checklist",
  "quote",
  "separator",
  "codeBlock",
  "link",
  "image",
]

const ALL_ITEMS: readonly ToolbarItem[] = [
  "undo",
  "redo",
  "separator",
  "heading",
  "bold",
  "italic",
  "strikethrough",
  "code",
  "separator",
  "bulletList",
  "orderedList",
  "checklist",
  "quote",
  "separator",
  "codeBlock",
  "math",
  "link",
  "image",
  "table",
  "callout",
]

export const TOOLBAR_PRESETS: Record<ToolbarPreset, readonly ToolbarItem[]> = {
  minimal: MINIMAL_ITEMS,
  simple: SIMPLE_ITEMS,
  all: ALL_ITEMS,
}

/**
 * Resolves a preset name or custom `ToolbarItem[]` into a deduplicated list
 * without leading, trailing, or consecutive `"separator"` entries.
 */
export function resolveToolbarItems(
  config: ToolbarConfig = "all",
  options: { canInsertImage: boolean },
): ToolbarItem[] {
  const raw = Array.isArray(config) ? config : TOOLBAR_PRESETS[config]
  const seen = new Set<ToolbarItem>()
  const result: ToolbarItem[] = []

  for (const item of raw) {
    if (item === "separator") {
      if (result.length > 0 && result[result.length - 1] !== "separator") {
        result.push("separator")
      }
      continue
    }

    if (item === "image" && !options.canInsertImage) {
      continue
    }

    if (seen.has(item)) {
      continue
    }
    seen.add(item)
    result.push(item)
  }

  while (result.length > 0 && result[result.length - 1] === "separator") {
    result.pop()
  }

  return result
}
