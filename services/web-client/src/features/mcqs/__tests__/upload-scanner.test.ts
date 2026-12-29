import { describe, expect, it } from "vitest"
import {
  extractActiveUploadKeysFromFields,
  extractUploadKeys,
} from "@/features/mcqs/utils/upload-scanner"

describe("upload-scanner", () => {
  it("extracts inline, reference, and HTML upload:// image keys while ignoring code blocks and inline code", () => {
    const markdown = [
      "Look at ![chart](upload://key-inline) and <img src='upload://key-html' alt='x' />.",
      "",
      "Reference image: ![ref][ diagram-ref ]",
      "",
      "[diagram-ref]: upload://key-ref",
      "",
      "Inline code `![ignored](upload://ignored-inline)` and `<img src=\"upload://ignored-html-inline\" />`.",
      "",
      "```markdown",
      "![ignored block](upload://ignored-fenced)",
      '<img src="upload://ignored-fenced-html" />',
      "```",
      "",
      "~~~",
      "![ignored tilde](upload://ignored-tilde)",
      "~~~",
      "",
      "<pre><img src=\"upload://ignored-pre\" /></pre>",
      "<code><img src=\"upload://ignored-code\" /></code>",
    ].join("\n")

    expect(extractUploadKeys(markdown)).toEqual([
      "key-inline",
      "key-ref",
      "key-html",
    ])
  })

  it("deduplicates an upload key referenced across multiple fields and omits removed keys", () => {
    const keys = extractActiveUploadKeysFromFields([
      "Prompt uses ![shared](upload://shared-1)",
      "Explanation also shows <img src=\"upload://shared-1\" /> and ![extra](upload://extra-2)",
      "Option A plain text without removed key",
    ])

    expect(keys).toEqual(["shared-1", "extra-2"])
  })

  it("ignores /api/media/ URLs and external https images", () => {
    const keys = extractActiveUploadKeysFromFields([
      "![Existing](/api/media/123e4567-e89b-12d3-a456-426614174000)",
      "![CDN](https://cdn.example.com/chart.png)",
    ])

    expect(keys).toEqual([])
  })
})
