import type { Element, Root, Text } from "hast"
import { visit } from "unist-util-visit"

export const ALERT_TYPES = [
  "NOTE",
  "TIP",
  "IMPORTANT",
  "WARNING",
  "CAUTION",
] as const

export type AlertType = (typeof ALERT_TYPES)[number]

const ALERT_MARKER_RE = /^\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)\](?:[ \t]*\r?\n|[ \t]+)?/

/**
 * Rehype plugin that transforms GitHub-style alert blockquotes (`> [!NOTE]`,
 * `> [!TIP]`, `> [!IMPORTANT]`, `> [!WARNING]`, `> [!CAUTION]`) into
 * `<div data-callout-type="...">` elements after HTML sanitization.
 */
export function rehypeAlerts() {
  return (tree: Root) => {
    visit(tree, "element", (node: Element) => {
      if (node.tagName !== "blockquote") return

      const firstParagraphIndex = node.children.findIndex(
        (child) => child.type === "element" && child.tagName === "p",
      )
      if (firstParagraphIndex === -1) return

      const firstParagraph = node.children[firstParagraphIndex] as Element
      const firstChild = firstParagraph.children[0]
      if (!firstChild || firstChild.type !== "text") return

      const match = ALERT_MARKER_RE.exec(firstChild.value)
      if (!match) return

      const alertType = match[1] as AlertType
      const remaining = firstChild.value.slice(match[0].length)

      if (remaining.length > 0) {
        ;(firstChild as Text).value = remaining
      } else {
        firstParagraph.children.shift()
        // Drop a leading <br> left behind when the marker was followed by a soft/hard break.
        const nextChild = firstParagraph.children[0]
        if (nextChild?.type === "element" && nextChild.tagName === "br") {
          firstParagraph.children.shift()
        }
      }

      if (firstParagraph.children.length === 0) {
        node.children.splice(firstParagraphIndex, 1)
      }

      node.tagName = "div"
      node.properties = {
        ...node.properties,
        dataCalloutType: alertType,
      }
    })
  }
}
