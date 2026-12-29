import * as React from "react"
import {
  defaultKeymap,
  history,
  historyKeymap,
  indentWithTab,
} from "@codemirror/commands"
import {
  Annotation,
  Compartment,
  EditorState,
  Prec,
  Transaction,
} from "@codemirror/state"
import { markdown, markdownKeymap, markdownLanguage } from "@codemirror/lang-markdown"
import {
  defaultHighlightStyle,
  HighlightStyle,
  syntaxHighlighting,
} from "@codemirror/language"
import {
  EditorView,
  keymap,
  lineNumbers as lineNumbersExt,
  placeholder as placeholderExt,
} from "@codemirror/view"
import { tags } from "@lezer/highlight"
import { cn } from "cn"
import { useTheme } from "@/components/theme-provider"
import type { CodeEditorProps } from "./code-editor-types"

const ExternalSyncAnnotation = Annotation.define<boolean>()

const darkHighlightStyle = HighlightStyle.define([
  { tag: tags.heading, fontWeight: "700", color: "#f4f4f5" },
  { tag: tags.strong, fontWeight: "700" },
  { tag: tags.emphasis, fontStyle: "italic" },
  { tag: tags.strikethrough, textDecoration: "line-through" },
  { tag: tags.link, color: "#60a5fa", textDecoration: "underline" },
  { tag: tags.url, color: "#93c5fd" },
  { tag: tags.monospace, color: "#f9a8d4" },
  { tag: tags.quote, color: "#a1a1aa", fontStyle: "italic" },
  { tag: tags.keyword, color: "#c084fc" },
  { tag: tags.string, color: "#86efac" },
  { tag: tags.comment, color: "#71717a", fontStyle: "italic" },
])

function buildBaseTheme(isDark: boolean) {
  return EditorView.theme(
    {
      "&": {
        backgroundColor: "transparent",
        color: "var(--foreground)",
        fontSize: "13px",
        height: "100%",
      },
      ".cm-scroller": {
        fontFamily: "var(--font-mono, ui-monospace, monospace)",
        lineHeight: "1.6",
        overflow: "auto",
      },
      ".cm-content": {
        padding: "12px 14px",
        minHeight: "100%",
        caretColor: "var(--foreground)",
      },
      "&.cm-focused": {
        outline: "none",
      },
      ".cm-gutters": {
        backgroundColor: "transparent",
        color: "var(--muted-foreground)",
        borderRight: "1px solid var(--border)",
      },
      ".cm-activeLine": {
        backgroundColor: isDark
          ? "rgba(255, 255, 255, 0.03)"
          : "rgba(0, 0, 0, 0.03)",
      },
      ".cm-activeLineGutter": {
        backgroundColor: "transparent",
        color: "var(--foreground)",
      },
      ".cm-selectionBackground, ::selection": {
        backgroundColor: isDark
          ? "rgba(96, 165, 250, 0.25)"
          : "rgba(59, 130, 246, 0.2)",
      },
      ".cm-placeholder": {
        color: "var(--muted-foreground)",
      },
    },
    { dark: isDark },
  )
}

function useResolvedDarkMode(): boolean {
  const { theme } = useTheme()
  const [systemDark, setSystemDark] = React.useState(() =>
    typeof window !== "undefined" &&
    typeof window.matchMedia === "function"
      ? window.matchMedia("(prefers-color-scheme: dark)").matches
      : false,
  )

  React.useEffect(() => {
    if (
      theme !== "system" ||
      typeof window === "undefined" ||
      typeof window.matchMedia !== "function"
    ) {
      return
    }
    const mq = window.matchMedia("(prefers-color-scheme: dark)")
    const onChange = (event: MediaQueryListEvent) => setSystemDark(event.matches)
    mq.addEventListener("change", onChange)
    return () => mq.removeEventListener("change", onChange)
  }, [theme])

  if (theme === "dark") return true
  if (theme === "light") return false
  return systemDark
}

