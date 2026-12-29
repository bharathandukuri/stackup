import * as React from "react"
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
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { Textarea } from "@/components/ui/textarea"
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
  className?: string
  "aria-invalid"?: boolean
  "aria-describedby"?: string
  resolveUploadUrl?: (uploadKey: string) => string | null
  onStageImages?: MarkdownStageImagesHandler
  onChange?: (value: string) => void
  onBlur?: () => void
}

/**
 * Clean shadcn Markdown & LaTeX editor with Write / Split / Preview modes,
 * smart formatting popovers, keyboard shortcuts, and fullscreen focus dialog.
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
  className,
  "aria-invalid": ariaInvalid,
  "aria-describedby": ariaDescribedBy,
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
        copied={copied}
        isFullscreen={false}
        ariaInvalid={ariaInvalid}
        ariaDescribedBy={ariaDescribedBy}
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
  copied: boolean
  isFullscreen: boolean
  ariaInvalid?: boolean
  ariaDescribedBy?: string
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
  copied,
  isFullscreen,
  ariaInvalid,
  ariaDescribedBy,
  resolveUploadUrl,
  onStageImages,
  className,
  onModeChange,
  onChange,
  onBlur,
  onCopy,
  onToggleFullscreen,
}: MarkdownEditorSurfaceProps) {
  const textareaRef = React.useRef<HTMLTextAreaElement | null>(null)
  const latestValueRef = React.useRef(value)
  React.useEffect(() => {
    latestValueRef.current = value
  }, [value])

  const applyTransform = (transform: MarkdownTransform) => {
    if (disabled || mode === "preview") {
      return
    }
    const textarea = textareaRef.current
    const start = textarea?.selectionStart ?? value.length
    const end = textarea?.selectionEnd ?? value.length
    const result = transform(value, start, end)
    onChange(result.nextValue)

    requestAnimationFrame(() => {
      const target = textareaRef.current
      if (!target) {
        return
      }
      target.focus()
      target.setSelectionRange(result.selectionStart, result.selectionEnd)
    })
  }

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

    const textarea = textareaRef.current
    const rawStart = textarea?.selectionStart ?? latestValueRef.current.length
    const rawEnd = textarea?.selectionEnd ?? latestValueRef.current.length

    const snippets = await onStageImages(imageFiles, { source })
    if (!snippets || snippets.length === 0) {
      return
    }

    const current = latestValueRef.current
    const start = Math.min(rawStart, current.length)
    const end = Math.min(rawEnd, current.length)
    const insertion = snippets.join("\n")
    const nextValue = `${current.slice(0, start)}${insertion}${current.slice(end)}`
    const nextCursor = start + insertion.length
    onChange(nextValue)

    requestAnimationFrame(() => {
      const target = textareaRef.current
      if (!target) {
        return
      }
      target.focus()
      target.setSelectionRange(nextCursor, nextCursor)
    })
  }

  const handleKeyDown = (event: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (disabled) {
      return
    }

    if (event.key === "Tab") {
      event.preventDefault()
      const textarea = event.currentTarget
      const start = textarea.selectionStart
      const end = textarea.selectionEnd
      const nextValue = `${value.slice(0, start)}  ${value.slice(end)}`
      onChange(nextValue)
      requestAnimationFrame(() => {
        textarea.setSelectionRange(start + 2, start + 2)
      })
      return
    }

    if (!(event.ctrlKey || event.metaKey) || event.altKey) {
      return
    }

    const transform = SHORTCUT_TRANSFORMS[event.key.toLowerCase()]
    if (transform) {
      event.preventDefault()
      applyTransform(transform)
    }
  }

  const words = countWords(value)

  return (
    <div
      data-slot="markdown-editor"
      aria-invalid={ariaInvalid || undefined}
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
                    onClick={() => onChange("")}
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
          <div className="min-h-0 min-w-0 overflow-hidden">
            <Textarea
              ref={textareaRef}
              id={id}
              name={name}
              value={value}
              required={required}
              disabled={disabled}
              placeholder={placeholder}
              aria-invalid={ariaInvalid}
              aria-describedby={ariaDescribedBy}
              onBlur={onBlur}
              onChange={(event) => onChange(event.target.value)}
              onKeyDown={handleKeyDown}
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
              className="field-sizing-fixed h-full w-full resize-none overflow-y-auto rounded-none border-0 bg-transparent px-4 py-3.5 font-mono text-[13px] leading-relaxed focus-visible:border-transparent focus-visible:ring-0"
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
    </div>
  )
}
