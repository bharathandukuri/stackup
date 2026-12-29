import type * as React from "react"
import type { Extension } from "@codemirror/state"
import type { EditorView } from "@codemirror/view"

export interface CodeEditorHandle {
  focus: () => void
  getView: () => EditorView | null
}

/**
 * Props for {@link CodeEditor}.
 *
 * Differences from a native `<textarea>`:
 * - `onChange` receives `(value: string)` directly instead of a `ChangeEvent`.
 * - `ref` exposes `{ focus, getView }` (`CodeEditorHandle`) instead of `HTMLTextAreaElement`.
 * - `id`, `aria-invalid`, `aria-describedby`, `aria-labelledby`, and `aria-label` bind to
 *   CodeMirror's focusable `.cm-content` `role="textbox"` element.
 */
export interface CodeEditorProps {
  id?: string
  name?: string
  value?: string
  defaultValue?: string
  onChange?: (value: string) => void
  onBlur?: () => void
  disabled?: boolean
  readOnly?: boolean
  placeholder?: string
  className?: string
  editorClassName?: string
  heightClassName?: string
  language?: "markdown" | "plain"
  lineNumbers?: boolean
  lineWrapping?: boolean
  extensions?: Extension[]
  "aria-invalid"?: boolean
  "aria-describedby"?: string
  "aria-labelledby"?: string
  "aria-label"?: string
  onViewReady?: (view: EditorView | null) => void
  ref?: React.Ref<CodeEditorHandle>
}
