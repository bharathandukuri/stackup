import * as React from "react"
import { isolateHistory, redo, redoDepth, undo, undoDepth } from "@codemirror/commands"
import { Prec } from "@codemirror/state"
import { EditorView, keymap } from "@codemirror/view"
import {
  CheckIcon,
  Columns2Icon,
  CopyIcon,
  EyeIcon,
  Maximize2Icon,
  PencilIcon,
  Trash2Icon,
} from "lucide-react"
import { cn } from "cn"
import { Button } from "@/components/ui/button"
import {
  CodeEditor,
  type CodeEditorHandle,
} from "@/components/ui/code-editor"
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { MarkdownRenderer } from "@/components/ui/markdown-renderer"
import {
  MarkdownToolbar,
  SHORTCUT_TRANSFORMS,
  type MarkdownTransform,
} from "@/components/ui/markdown-toolbar"
import type { ToolbarConfig } from "@/components/ui/markdown-toolbar-config"
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs"

const LazyPhotoEditorDialog = React.lazy(() =>
  import("@/components/ui/photo-editor-dialog").then((m) => ({
    default: m.PhotoEditorDialog,
  })),
)
import {
  Tooltip,
  TooltipContent,
  TooltipProvider,
  TooltipTrigger,
} from "@/components/ui/tooltip"

type MarkdownViewMode = "write" | "split" | "preview"

export type MarkdownImageStageSource = "picker" | "paste" | "drop"

export type MarkdownStageImagesHandler = (
  files: File[],
  options: { source: MarkdownImageStageSource },
) => Promise<string[]> | string[]