function computeMinimalChange(currentDoc: string, nextDoc: string) {
  let prefix = 0
  const minLen = Math.min(currentDoc.length, nextDoc.length)
  while (prefix < minLen && currentDoc[prefix] === nextDoc[prefix]) {
    prefix++
  }

  let currentEnd = currentDoc.length
  let nextEnd = nextDoc.length
  while (
    currentEnd > prefix &&
    nextEnd > prefix &&
    currentDoc[currentEnd - 1] === nextDoc[nextEnd - 1]
  ) {
    currentEnd--
    nextEnd--
  }

  return {
    from: prefix,
    to: currentEnd,
    insert: nextDoc.slice(prefix, nextEnd),
  }
}

function buildContentAttrs(props: {
  id?: string
  name?: string
  ariaInvalid?: boolean
  ariaDescribedBy?: string
  ariaLabelledBy?: string
  ariaLabel?: string
  disabled?: boolean
  readOnly?: boolean
}): Record<string, string> {
  const attrs: Record<string, string> = {
    role: "textbox",
    "aria-multiline": "true",
  }
  if (props.id) attrs.id = props.id
  if (props.name) attrs["data-name"] = props.name
  if (props.ariaInvalid) attrs["aria-invalid"] = "true"
  if (props.ariaDescribedBy) attrs["aria-describedby"] = props.ariaDescribedBy
  if (props.ariaLabelledBy) attrs["aria-labelledby"] = props.ariaLabelledBy
  if (props.ariaLabel) attrs["aria-label"] = props.ariaLabel
  if (props.disabled) attrs["aria-disabled"] = "true"
  if (props.readOnly) attrs["aria-readonly"] = "true"
  return attrs
}

