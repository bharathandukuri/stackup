import { useRef, useState } from "react"
import { isolateHistory, undo } from "@codemirror/commands"
import type { EditorView } from "@codemirror/view"
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest"
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react"
import { z } from "zod"
import { useAppForm } from "@/components/form"
import { ThemeProvider } from "@/components/theme-provider"
import { CodeEditor, type CodeEditorHandle } from "@/components/ui/code-editor"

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
  vi.clearAllMocks()
})

function renderWithTheme(ui: React.ReactElement) {
  return render(<ThemeProvider defaultTheme="light">{ui}</ThemeProvider>)
}

describe("CodeEditor & FormCodeEditor", () => {
  it("calls onChange once on user edits, ignores external value sync, and preserves cursor and undo across controlled re-renders", async () => {
    const onChange = vi.fn()
    let latestView: EditorView | null = null

    function ControlledWrapper({ externalText }: { externalText?: string }) {
      const [val, setVal] = useState("hello")
      const effective = externalText !== undefined ? externalText : val
      return (
        <CodeEditor
          id="controlled-editor"
          value={effective}
          onChange={(next) => {
            onChange(next)
            setVal(next)
          }}
          onViewReady={(view) => {
            latestView = view
          }}
        />
      )
    }

    const { rerender } = renderWithTheme(<ControlledWrapper />)

    const textbox = await screen.findByRole("textbox")
    await waitFor(() => {
      expect(latestView).not.toBeNull()
    })
    const view = latestView!

    // Place cursor at index 5 ("hello|"), simulate user typing " world"
    view.dispatch({
      changes: { from: 5, to: 5, insert: " world" },
      selection: { anchor: 11 },
    })

    expect(onChange).toHaveBeenCalledTimes(1)
    expect(onChange).toHaveBeenCalledWith("hello world")
    expect(view.state.doc.toString()).toBe("hello world")
    expect(view.state.selection.main.head).toBe(11)

    // Move cursor to index 5 ("hello| world"), type "!" -> controlled re-render must preserve cursor & undo history
    view.dispatch({
      changes: { from: 5, to: 5, insert: "!" },
      selection: { anchor: 6 },
      annotations: isolateHistory.of("full"),
    })
    expect(onChange).toHaveBeenCalledTimes(2)
    expect(onChange).toHaveBeenLastCalledWith("hello! world")
    expect(view.state.selection.main.head).toBe(6)

    // Undo reverts "!" back to "hello world" (proving controlled re-renders did not wipe undo stack)
    const undone = undo(view)
    expect(undone).toBe(true)
    expect(view.state.doc.toString()).toBe("hello world")
    expect(onChange).toHaveBeenCalledTimes(3)
    expect(onChange).toHaveBeenLastCalledWith("hello world")

    // External value update must NOT invoke onChange
    onChange.mockClear()
    rerender(
      <ThemeProvider defaultTheme="light">
        <ControlledWrapper externalText="reset externally" />
      </ThemeProvider>,
    )
    await waitFor(() => {
      expect(view.state.doc.toString()).toBe("reset externally")
    })
    expect(onChange).not.toHaveBeenCalled()
    expect(textbox.getAttribute("id")).toBe("controlled-editor")
  })

  it("indents on Tab normally, lets Esc then Tab escape without indenting, and destroys EditorView on unmount", async () => {
    const viewReady = vi.fn()
    let currentView: EditorView | null = null
    const handleRef: { current: CodeEditorHandle | null } = { current: null }

    function EditorWithRef() {
      const ref = useRef<CodeEditorHandle | null>(null)
      return (
        <CodeEditor
          ref={(instance) => {
            ref.current = instance
            handleRef.current = instance
          }}
          id="esc-tab-editor"
          defaultValue="line 1"
          onViewReady={(v) => {
            currentView = v
            viewReady(v)
          }}
        />
      )
    }

    const { unmount } = renderWithTheme(<EditorWithRef />)

    const textbox = await screen.findByRole("textbox")
    await waitFor(() => {
      expect(currentView).not.toBeNull()
    })

    // Normal Tab inserts indentation (defaultPrevented = true)
    currentView!.dispatch({ selection: { anchor: 0 } })
    const normalTabEvent = new KeyboardEvent("keydown", {
      key: "Tab",
      bubbles: true,
      cancelable: true,
    })
    textbox.dispatchEvent(normalTabEvent)
    expect(normalTabEvent.defaultPrevented).toBe(true)
    expect(currentView!.state.doc.toString()).toBe("  line 1")

    // Esc then Tab does NOT preventDefault or indent -> allows browser focus to exit
    fireEvent.keyDown(textbox, { key: "Escape" })
    const escapeTabEvent = new KeyboardEvent("keydown", {
      key: "Tab",
      bubbles: true,
      cancelable: true,
    })
    textbox.dispatchEvent(escapeTabEvent)
    expect(escapeTabEvent.defaultPrevented).toBe(false)
    expect(currentView!.state.doc.toString()).toBe("  line 1")

    unmount()
    expect(viewReady).toHaveBeenLastCalledWith(null)
    expect(document.querySelector(".cm-editor")).toBeNull()
  })

  it("propagates FormCodeEditor label association and aria-invalid directly to the focusable textbox", async () => {
    const schema = z.object({
      snippet: z.string().min(5, "Snippet must be at least 5 characters"),
    })

    function FormHarness() {
      const form = useAppForm({
        defaultValues: { snippet: "" },
        validators: { onSubmit: schema },
        onSubmit: vi.fn(),
      })

      return (
        <form
          onSubmit={(e) => {
            e.preventDefault()
            void form.handleSubmit()
          }}
        >
          <form.AppField
            name="snippet"
            children={(field) => (
              <field.CodeEditor label="Solution Code" required />
            )}
          />
          <button type="submit">Submit</button>
        </form>
      )
    }

    renderWithTheme(<FormHarness />)

    const textbox = await screen.findByRole("textbox", {
      name: /Solution Code/i,
    })
    expect(textbox.getAttribute("id")).toMatch(/^snippet-/)
    expect(textbox.getAttribute("aria-invalid")).toBeNull()

    // Clicking the label focuses the CodeMirror textbox
    const label = screen.getByText("Solution Code").closest("label")!
    const focusSpy = vi.spyOn(textbox, "focus")
    fireEvent.click(label)
    expect(focusSpy).toHaveBeenCalled()

    // Submitting invalid form propagates aria-invalid="true" onto the focusable textbox
    fireEvent.click(screen.getByRole("button", { name: /^Submit$/i }))
    await waitFor(() => {
      expect(textbox.getAttribute("aria-invalid")).toBe("true")
    })
    expect(screen.getByText("Snippet must be at least 5 characters")).toBeTruthy()
  })

  it("generates unique control and label IDs when multiple forms share a field name", async () => {
    const schema = z.object({
      snippet: z.string(),
    })

    function TwoFormsHarness() {
      const formA = useAppForm({
        defaultValues: { snippet: "one" },
        validators: { onSubmit: schema },
        onSubmit: vi.fn(),
      })
      const formB = useAppForm({
        defaultValues: { snippet: "two" },
        validators: { onSubmit: schema },
        onSubmit: vi.fn(),
      })

      return (
        <div>
          <form>
            <formA.AppField
              name="snippet"
              children={(field) => <field.CodeEditor label="First Snippet" />}
            />
          </form>
          <form>
            <formB.AppField
              name="snippet"
              children={(field) => <field.CodeEditor label="Second Snippet" />}
            />
          </form>
        </div>
      )
    }

    renderWithTheme(<TwoFormsHarness />)

    const firstBox = await screen.findByRole("textbox", {
      name: /First Snippet/i,
    })
    const secondBox = await screen.findByRole("textbox", {
      name: /Second Snippet/i,
    })
    const firstLabel = screen.getByText("First Snippet").closest("label")!
    const secondLabel = screen.getByText("Second Snippet").closest("label")!

    expect(firstBox.id).toBeTruthy()
    expect(secondBox.id).toBeTruthy()
    expect(firstBox.id).not.toBe(secondBox.id)
    expect(firstLabel.id).toBeTruthy()
    expect(secondLabel.id).toBeTruthy()
    expect(firstLabel.id).not.toBe(secondLabel.id)
    expect(firstLabel.getAttribute("for")).toBe(firstBox.id)
    expect(secondLabel.getAttribute("for")).toBe(secondBox.id)
  })

  it("updates theme compartment on light/dark toggle without recreating EditorView", async () => {
    let instanceCount = 0
    const seenViews = new Set<EditorView>()

    function ThemeToggleHarness() {
      const [mode, setMode] = useState<"light" | "dark">("light")
      return (
        <ThemeProvider defaultTheme={mode} key="stable-provider">
          <button
            type="button"
            onClick={() => setMode((m) => (m === "light" ? "dark" : "light"))}
          >
            Toggle Mode
          </button>
          <CodeEditor
            id="theme-editor"
            defaultValue="const x = 1"
            onViewReady={(v) => {
              if (v) {
                instanceCount += 1
                seenViews.add(v)
              }
            }}
          />
        </ThemeProvider>
      )
    }

    render(<ThemeToggleHarness />)
    await screen.findByRole("textbox")
    expect(instanceCount).toBe(1)
    expect(seenViews.size).toBe(1)

    fireEvent.click(screen.getByRole("button", { name: /Toggle Mode/i }))
    await screen.findByRole("textbox")
    expect(instanceCount).toBe(1)
    expect(seenViews.size).toBe(1)
  })
})