function countWords(text: string): number {
  const trimmed = text.trim()
  return trimmed ? trimmed.split(/\s+/).length : 0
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

function runTransformOnView(
  view: EditorView,
  transform: MarkdownTransform,
): boolean {
  const currentDoc = view.state.doc.toString()
  const { from, to } = view.state.selection.main
  const result = transform(currentDoc, from, to)
  view.dispatch({
    changes: computeMinimalChange(currentDoc, result.nextValue),
    selection: {
      anchor: result.selectionStart,
      head: result.selectionEnd,
    },
    annotations: isolateHistory.of("before"),
    scrollIntoView: true,
  })
  view.focus()
  return true
}

const MARKDOWN_SHORTCUTS_EXTENSION = Prec.high(
  keymap.of([
    {
      key: "Mod-b",
      run: (view) => runTransformOnView(view, SHORTCUT_TRANSFORMS.b),
    },
    {
      key: "Mod-i",
      run: (view) => runTransformOnView(view, SHORTCUT_TRANSFORMS.i),
    },
    {
      key: "Mod-e",
      run: (view) => runTransformOnView(view, SHORTCUT_TRANSFORMS.e),
    },
  ]),
)

export interface MarkdownEditorProps {
  id?: string
  name?: string
  value?: string
  defaultValue?: string
  defaultMode?: MarkdownViewMode
  previewVariant?: "default" | "compact"
  placeholder?: string
  editorHeightClassName?: string
  disabled?: boolean
  required?: boolean
  enablePhotoEditor?: boolean
  toolbar?: ToolbarConfig
  className?: string
  "aria-invalid"?: boolean
  "aria-describedby"?: string
  "aria-labelledby"?: string
  "aria-label"?: string
  resolveUploadUrl?: (uploadKey: string) => string | null
  onStageImages?: MarkdownStageImagesHandler
  onChange?: (value: string) => void
  onBlur?: () => void
}

/**
 * Reusable shadcn Markdown & LaTeX editor backed by CodeMirror 6, with
 * Write / Split / Preview modes, smart formatting popovers, undo/redo,
 * optional photo editor integration, and fullscreen focus dialog.
 */
export function MarkdownEditor({
  id,
  name,
  value,
  defaultValue = "",
  defaultMode = "split",
  previewVariant = "compact",
  placeholder = "Write Markdown, fenced code blocks, tables, or $math$...",
  editorHeightClassName = "h-[360px]",
  disabled = false,
  required = false,
  enablePhotoEditor = false,
  toolbar = "all",
  className,
  "aria-invalid": ariaInvalid,
  "aria-describedby": ariaDescribedBy,
  "aria-labelledby": ariaLabelledBy,
  "aria-label": ariaLabel,
  resolveUploadUrl,
  onStageImages,
  onChange,
  onBlur,
}: MarkdownEditorProps) {
  const isControlled = value !== undefined
  const [internalValue, setInternalValue] = React.useState(defaultValue)
  const [mode, setMode] = React.useState<MarkdownViewMode>(defaultMode)
  const [isFullscreen, setIsFullscreen] = React.useState(false)
  const [copied, setCopied] = React.useState(false)

  const currentValue = isControlled ? value : internalValue

  React.useEffect(() => {
    if (!copied) {
      return
    }
    const timer = window.setTimeout(() => setCopied(false), 1800)
    return () => window.clearTimeout(timer)
  }, [copied])

  const commitValue = (nextValue: string) => {
    if (!isControlled) {
      setInternalValue(nextValue)
    }
    onChange?.(nextValue)
  }

  const handleCopyMarkdown = () => {
    if (!currentValue) {
      return
    }
    navigator.clipboard
      ?.writeText(currentValue)
      .then(() => setCopied(true))
      .catch(() => {})
  }

  return (
    <TooltipProvider delay={300}>
      <MarkdownEditorSurface
        id={id}
        name={name}
        value={currentValue}
        mode={mode}
        previewVariant={previewVariant}
        placeholder={placeholder}
        paneHeightClassName={editorHeightClassName}
        disabled={disabled}
        required={required}
        enablePhotoEditor={enablePhotoEditor}
        toolbar={toolbar}
        copied={copied}
        isFullscreen={false}
        ariaInvalid={ariaInvalid}
        ariaDescribedBy={ariaDescribedBy}
        ariaLabelledBy={ariaLabelledBy}
        ariaLabel={ariaLabel}
        resolveUploadUrl={resolveUploadUrl}
        onStageImages={onStageImages}
        className={className}
        onModeChange={setMode}
        onChange={commitValue}
        onBlur={onBlur}
        onCopy={handleCopyMarkdown}
        onToggleFullscreen={() => setIsFullscreen(true)}
      />

      <Dialog open={isFullscreen} onOpenChange={setIsFullscreen}>
        <DialogContent className="flex h-[88vh] flex-col gap-0 overflow-hidden rounded-3xl p-0 sm:max-w-6xl">
          <DialogHeader className="shrink-0 border-b border-border/70 px-6 py-4 pr-14">
            <DialogTitle>Markdown &amp; Math Editor</DialogTitle>
          </DialogHeader>
          <div className="min-h-0 flex-1 p-4">
            <MarkdownEditorSurface
              value={currentValue}
              mode={mode}
              previewVariant={previewVariant}
              placeholder={placeholder}
              paneHeightClassName="h-full"
              disabled={disabled}
              enablePhotoEditor={enablePhotoEditor}
              toolbar={toolbar}
              copied={copied}
              isFullscreen
              resolveUploadUrl={resolveUploadUrl}
              onStageImages={onStageImages}
              className="h-full"
              onModeChange={setMode}
              onChange={commitValue}
              onCopy={handleCopyMarkdown}
              onToggleFullscreen={() => setIsFullscreen(false)}
            />
          </div>
        </DialogContent>
      </Dialog>
    </TooltipProvider>
  )
}

interface MarkdownEditorSurfaceProps {
  id?: string
  name?: string
  value: string
  mode: MarkdownViewMode
  previewVariant: "default" | "compact"
  placeholder: string
  paneHeightClassName: string
  disabled: boolean
  required?: boolean
  enablePhotoEditor: boolean
  toolbar: ToolbarConfig
  copied: boolean
  isFullscreen: boolean
  ariaInvalid?: boolean
  ariaDescribedBy?: string
  ariaLabelledBy?: string
  ariaLabel?: string
  resolveUploadUrl?: (uploadKey: string) => string | null
  onStageImages?: MarkdownStageImagesHandler
  className?: string
  onModeChange: (mode: MarkdownViewMode) => void
  onChange: (value: string) => void
  onBlur?: () => void
  onCopy: () => void
  onToggleFullscreen: () => void
}

function MarkdownEditorSurface({
  id,
  name,
  value,
  mode,
  previewVariant,
  placeholder,
  paneHeightClassName,
  disabled,
  required,
  enablePhotoEditor,
  toolbar,
  copied,
  isFullscreen,
  ariaInvalid,
  ariaDescribedBy,
  ariaLabelledBy,
  ariaLabel,
  resolveUploadUrl,
  onStageImages,
  className,
  onModeChange,
  onChange,
  onBlur,
  onCopy,
  onToggleFullscreen,
}: MarkdownEditorSurfaceProps) {
  const editorRef = React.useRef<CodeEditorHandle | null>(null)
  const latestValueRef = React.useRef(value)
  const [canUndo, setCanUndo] = React.useState(false)
  const [canRedo, setCanRedo] = React.useState(false)
  const [photoTarget, setPhotoTarget] = React.useState<{
    file: File
    sessionKey: number
    selectionFrom: number
    selectionTo: number
  } | null>(null)
  const photoSessionCounterRef = React.useRef(0)

  React.useEffect(() => {
    latestValueRef.current = value
  }, [value])

  const syncHistoryFlags = React.useCallback((view: EditorView | null) => {
    if (!view) {
      setCanUndo(false)
      setCanRedo(false)
      return
    }
    setCanUndo(undoDepth(view.state) > 0)
    setCanRedo(redoDepth(view.state) > 0)
  }, [])

  const applyTransform = React.useCallback(
    (transform: MarkdownTransform) => {
      if (disabled || mode === "preview") {
        return
      }
      const view = editorRef.current?.getView()
      if (!view) {
        const result = transform(
          latestValueRef.current,
          latestValueRef.current.length,
          latestValueRef.current.length,
        )
        onChange(result.nextValue)
        return
      }

      const currentDoc = view.state.doc.toString()
      const { from, to } = view.state.selection.main
      const result = transform(currentDoc, from, to)

      view.dispatch({
        changes: computeMinimalChange(currentDoc, result.nextValue),
        selection: {
          anchor: result.selectionStart,
          head: result.selectionEnd,
        },
        scrollIntoView: true,
      })
      view.focus()
    },
    [disabled, mode, onChange],
  )

  const editorExtensions = React.useMemo(
    () => [
      MARKDOWN_SHORTCUTS_EXTENSION,
      EditorView.domEventHandlers({
        paste(event) {
          const files = Array.from(event.clipboardData?.files ?? [])
          return files.some((file) => file.type.startsWith("image/"))
        },
        drop(event) {
          const files = Array.from(event.dataTransfer?.files ?? [])
          return files.some((file) => file.type.startsWith("image/"))
        },
      }),
      EditorView.updateListener.of((update) => {
        if (update.docChanged || update.transactions.length > 0) {
          syncHistoryFlags(update.view)
        }
      }),
    ],
    [syncHistoryFlags],
  )

  const insertSnippetsAtSelection = React.useCallback(
    (snippets: string[], fallbackFrom?: number, fallbackTo?: number) => {
      if (snippets.length === 0) return
      const insertion = snippets.join("\n")
      const view = editorRef.current?.getView()

      if (view) {
        const docLen = view.state.doc.length
        const from =
          fallbackFrom !== undefined
            ? Math.min(fallbackFrom, docLen)
            : view.state.selection.main.from
        const to =
          fallbackTo !== undefined
            ? Math.min(fallbackTo, docLen)
            : view.state.selection.main.to

        view.dispatch({
          changes: { from, to, insert: insertion },
          selection: { anchor: from + insertion.length },
          annotations: isolateHistory.of("before"),
          scrollIntoView: true,
        })
        view.focus()
        return
      }

      const current = latestValueRef.current
      const start = Math.min(fallbackFrom ?? current.length, current.length)
      const end = Math.min(fallbackTo ?? current.length, current.length)
      onChange(`${current.slice(0, start)}${insertion}${current.slice(end)}`)
    },
    [onChange],
  )

  const handleImageFiles = async (
    files: File[],
    source: MarkdownImageStageSource,
  ) => {
    if (!onStageImages || disabled || mode === "preview") {
      return
    }
    const imageFiles = files.filter((file) => file.type.startsWith("image/"))
    if (imageFiles.length === 0) {
      return
    }

    const view = editorRef.current?.getView()
    const rawStart = view
      ? view.state.selection.main.from
      : latestValueRef.current.length
    const rawEnd = view
      ? view.state.selection.main.to
      : latestValueRef.current.length

    if (enablePhotoEditor && source === "picker" && imageFiles.length === 1) {
      photoSessionCounterRef.current += 1
      setPhotoTarget({
        file: imageFiles[0],
        sessionKey: photoSessionCounterRef.current,
        selectionFrom: rawStart,
        selectionTo: rawEnd,
      })
      return
    }

    const snippets = await onStageImages(imageFiles, { source })
    insertSnippetsAtSelection(snippets, rawStart, rawEnd)
  }

  const handlePhotoEditorOpenChange = (nextOpen: boolean) => {
    if (!nextOpen) {
      // Cancelled: insert nothing and do not stage any file.
      setPhotoTarget(null)
    }
  }

  const handlePhotoEditorSave = async (editedFile: File) => {
    const target = photoTarget
    setPhotoTarget(null)
    if (!target || !onStageImages || disabled || mode === "preview") {
      return
    }
    const snippets = await onStageImages([editedFile], { source: "picker" })
    insertSnippetsAtSelection(
      snippets,
      target.selectionFrom,
      target.selectionTo,
    )
  }

  const handleUndo = () => {
    const view = editorRef.current?.getView()
    if (!view || disabled) return
    undo(view)
    view.focus()
  }

  const handleRedo = () => {
    const view = editorRef.current?.getView()
    if (!view || disabled) return
    redo(view)
    view.focus()
  }

  const handleClear = () => {
    const view = editorRef.current?.getView()
    if (view) {
      view.dispatch({
        changes: { from: 0, to: view.state.doc.length, insert: "" },
        selection: { anchor: 0 },
      })
      view.focus()
      return
    }
    onChange("")
  }

  const words = countWords(value)

  return (
    <div
      data-slot="markdown-editor"
      aria-invalid={ariaInvalid || undefined}
      data-required={required || undefined}
      className={cn(
        "flex min-h-0 flex-col overflow-hidden rounded-2xl border border-border/80 bg-background/60 transition-[border-color,box-shadow]",
        "focus-within:border-ring focus-within:ring-3 focus-within:ring-ring/30",
        ariaInvalid &&
          "border-destructive ring-3 ring-destructive/20 dark:border-destructive/50 dark:ring-destructive/40",
        disabled && "pointer-events-none opacity-60",
        className,
      )}
    >
      <div className="flex shrink-0 flex-wrap items-center justify-between gap-2 border-b border-border/70 bg-muted/35 px-3 py-2">
        <Tabs
          value={mode}
          onValueChange={(nextMode) => {
            if (
              nextMode === "write" ||
              nextMode === "split" ||
              nextMode === "preview"
            ) {
              onModeChange(nextMode)
            }
          }}
        >
          <TabsList className="h-7 rounded-xl p-0.5">
            <TabsTrigger value="write" className="rounded-lg px-2.5 py-0.5 text-xs">
              <PencilIcon className="size-3" />
              Write
            </TabsTrigger>
            <TabsTrigger value="split" className="rounded-lg px-2.5 py-0.5 text-xs">
              <Columns2Icon className="size-3" />
              Split
            </TabsTrigger>
            <TabsTrigger value="preview" className="rounded-lg px-2.5 py-0.5 text-xs">
              <EyeIcon className="size-3" />
              Preview
            </TabsTrigger>
          </TabsList>
        </Tabs>

        <div className="flex items-center gap-1">
          <Tooltip>
            <TooltipTrigger
              render={
                <Button
                  type="button"
                  size="icon-xs"
                  variant="ghost"
                  disabled={!value}
                  aria-label="Copy markdown"
                  className="size-7 rounded-lg"
                  onClick={onCopy}
                />
              }
            >
              {copied ? <CheckIcon className="text-emerald-500" /> : <CopyIcon />}
            </TooltipTrigger>
            <TooltipContent>{copied ? "Copied" : "Copy markdown"}</TooltipContent>
          </Tooltip>

          {value && !disabled && (
            <Tooltip>
              <TooltipTrigger
                render={
                  <Button
                    type="button"
                    size="icon-xs"
                    variant="ghost"
                    aria-label="Clear markdown"
                    className="size-7 rounded-lg text-muted-foreground hover:text-destructive"
                    onClick={handleClear}
                  />
                }
              >
                <Trash2Icon />
              </TooltipTrigger>
              <TooltipContent>Clear</TooltipContent>
            </Tooltip>
          )}

          {!isFullscreen && (
            <Tooltip>
              <TooltipTrigger
                render={
                  <Button
                    type="button"
                    size="icon-xs"
                    variant="ghost"
                    aria-label="Expand editor"
                    className="size-7 rounded-lg"
                    onClick={onToggleFullscreen}
                  />
                }
              >
                <Maximize2Icon />
              </TooltipTrigger>
              <TooltipContent>Expand editor</TooltipContent>
            </Tooltip>
          )}
        </div>
      </div>

      {mode !== "preview" && (
        <MarkdownToolbar
          disabled={disabled}
          toolbar={toolbar}
          canUndo={canUndo}
          canRedo={canRedo}
          onUndo={handleUndo}
          onRedo={handleRedo}
          onApply={applyTransform}
          onSelectImageFiles={
            onStageImages
              ? (files) => {
                  void handleImageFiles(files, "picker")
                }
              : undefined
          }
        />
      )}

      <div
        className={cn(
          "grid min-h-0 min-w-0 flex-1",
          mode === "split" ? "grid-cols-1 md:grid-cols-2" : "grid-cols-1",
          paneHeightClassName,
        )}
      >
        {mode !== "preview" && (
          <div
            className="min-h-0 min-w-0 overflow-hidden"
            onPaste={(event) => {
              if (!onStageImages || disabled) {
                return
              }
              const files = Array.from(event.clipboardData?.files ?? []).filter(
                (file) => file.type.startsWith("image/"),
              )
              if (files.length === 0) {
                return
              }
              event.preventDefault()
              void handleImageFiles(files, "paste")
            }}
            onDragOver={(event) => {
              if (!onStageImages || disabled) {
                return
              }
              const hasImage = Array.from(event.dataTransfer?.items ?? []).some(
                (item) => item.kind === "file" && item.type.startsWith("image/"),
              )
              if (hasImage) {
                event.preventDefault()
              }
            }}
            onDrop={(event) => {
              if (!onStageImages || disabled) {
                return
              }
              const files = Array.from(event.dataTransfer?.files ?? []).filter(
                (file) => file.type.startsWith("image/"),
              )
              if (files.length === 0) {
                return
              }
              event.preventDefault()
              void handleImageFiles(files, "drop")
            }}
          >
            <CodeEditor
              ref={editorRef}
              id={id}
              name={name}
              value={value}
              disabled={disabled}
              placeholder={placeholder}
              language="markdown"
              heightClassName="h-full"
              aria-invalid={ariaInvalid}
              aria-describedby={ariaDescribedBy}
              aria-labelledby={ariaLabelledBy}
              aria-label={ariaLabel}
              extensions={editorExtensions}
              onViewReady={syncHistoryFlags}
              onChange={onChange}
              onBlur={onBlur}
              className="h-full rounded-none border-0 bg-transparent focus-within:ring-0"
            />
          </div>
        )}

        {mode !== "write" && (
          <div
            className={cn(
              "min-h-0 min-w-0 overflow-y-auto bg-card/70 px-5 py-4",
              mode === "split" &&
                "border-t border-border/70 md:border-t-0 md:border-l",
            )}
          >
            <MarkdownRenderer
              content={value}
              variant={previewVariant}
              resolveUploadUrl={resolveUploadUrl}
              emptyFallback={
                <div className="flex h-full min-h-32 items-center justify-center text-center text-xs text-muted-foreground">
                  Nothing to preview yet — start typing Markdown or LaTeX math on
                  the left.
                </div>
              }
            />
          </div>
        )}
      </div>

      <div className="flex shrink-0 items-center justify-between gap-2 border-t border-border/60 bg-muted/20 px-3.5 py-1.5 text-[11px] text-muted-foreground">
        <span className="truncate">
          Supports GFM, code blocks, and <code className="font-mono">$LaTeX$</code>
        </span>
        <span className="shrink-0 tabular-nums">
          {words} {words === 1 ? "word" : "words"} · {value.length} chars
        </span>
      </div>

      {enablePhotoEditor && photoTarget !== null && (
        <React.Suspense fallback={null}>
          <LazyPhotoEditorDialog
            open
            file={photoTarget.file}
            sessionKey={photoTarget.sessionKey}
            title="Edit image before inserting"
            description="Adjust or annotate your image. It will stay local in browser memory until you save."
            onOpenChange={handlePhotoEditorOpenChange}
            onSave={handlePhotoEditorSave}
          />
        </React.Suspense>
      )}
    </div>
  )
}