export default function CodeEditorCore({
  id,
  name,
  value,
  defaultValue = "",
  onChange,
  onBlur,
  disabled = false,
  readOnly = false,
  placeholder = "",
  className,
  editorClassName,
  heightClassName = "min-h-[160px]",
  language = "plain",
  lineNumbers = false,
  lineWrapping = true,
  extensions: customExtensions,
  "aria-invalid": ariaInvalid,
  "aria-describedby": ariaDescribedBy,
  "aria-labelledby": ariaLabelledBy,
  "aria-label": ariaLabel,
  onViewReady,
  ref,
}: CodeEditorProps) {
  const containerRef = React.useRef<HTMLDivElement | null>(null)
  const viewRef = React.useRef<EditorView | null>(null)

  const onChangeRef = React.useRef(onChange)
  const onBlurRef = React.useRef(onBlur)
  const onViewReadyRef = React.useRef(onViewReady)
  const escFocusOutRef = React.useRef(false)

  React.useEffect(() => {
    onChangeRef.current = onChange
    onBlurRef.current = onBlur
    onViewReadyRef.current = onViewReady
  }, [onChange, onBlur, onViewReady])

  const isDark = useResolvedDarkMode()

  const themeCompartment = React.useMemo(() => new Compartment(), [])
  const editableCompartment = React.useMemo(() => new Compartment(), [])
  const placeholderCompartment = React.useMemo(() => new Compartment(), [])
  const languageCompartment = React.useMemo(() => new Compartment(), [])
  const historyCompartment = React.useMemo(() => new Compartment(), [])
  const attrsCompartment = React.useMemo(() => new Compartment(), [])
  const lineNumbersCompartment = React.useMemo(() => new Compartment(), [])
  const wrappingCompartment = React.useMemo(() => new Compartment(), [])
  const customExtCompartment = React.useMemo(() => new Compartment(), [])

  const initialDocRef = React.useRef(value ?? defaultValue)
  const initialConfigRef = React.useRef({
    isDark,
    disabled,
    readOnly,
    placeholder,
    language,
    lineNumbers,
    lineWrapping,
    customExtensions,
    attrs: buildContentAttrs({
      id,
      name,
      ariaInvalid,
      ariaDescribedBy,
      ariaLabelledBy,
      ariaLabel,
      disabled,
      readOnly,
    }),
  })

  React.useImperativeHandle(
    ref,
    () => ({
      focus: () => viewRef.current?.focus(),
      getView: () => viewRef.current,
    }),
    [],
  )

  React.useEffect(() => {
    const parent = containerRef.current
    if (!parent) {
      return
    }

    const initial = initialConfigRef.current
    const tabExitOrIndentBinding = {
      key: "Tab",
      run: (view: EditorView) => {
        if (escFocusOutRef.current) {
          escFocusOutRef.current = false
          return false
        }
        return indentWithTab.run ? indentWithTab.run(view) : false
      },
      shift: (view: EditorView) => {
        if (escFocusOutRef.current) {
          escFocusOutRef.current = false
          return false
        }
        return indentWithTab.shift ? indentWithTab.shift(view) : false
      },
    }

    const state = EditorState.create({
      doc: initialDocRef.current,
      extensions: [
        historyCompartment.of([history()]),
        Prec.highest(
          keymap.of([
            {
              key: "Escape",
              run: () => {
                escFocusOutRef.current = true
                return false
              },
            },
          ]),
        ),
        keymap.of([...defaultKeymap, ...historyKeymap, tabExitOrIndentBinding]),
        themeCompartment.of([
          buildBaseTheme(initial.isDark),
          syntaxHighlighting(
            initial.isDark ? darkHighlightStyle : defaultHighlightStyle,
          ),
        ]),
        editableCompartment.of([
          EditorView.editable.of(!initial.disabled && !initial.readOnly),
          EditorState.readOnly.of(Boolean(initial.disabled || initial.readOnly)),
        ]),
        placeholderCompartment.of(
          initial.placeholder ? placeholderExt(initial.placeholder) : [],
        ),
        languageCompartment.of(
          initial.language === "markdown"
            ? [
                markdown({ base: markdownLanguage }),
                Prec.high(keymap.of(markdownKeymap)),
              ]
            : [],
        ),
        lineNumbersCompartment.of(initial.lineNumbers ? lineNumbersExt() : []),
        wrappingCompartment.of(
          initial.lineWrapping ? EditorView.lineWrapping : [],
        ),
        attrsCompartment.of(EditorView.contentAttributes.of(initial.attrs)),
        customExtCompartment.of(initial.customExtensions ?? []),
        EditorView.domEventHandlers({
          keydown(event) {
            if (
              event.key !== "Escape" &&
              event.key !== "Tab" &&
              event.key !== "Shift" &&
              event.key !== "Control" &&
              event.key !== "Alt" &&
              event.key !== "Meta"
            ) {
              escFocusOutRef.current = false
            }
            return false
          },
          mousedown() {
            escFocusOutRef.current = false
            return false
          },
          blur() {
            escFocusOutRef.current = false
            onBlurRef.current?.()
            return false
          },
        }),
        EditorView.updateListener.of((update) => {
          if (!update.docChanged) {
            return
          }
          const isExternal = update.transactions.some((tr) =>
            tr.annotation(ExternalSyncAnnotation),
          )
          if (!isExternal) {
            onChangeRef.current?.(update.state.doc.toString())
          }
        }),
      ],
    })

    const view = new EditorView({ state, parent })
    viewRef.current = view
    onViewReadyRef.current?.(view)

    return () => {
      onViewReadyRef.current?.(null)
      viewRef.current = null
      view.destroy()
    }
  }, [
    attrsCompartment,
    customExtCompartment,
    editableCompartment,
    historyCompartment,
    languageCompartment,
    lineNumbersCompartment,
    placeholderCompartment,
    themeCompartment,
    wrappingCompartment,
  ])

  // Synchronize controlled external `value` updates without recording them in undo history
  // or leaving stale pre-reload edits undoable.
  React.useEffect(() => {
    const view = viewRef.current
    if (!view || value === undefined) {
      return
    }
    const currentDoc = view.state.doc.toString()
    if (currentDoc === value) {
      return
    }
    view.dispatch({
      changes: computeMinimalChange(currentDoc, value),
      annotations: [
        ExternalSyncAnnotation.of(true),
        Transaction.addToHistory.of(false),
      ],
      effects: [historyCompartment.reconfigure([])],
    })
    view.dispatch({
      effects: [historyCompartment.reconfigure([history()])],
    })
  }, [value, historyCompartment])

  React.useEffect(() => {
    viewRef.current?.dispatch({
      effects: themeCompartment.reconfigure([
        buildBaseTheme(isDark),
        syntaxHighlighting(isDark ? darkHighlightStyle : defaultHighlightStyle),
      ]),
    })
  }, [isDark, themeCompartment])

  React.useEffect(() => {
    viewRef.current?.dispatch({
      effects: editableCompartment.reconfigure([
        EditorView.editable.of(!disabled && !readOnly),
        EditorState.readOnly.of(Boolean(disabled || readOnly)),
      ]),
    })
  }, [disabled, readOnly, editableCompartment])

  React.useEffect(() => {
    viewRef.current?.dispatch({
      effects: placeholderCompartment.reconfigure(
        placeholder ? placeholderExt(placeholder) : [],
      ),
    })
  }, [placeholder, placeholderCompartment])

  React.useEffect(() => {
    viewRef.current?.dispatch({
      effects: languageCompartment.reconfigure(
        language === "markdown"
          ? [
              markdown({ base: markdownLanguage }),
              Prec.high(keymap.of(markdownKeymap)),
            ]
          : [],
      ),
    })
  }, [language, languageCompartment])

  React.useEffect(() => {
    viewRef.current?.dispatch({
      effects: lineNumbersCompartment.reconfigure(
        lineNumbers ? lineNumbersExt() : [],
      ),
    })
  }, [lineNumbers, lineNumbersCompartment])

  React.useEffect(() => {
    viewRef.current?.dispatch({
      effects: wrappingCompartment.reconfigure(
        lineWrapping ? EditorView.lineWrapping : [],
      ),
    })
  }, [lineWrapping, wrappingCompartment])

  React.useEffect(() => {
    viewRef.current?.dispatch({
      effects: customExtCompartment.reconfigure(customExtensions ?? []),
    })
  }, [customExtensions, customExtCompartment])

  React.useEffect(() => {
    viewRef.current?.dispatch({
      effects: attrsCompartment.reconfigure(
        EditorView.contentAttributes.of(
          buildContentAttrs({
            id,
            name,
            ariaInvalid,
            ariaDescribedBy,
            ariaLabelledBy,
            ariaLabel,
            disabled,
            readOnly,
          }),
        ),
      ),
    })
  }, [
    id,
    name,
    ariaInvalid,
    ariaDescribedBy,
    ariaLabelledBy,
    ariaLabel,
    disabled,
    readOnly,
    attrsCompartment,
  ])

  // Forward `<label htmlFor={id}>` clicks directly into the CodeMirror editor.
  React.useEffect(() => {
    if (!id || typeof document === "undefined") {
      return
    }
    const handleLabelClick = (event: MouseEvent) => {
      const target = event.target as HTMLElement | null
      const label = target?.closest("label")
      if (label?.getAttribute("for") === id && !disabled) {
        viewRef.current?.focus()
      }
    }
    document.addEventListener("click", handleLabelClick)
    return () => document.removeEventListener("click", handleLabelClick)
  }, [id, disabled])

  return (
    <div
      data-slot="code-editor"
      aria-invalid={ariaInvalid || undefined}
      className={cn(
        "overflow-hidden rounded-xl border border-input bg-transparent transition-[color,box-shadow]",
        "focus-within:border-ring focus-within:ring-3 focus-within:ring-ring/30",
        ariaInvalid &&
          "border-destructive ring-3 ring-destructive/20 dark:border-destructive/50 dark:ring-destructive/40",
        disabled && "pointer-events-none opacity-50",
        heightClassName,
        className,
      )}
    >
      <div
        ref={containerRef}
        className={cn("h-full w-full", editorClassName)}
      />
    </div>
  )
}
