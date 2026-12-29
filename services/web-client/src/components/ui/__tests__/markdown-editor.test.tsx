import * as React from "react"
import { isolateHistory, redo, undo } from "@codemirror/commands"
import { EditorView } from "@codemirror/view"
import {
  act,
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react"
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest"
import { ThemeProvider } from "@/components/theme-provider"
import { MarkdownEditor } from "@/components/ui/markdown-editor"
import { TOOLBAR_PRESETS } from "@/components/ui/markdown-toolbar-config"

vi.mock("@/components/ui/photo-editor-dialog", () => ({
  PhotoEditorDialog: ({
    open,
    onOpenChange,
    onSave,
    file,
  }: {
    open: boolean
    onOpenChange: (open: boolean) => void
    onSave: (file: File) => void
    file: File | null
  }) =>
    open ? (
      <div role="dialog" aria-label="Mock Photo Editor">
        <span>{file?.name}</span>
        <button type="button" onClick={() => onOpenChange(false)}>
          Cancel Photo
        </button>
        {file && (
          <button type="button" onClick={() => onSave(file)}>
            Apply Photo
          </button>
        )}
      </div>
    ) : null,
}))

function renderWithTheme(ui: React.ReactElement) {
  return render(<ThemeProvider defaultTheme="light">{ui}</ThemeProvider>)
}

beforeAll(() => {
  if (
    typeof Range !== "undefined" &&
    typeof Range.prototype.getClientRects !== "function"
  ) {
    Range.prototype.getClientRects = () => [] as unknown as DOMRectList
  }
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
  vi.restoreAllMocks()
})

describe("MarkdownEditor (CodeMirror)", () => {
  it("supports toolbar presets, undo/redo, and restores deleted upload:// image previews on undo", async () => {
    const onChange = vi.fn()
    const blobUrl = "blob:http://localhost/diagram-key-1"

    function Harness() {
      const [val, setVal] = React.useState("Hello ")
      return (
        <MarkdownEditor
          aria-label="Prompt"
          value={val}
          defaultMode="split"
          resolveUploadUrl={(key) => (key === "key-1" ? blobUrl : null)}
          onStageImages={() => ["![Diagram](upload://key-1)"]}
          onChange={(next) => {
            onChange(next)
            setVal(next)
          }}
        />
      )
    }

    const { container } = renderWithTheme(<Harness />)
    const textbox = await screen.findByRole("textbox", { name: /Prompt/i })
    const view = EditorView.findFromDOM(textbox)!
    expect(view).toBeTruthy()

    // Move cursor to end and apply Bold preset from toolbar
    act(() => {
      view.dispatch({ selection: { anchor: 6, head: 6 } })
    })
    fireEvent.click(screen.getByRole("button", { name: /Bold/i }))

    await waitFor(() => {
      expect(view.state.doc.toString()).toBe("Hello **bold text**")
    })

    // Paste an image and verify preview resolves upload:// -> blob:
    const file = new File(["png"], "diagram.png", { type: "image/png" })
    fireEvent.paste(textbox, { clipboardData: { files: [file] } })

    await waitFor(() => {
      expect(view.state.doc.toString()).toContain("![Diagram](upload://key-1)")
      expect(
        container.querySelector('img[alt="Diagram"]')?.getAttribute("src"),
      ).toBe(blobUrl)
    })

    // Delete the image markdown as a distinct edit, then click toolbar Undo and verify preview is restored
    act(() => {
      const doc = view.state.doc.toString()
      const idx = doc.indexOf("![Diagram]")
      view.dispatch({
        changes: { from: idx, to: doc.length, insert: "" },
        annotations: isolateHistory.of("before"),
      })
    })
    await waitFor(() => {
      expect(container.querySelector('img[alt="Diagram"]')).toBeNull()
    })

    fireEvent.click(screen.getByRole("button", { name: /Undo/i }))
    await waitFor(() => {
      expect(view.state.doc.toString()).toContain("![Diagram](upload://key-1)")
      expect(
        container.querySelector('img[alt="Diagram"]')?.getAttribute("src"),
      ).toBe(blobUrl)
    })

    // Redo button re-applies the deletion
    fireEvent.click(screen.getByRole("button", { name: /Redo/i }))
    await waitFor(() => {
      expect(view.state.doc.toString()).not.toContain("upload://key-1")
    })
  })

  it("supports Enter list continuation, Tab/Shift+Tab indentation, and Esc then Tab focus exit", async () => {
    renderWithTheme(
      <div>
        <MarkdownEditor aria-label="List Editor" defaultValue="- First item" />
        <button type="button">After Editor</button>
      </div>,
    )

    const textbox = await screen.findByRole("textbox", { name: /List Editor/i })
    const view = EditorView.findFromDOM(textbox)!

    // Put cursor at end of "- First item" and press Enter
    act(() => {
      view.dispatch({
        selection: { anchor: view.state.doc.length, head: view.state.doc.length },
      })
    })
    fireEvent.keyDown(textbox, { key: "Enter" })
    expect(view.state.doc.toString()).toBe("- First item\n- ")

    // Tab indents, Shift+Tab outdents
    const tabBeforeEsc = new KeyboardEvent("keydown", {
      key: "Tab",
      bubbles: true,
      cancelable: true,
    })
    act(() => {
      textbox.dispatchEvent(tabBeforeEsc)
    })
    expect(tabBeforeEsc.defaultPrevented).toBe(true)
    expect(view.state.doc.toString()).toBe("- First item\n  - ")

    const shiftTab = new KeyboardEvent("keydown", {
      key: "Tab",
      shiftKey: true,
      bubbles: true,
      cancelable: true,
    })
    act(() => {
      textbox.dispatchEvent(shiftTab)
    })
    expect(shiftTab.defaultPrevented).toBe(true)
    expect(view.state.doc.toString()).toBe("- First item\n- ")

    // Esc then Tab lets browser move focus out (not defaultPrevented)
    act(() => {
      textbox.dispatchEvent(
        new KeyboardEvent("keydown", { key: "Escape", bubbles: true }),
      )
    })
    const tabAfterEsc = new KeyboardEvent("keydown", {
      key: "Tab",
      bubbles: true,
      cancelable: true,
    })
    act(() => {
      textbox.dispatchEvent(tabAfterEsc)
    })
    expect(tabAfterEsc.defaultPrevented).toBe(false)
  })

  it("handles optional enablePhotoEditor and inserts nothing when cancelled", async () => {
    const onStageImages = vi.fn(() => ["![Picked](upload://p1)"])
    const { container } = renderWithTheme(
      <MarkdownEditor
        aria-label="Photo Markdown"
        enablePhotoEditor
        defaultValue="Start "
        onStageImages={onStageImages}
      />,
    )

    const textbox = await screen.findByRole("textbox", {
      name: /Photo Markdown/i,
    })
    const view = EditorView.findFromDOM(textbox)!
    const fileInput = container.querySelector(
      'input[type="file"]',
    ) as HTMLInputElement
    expect(fileInput).toBeTruthy()

    const file = new File(["img"], "photo.png", { type: "image/png" })
    fireEvent.change(fileInput, { target: { files: [file] } })

    const dialog = await screen.findByRole("dialog", {
      name: /Mock Photo Editor/i,
    })
    expect(dialog.textContent).toContain("photo.png")

    // Cancelling inserts nothing and does not call onStageImages
    fireEvent.click(screen.getByRole("button", { name: /Cancel Photo/i }))
    await waitFor(() => {
      expect(screen.queryByRole("dialog")).toBeNull()
    })
    expect(onStageImages).not.toHaveBeenCalled()
    expect(view.state.doc.toString()).toBe("Start ")
  })

  it("prevents external value updates (load or conflict reload) from being undoable back to empty or stale text", async () => {
    function ExternalSyncHarness() {
      const [val, setVal] = React.useState("")
      return (
        <div>
          <MarkdownEditor
            aria-label="Synced Editor"
            value={val}
            onChange={setVal}
          />
          <button type="button" onClick={() => setVal("Loaded MCQ text")}>
            Load MCQ
          </button>
          <button type="button" onClick={() => setVal("Reloaded server text")}>
            Reload Latest
          </button>
        </div>
      )
    }

    renderWithTheme(<ExternalSyncHarness />)
    const textbox = await screen.findByRole("textbox", {
      name: /Synced Editor/i,
    })
    const view = EditorView.findFromDOM(textbox)!

    // Load MCQ externally
    fireEvent.click(screen.getByRole("button", { name: /Load MCQ/i }))
    await waitFor(() => {
      expect(view.state.doc.toString()).toBe("Loaded MCQ text")
    })

    // Undoing must NOT revert to empty document
    act(() => {
      undo(view)
    })
    expect(view.state.doc.toString()).toBe("Loaded MCQ text")

    // User makes a local stale edit, then reloads latest from server
    act(() => {
      view.dispatch({
        changes: { from: view.state.doc.length, insert: " (stale)" },
      })
    })
    expect(view.state.doc.toString()).toBe("Loaded MCQ text (stale)")

    fireEvent.click(screen.getByRole("button", { name: /Reload Latest/i }))
    await waitFor(() => {
      expect(view.state.doc.toString()).toBe("Reloaded server text")
    })

    // Undoing must NOT revert back to the stale edit
    act(() => {
      undo(view)
    })
    expect(view.state.doc.toString()).toBe("Reloaded server text")
    act(() => {
      redo(view)
    })
    expect(view.state.doc.toString()).toBe("Reloaded server text")
  })

  it("renders minimal, simple, and all toolbar presets accurately and gates image on onStageImages", async () => {
    const { rerender } = renderWithTheme(
      <MarkdownEditor
        aria-label="Preset Editor"
        toolbar="minimal"
        onStageImages={() => []}
      />,
    )
    await screen.findByRole("textbox", { name: /Preset Editor/i })

    expect(screen.getByRole("button", { name: /Bold/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Italic/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Inline code/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Inline math/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Insert link/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Insert image/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Undo/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Redo/i })).toBeTruthy()
    expect(screen.queryByRole("button", { name: /Bullet list/i })).toBeNull()
    expect(screen.queryByRole("button", { name: /Blockquote/i })).toBeNull()
    expect(screen.queryByRole("button", { name: /Heading level/i })).toBeNull()
    expect(screen.queryByRole("button", { name: /Insert table/i })).toBeNull()

    rerender(
      <ThemeProvider defaultTheme="light">
        <MarkdownEditor
          aria-label="Preset Editor"
          toolbar="simple"
          onStageImages={() => []}
        />
      </ThemeProvider>,
    )
    expect(screen.getByRole("button", { name: /Bullet list/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Numbered list/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Checklist/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Blockquote/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Block math/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /^Code$/i })).toBeTruthy()
    expect(screen.queryByRole("button", { name: /Heading level/i })).toBeNull()
    expect(screen.queryByRole("button", { name: /Insert table/i })).toBeNull()

    rerender(
      <ThemeProvider defaultTheme="light">
        <MarkdownEditor aria-label="Preset Editor" toolbar="all" />
      </ThemeProvider>,
    )
    expect(screen.getByRole("button", { name: /Heading level/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Strikethrough/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /^Math$/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Insert table/i })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Insert callout/i })).toBeTruthy()
    // No onStageImages -> image button is hidden even in "all"
    expect(screen.queryByRole("button", { name: /Insert image/i })).toBeNull()
  })

  it("supports custom toolbar arrays, deduplicates items/separators, and keeps paste working when toolbar is empty", async () => {
    const onStageImages = vi.fn(() => ["![Pasted](upload://pasted-1)"])
    const { container, rerender } = renderWithTheme(
      <MarkdownEditor
        aria-label="Custom Toolbar Editor"
        toolbar={[
          "separator",
          "table",
          "bold",
          "bold",
          "separator",
          "separator",
          ...TOOLBAR_PRESETS.minimal,
          "separator",
        ]}
        onStageImages={onStageImages}
      />,
    )

    const textbox = await screen.findByRole("textbox", {
      name: /Custom Toolbar Editor/i,
    })
    const toolbarEl = container.querySelector('[data-slot="markdown-toolbar"]')!
    expect(toolbarEl).toBeTruthy()

    // Order preserved ("table" first, then "bold"), duplicates ignored
    const labels = Array.from(toolbarEl.querySelectorAll("button")).map((b) =>
      b.getAttribute("aria-label"),
    )
    expect(labels[0]).toBe("Insert table")
    expect(labels.filter((l) => l?.startsWith("Bold"))).toHaveLength(1)

    // No leading/trailing/repeated separators
    const children = Array.from(toolbarEl.children).filter(
      (el) => el.tagName !== "INPUT",
    )
    expect(children[0]?.tagName).not.toBe("SPAN")
    expect(children[children.length - 1]?.tagName).not.toBe("SPAN")
    for (let i = 1; i < children.length; i++) {
      expect(
        children[i]?.tagName === "SPAN" && children[i - 1]?.tagName === "SPAN",
      ).toBe(false)
    }

    // Empty array hides toolbar while paste still stages images
    rerender(
      <ThemeProvider defaultTheme="light">
        <MarkdownEditor
          aria-label="Custom Toolbar Editor"
          toolbar={[]}
          onStageImages={onStageImages}
        />
      </ThemeProvider>,
    )
    expect(container.querySelector('[data-slot="markdown-toolbar"]')).toBeNull()

    const file = new File(["img"], "hidden-toolbar.png", { type: "image/png" })
    fireEvent.paste(textbox, { clipboardData: { files: [file] } })

    const view = EditorView.findFromDOM(textbox)!
    await waitFor(() => {
      expect(view.state.doc.toString()).toContain("![Pasted](upload://pasted-1)")
    })
  })

  it("inserts a formatted markdown link via LinkInsertPopover", async () => {
    renderWithTheme(
      <MarkdownEditor aria-label="Link Editor" defaultValue="Read " />,
    )
    const textbox = await screen.findByRole("textbox", { name: /Link Editor/i })
    const view = EditorView.findFromDOM(textbox)!

    act(() => {
      view.dispatch({ selection: { anchor: 5, head: 5 } })
    })

    fireEvent.click(screen.getByRole("button", { name: /Insert link/i }))
    const labelInput = await screen.findByPlaceholderText(/^Documentation$/i)
    const urlInput = screen.getByPlaceholderText(/https:\/\/example\.com/i)

    fireEvent.change(labelInput, { target: { value: "Docs" } })
    fireEvent.change(urlInput, { target: { value: "https://example.com/docs" } })
    fireEvent.click(screen.getByText("Insert link"))

    await waitFor(() => {
      expect(view.state.doc.toString()).toBe("Read [Docs](https://example.com/docs)")
    })
  })
})
