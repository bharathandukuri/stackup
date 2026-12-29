import { afterEach, beforeAll, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { ThemeProvider } from "@/components/theme-provider"
import { MarkdownEditor } from "@/components/ui/markdown-editor"
import { MarkdownRenderer } from "@/components/ui/markdown-renderer"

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

afterEach(() => {
  cleanup()
})

function renderWithTheme(ui: React.ReactElement) {
  return render(<ThemeProvider defaultTheme="light">{ui}</ThemeProvider>)
}

describe("MarkdownRenderer HTML sanitization, math, and code highlighting", () => {
  const mixedPayload = [
    '<div class="safe-html" style="position:fixed;inset:0;background:red">Safe <strong>HTML</strong></div>',
    "<script>window.__xss = true;</script>",
    '<iframe src="https://evil.example.com/embed"></iframe>',
    "<style>body { display: none; }</style>",
    '<picture><source srcset="https://cdn.example.com/source.png" /><img src="https://cdn.example.com/diagram.png" srcset="https://cdn.example.com/2x.png 2x" onerror="alert(1)" alt="Diagram" /></picture>',
    '<img src="/api/media/123e4567-e89b-12d3-a456-426614174000" alt="Internal" />',
    '<img src="http://insecure.example.com/plain.png" alt="Insecure" />',
    '<a href="javascript:alert(1)" onclick="alert(2)">Bad JS Link</a>',
    "",
    "[Bad MD JS Link](javascript:alert(3))",
    "",
    "Inline math $a^2 + b^2 = c^2$ and block:",
    "",
    "$$",
    "\\frac{1}{2}",
    "$$",
    "",
    "```ts",
    "const answer: number = 42",
    "```",
  ].join("\n")

  it("strips dangerous HTML/attributes/URLs while keeping safe HTML, https/internal images, math, and code block language classes", () => {
    const { container } = renderWithTheme(
      <MarkdownRenderer content={mixedPayload} />,
    )

    // Dangerous tags completely removed
    expect(container.querySelector("script")).toBeNull()
    expect(container.querySelector("iframe")).toBeNull()
    expect(container.querySelector("style")).toBeNull()
    expect(container.querySelector("source")).toBeNull()

    // Safe HTML preserved, inline style stripped
    const strong = container.querySelector("strong")
    expect(strong?.textContent).toBe("HTML")
    const safeDiv = strong?.closest("div")
    expect(safeDiv?.getAttribute("style")).toBeNull()

    // Images: https and /api/media kept; http, srcset, and onerror stripped
    const imgs = Array.from(container.querySelectorAll("img"))
    const diagramImg = imgs.find((img) => img.getAttribute("alt") === "Diagram")
    expect(diagramImg?.getAttribute("src")).toBe(
      "https://cdn.example.com/diagram.png",
    )
    expect(diagramImg?.getAttribute("srcset")).toBeNull()
    expect(diagramImg?.getAttribute("onerror")).toBeNull()

    const internalImg = imgs.find((img) => img.getAttribute("alt") === "Internal")
    expect(internalImg?.getAttribute("src")).toBe(
      "/api/media/123e4567-e89b-12d3-a456-426614174000",
    )

    const insecureImg = imgs.find((img) => img.getAttribute("alt") === "Insecure")
    expect(insecureImg?.getAttribute("src")).toBeNull()

    // javascript: links & onclick stripped
    const links = Array.from(container.querySelectorAll("a"))
    for (const link of links) {
      expect(link.getAttribute("href")).toBeNull()
      expect(link.getAttribute("onclick")).toBeNull()
    }

    // KaTeX math rendered (both inline and display)
    expect(container.querySelectorAll(".katex").length).toBeGreaterThanOrEqual(2)

    // Code block language-ts preserved through rehype-sanitize into MarkdownCodeBlock
    expect(
      container.querySelector('[data-slot="code-block-title"]')?.textContent,
    ).toBe("ts")
    expect(
      container.querySelector('[data-slot="code-block-content"]')?.textContent,
    ).toContain("const answer: number = 42")
  })

  it("applies the same sanitization inside MarkdownEditor preview", () => {
    const { container } = renderWithTheme(
      <MarkdownEditor defaultMode="preview" value={mixedPayload} />,
    )

    expect(container.querySelector("script")).toBeNull()
    expect(container.querySelector("iframe")).toBeNull()
    expect(container.querySelector("source")).toBeNull()

    const diagramImg = Array.from(container.querySelectorAll("img")).find(
      (img) => img.getAttribute("alt") === "Diagram",
    )
    expect(diagramImg?.getAttribute("srcset")).toBeNull()
    expect(diagramImg?.getAttribute("onerror")).toBeNull()

    expect(container.querySelectorAll(".katex").length).toBeGreaterThanOrEqual(2)
    expect(container.textContent).toContain("const answer: number = 42")
  })

  it("blocks upload:// images in standard viewer mode but resolves them in editor preview while keeping XSS sanitization", () => {
    const uploadContent = [
      "![Staged](upload://staged-key-1)",
      '<img src="upload://staged-key-2" onerror="alert(1)" srcset="https://evil.com/2x.png 2x" alt="HTML staged" />',
      '<img src="blob:https://evil.example/untrusted" alt="Raw blob" />',
      '<a href="upload://staged-key-1">Link to upload</a>',
      "<script>window.__xss2 = true;</script>",
    ].join("\n")

    // Viewer mode (no resolveUploadUrl): upload:// URLs stripped
    const viewerResult = renderWithTheme(
      <MarkdownRenderer content={uploadContent} />,
    )
    const viewerImgs = Array.from(viewerResult.container.querySelectorAll("img"))
    expect(
      viewerImgs.find((img) => img.getAttribute("alt") === "Staged")?.getAttribute("src"),
    ).toBeNull()
    expect(
      viewerImgs.find((img) => img.getAttribute("alt") === "HTML staged")?.getAttribute("src"),
    ).toBeNull()

    cleanup()

    // Editor preview mode (resolveUploadUrl supplied): upload:// resolves to blob:, raw blob: & XSS still blocked
    const previewResult = renderWithTheme(
      <MarkdownEditor
        defaultMode="preview"
        value={uploadContent}
        resolveUploadUrl={(key) => `blob:http://localhost/${key}`}
      />,
    )
    const previewContainer = previewResult.container
    expect(previewContainer.querySelector("script")).toBeNull()

    const previewImgs = Array.from(previewContainer.querySelectorAll("img"))
    expect(
      previewImgs.find((img) => img.getAttribute("alt") === "Staged")?.getAttribute("src"),
    ).toBe("blob:http://localhost/staged-key-1")

    const htmlStagedImg = previewImgs.find(
      (img) => img.getAttribute("alt") === "HTML staged",
    )
    expect(htmlStagedImg?.getAttribute("src")).toBe(
      "blob:http://localhost/staged-key-2",
    )
    expect(htmlStagedImg?.getAttribute("onerror")).toBeNull()
    expect(htmlStagedImg?.getAttribute("srcset")).toBeNull()

    expect(
      previewImgs.find((img) => img.getAttribute("alt") === "Raw blob")?.getAttribute("src"),
    ).toBeNull()

    const link = previewContainer.querySelector("a")
    expect(link?.getAttribute("href")).toBeNull()
  })

  it("renders GitHub-style alert callouts cleanly while sanitizing HTML inside", () => {
    const content = [
      "> [!NOTE]",
      "> Watch out for <script>alert(1)</script> edge cases.",
      "",
      "> [!WARNING] Check boundary conditions.",
    ].join("\n")

    const { container } = renderWithTheme(<MarkdownRenderer content={content} />)

    expect(container.querySelector("script")).toBeNull()
    const callouts = container.querySelectorAll('[data-slot="markdown-callout"]')
    expect(callouts).toHaveLength(2)
    expect(callouts[0]?.getAttribute("data-callout")).toBe("note")
    expect(callouts[0]?.textContent).toContain("Watch out for")
    expect(callouts[0]?.textContent).not.toContain("[!NOTE]")
    expect(callouts[1]?.getAttribute("data-callout")).toBe("warning")
    expect(callouts[1]?.textContent).toContain("Check boundary conditions.")
  })

  it("assigns non-colliding heading IDs across multiple MarkdownRenderer instances", () => {
    const { container } = renderWithTheme(
      <div>
        <MarkdownRenderer content={"# Problem Overview\n\nFirst"} />
        <MarkdownRenderer content={"# Problem Overview\n\nSecond"} />
      </div>,
    )

    const headings = Array.from(container.querySelectorAll("h1"))
    expect(headings).toHaveLength(2)
    const id0 = headings[0]?.getAttribute("id")
    const id1 = headings[1]?.getAttribute("id")
    expect(id0).toBeTruthy()
    expect(id1).toBeTruthy()
    expect(id0).not.toBe(id1)
    expect(id0).toMatch(/problem-overview$/)
    expect(id1).toMatch(/problem-overview$/)
  })

  it("parses alt|widthPx hints and opens a lightbox dialog on image click", async () => {
    const { container } = renderWithTheme(
      <MarkdownRenderer content="![Architecture|320](https://example.com/arch.png)" />,
    )

    const img = container.querySelector("img")
    expect(img).toBeTruthy()
    expect(img?.getAttribute("alt")).toBe("Architecture")
    expect(img?.style.width).toBe("320px")

    const zoomBtn = screen.getByRole("button", { name: /Zoom image: Architecture/i })
    fireEvent.click(zoomBtn)

    const dialog = await screen.findByRole("dialog")
    expect(dialog.textContent).toContain("Architecture")
    expect(dialog.querySelector("img")?.getAttribute("src")).toBe(
      "https://example.com/arch.png",
    )
  })
})
