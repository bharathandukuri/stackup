import * as React from "react"
import {
  BoldIcon,
  ChevronDownIcon,
  Code2Icon,
  CodeIcon,
  Heading2Icon,
  ImagePlusIcon,
  ItalicIcon,
  LinkIcon,
  ListChecksIcon,
  ListIcon,
  ListOrderedIcon,
  MessageSquareQuoteIcon,
  QuoteIcon,
  Redo2Icon,
  SigmaIcon,
  SquareFunctionIcon,
  StrikethroughIcon,
  TableIcon,
  Undo2Icon,
} from "lucide-react"
import { cn } from "cn"
import { Button } from "@/components/ui/button"
import {
  resolveToolbarItems,
  type ToolbarConfig,
  type ToolbarItem,
} from "@/components/ui/markdown-toolbar-config"
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from "@/components/ui/popover"
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from "@/components/ui/tooltip"

export interface MarkdownEditResult {
  nextValue: string
  selectionStart: number
  selectionEnd: number
}

export type MarkdownTransform = (
  value: string,
  start: number,
  end: number,
) => MarkdownEditResult

const CODE_LANGUAGES = [
  { label: "TypeScript", value: "ts" },
  { label: "JavaScript", value: "js" },
  { label: "Python", value: "python" },
  { label: "Java", value: "java" },
  { label: "C++", value: "cpp" },
  { label: "SQL", value: "sql" },
  { label: "Bash", value: "bash" },
  { label: "JSON", value: "json" },
  { label: "Mermaid", value: "mermaid" },
  { label: "Plain text", value: "text" },
] as const

const MATH_SNIPPETS = [
  { label: "Fraction", latex: "\\frac{a}{b}" },
  { label: "Sum", latex: "\\sum_{i=1}^{n} a_i" },
  { label: "Integral", latex: "\\int_{a}^{b} f(x)\\,dx" },
  { label: "Square root", latex: "\\sqrt{x^2 + y^2}" },
  { label: "Big-O", latex: "O(n \\log n)" },
  { label: "Implies", latex: "A \\implies B" },
  { label: "Matrix", latex: "\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}" },
  { label: "Set", latex: "\\{x \\in \\mathbb{R} \\mid x > 0\\}" },
] as const

/** Toggles wrapping markers (`**`, `*`, `~~`, `` ` ``) cleanly around the selection. */
export function toggleWrapMarker(
  value: string,
  start: number,
  end: number,
  marker: string,
  placeholder: string,
): MarkdownEditResult {
  const len = marker.length
  const selected = value.slice(start, end)

  if (
    selected.length >= len * 2 &&
    selected.startsWith(marker) &&
    selected.endsWith(marker)
  ) {
    const inner = selected.slice(len, -len)
    return {
      nextValue: `${value.slice(0, start)}${inner}${value.slice(end)}`,
      selectionStart: start,
      selectionEnd: start + inner.length,
    }
  }

  if (
    start >= len &&
    value.slice(start - len, start) === marker &&
    value.slice(end, end + len) === marker
  ) {
    return {
      nextValue: `${value.slice(0, start - len)}${selected}${value.slice(end + len)}`,
      selectionStart: start - len,
      selectionEnd: end - len,
    }
  }

  const content = selected || placeholder
  const inserted = `${marker}${content}${marker}`
  return {
    nextValue: `${value.slice(0, start)}${inserted}${value.slice(end)}`,
    selectionStart: start + len,
    selectionEnd: start + len + content.length,
  }
}

export function prefixLines(
  value: string,
  start: number,
  end: number,
  prefix: string,
  placeholder: string,
): MarkdownEditResult {
  const lineStart = value.lastIndexOf("\n", Math.max(0, start - 1)) + 1
  const rawEndIndex = value.indexOf("\n", end)
  const lineEnd = rawEndIndex === -1 ? value.length : rawEndIndex
  const block = value.slice(lineStart, lineEnd)

  if (!block) {
    const inserted = `${prefix}${placeholder}`
    return {
      nextValue: `${value.slice(0, lineStart)}${inserted}${value.slice(lineEnd)}`,
      selectionStart: lineStart + prefix.length,
      selectionEnd: lineStart + inserted.length,
    }
  }

  const lines = block.split("\n")
  const transformed = lines.map((line, index) => {
    const resolvedPrefix = prefix === "1. " ? `${index + 1}. ` : prefix
    return line.startsWith(resolvedPrefix) ? line.slice(resolvedPrefix.length) : `${resolvedPrefix}${line}`
  })
  const joined = transformed.join("\n")
  return {
    nextValue: `${value.slice(0, lineStart)}${joined}${value.slice(lineEnd)}`,
    selectionStart: lineStart,
    selectionEnd: lineStart + joined.length,
  }
}

export function insertBlock(
  value: string,
  start: number,
  end: number,
  snippet: string,
  cursorStart?: number,
  cursorEnd?: number,
): MarkdownEditResult {
  const leading =
    start === 0
      ? ""
      : value[start - 1] !== "\n"
        ? "\n\n"
        : start > 1 && value[start - 2] !== "\n"
          ? "\n"
          : ""
  const trailing = end < value.length && value[end] !== "\n" ? "\n\n" : ""
  const nextValue = `${value.slice(0, start)}${leading}${snippet}${trailing}${value.slice(end)}`
  const baseOffset = start + leading.length
  return {
    nextValue,
    selectionStart: baseOffset + (cursorStart ?? snippet.length),
    selectionEnd: baseOffset + (cursorEnd ?? snippet.length),
  }
}

function buildMarkdownTable(rows: number, cols: number): string {
  const header = `| ${Array.from({ length: cols }, (_, c) => `Header ${c + 1}`).join(" | ")} |`
  const divider = `| ${Array.from({ length: cols }, () => ":---").join(" | ")} |`
  const body = Array.from({ length: Math.max(1, rows - 1) }, (_, r) =>
    `| ${Array.from({ length: cols }, (_, c) => `R${r + 1}C${c + 1}`).join(" | ")} |`,
  ).join("\n")
  return `${header}\n${divider}\n${body}`
}

export const SHORTCUT_TRANSFORMS: Record<string, MarkdownTransform> = {
  b: (v, s, e) => toggleWrapMarker(v, s, e, "**", "bold"),
  i: (v, s, e) => toggleWrapMarker(v, s, e, "*", "italic"),
  e: (v, s, e) => toggleWrapMarker(v, s, e, "`", "code"),
}

interface MarkdownToolbarProps {
  disabled: boolean
  toolbar?: ToolbarConfig
  canUndo?: boolean
  canRedo?: boolean
  onUndo?: () => void
  onRedo?: () => void
  onApply: (transform: MarkdownTransform) => void
  onSelectImageFiles?: (files: File[]) => void
}

export function MarkdownToolbar({
  disabled,
  toolbar = "all",
  canUndo = true,
  canRedo = true,
  onUndo,
  onRedo,
  onApply,
  onSelectImageFiles,
}: MarkdownToolbarProps) {
  const imageInputRef = React.useRef<HTMLInputElement | null>(null)
  const items = React.useMemo(
    () =>
      resolveToolbarItems(toolbar, {
        canInsertImage: Boolean(onSelectImageFiles),
      }),
    [toolbar, onSelectImageFiles],
  )

  if (items.length === 0) {
    return null
  }

  const renderItem = (item: ToolbarItem, index: number): React.ReactNode => {
    switch (item) {
      case "separator":
        return <ToolbarDivider key={`sep-${index}`} />
      case "undo":
        return onUndo ? (
          <ToolbarButton
            key={item}
            label="Undo (Ctrl+Z)"
            disabled={disabled || !canUndo}
            onClick={onUndo}
          >
            <Undo2Icon />
          </ToolbarButton>
        ) : null
      case "redo":
        return onRedo ? (
          <ToolbarButton
            key={item}
            label="Redo (Ctrl+Y)"
            disabled={disabled || !canRedo}
            onClick={onRedo}
          >
            <Redo2Icon />
          </ToolbarButton>
        ) : null
      case "heading":
        return (
          <DropdownMenu key={item}>
            <DropdownMenuTrigger
              render={
                <Button
                  type="button"
                  size="xs"
                  variant="ghost"
                  disabled={disabled}
                  aria-label="Heading level"
                  className="h-7 gap-1 px-2 text-xs"
                />
              }
            >
              <Heading2Icon className="size-3.5" />
              <ChevronDownIcon className="size-3 opacity-60" />
            </DropdownMenuTrigger>
            <DropdownMenuContent align="start" className="min-w-36">
              <DropdownMenuItem
                onClick={() => onApply((v, s, e) => prefixLines(v, s, e, "# ", "Heading 1"))}
              >
                <span className="font-semibold">H1</span> Large heading
              </DropdownMenuItem>
              <DropdownMenuItem
                onClick={() => onApply((v, s, e) => prefixLines(v, s, e, "## ", "Heading 2"))}
              >
                <span className="font-semibold">H2</span> Section heading
              </DropdownMenuItem>
              <DropdownMenuItem
                onClick={() => onApply((v, s, e) => prefixLines(v, s, e, "### ", "Heading 3"))}
              >
                <span className="font-semibold">H3</span> Subheading
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        )
      case "bold":
        return (
          <ToolbarButton
            key={item}
            label="Bold (Ctrl+B)"
            disabled={disabled}
            onClick={() => onApply((v, s, e) => toggleWrapMarker(v, s, e, "**", "bold text"))}
          >
            <BoldIcon />
          </ToolbarButton>
        )
      case "italic":
        return (
          <ToolbarButton
            key={item}
            label="Italic (Ctrl+I)"
            disabled={disabled}
            onClick={() => onApply((v, s, e) => toggleWrapMarker(v, s, e, "*", "italic text"))}
          >
            <ItalicIcon />
          </ToolbarButton>
        )
      case "strikethrough":
        return (
          <ToolbarButton
            key={item}
            label="Strikethrough"
            disabled={disabled}
            onClick={() => onApply((v, s, e) => toggleWrapMarker(v, s, e, "~~", "strikethrough"))}
          >
            <StrikethroughIcon />
          </ToolbarButton>
        )
      case "code":
        return (
          <ToolbarButton
            key={item}
            label="Inline code (Ctrl+E)"
            disabled={disabled}
            onClick={() => onApply((v, s, e) => toggleWrapMarker(v, s, e, "`", "code"))}
          >
            <CodeIcon />
          </ToolbarButton>
        )
      case "inlineMath":
        return (
          <ToolbarButton
            key={item}
            label="Inline math ($...$)"
            disabled={disabled}
            onClick={() => onApply((v, s, e) => toggleWrapMarker(v, s, e, "$", "x"))}
          >
            <SigmaIcon />
          </ToolbarButton>
        )
      case "blockMath":
        return (
          <ToolbarButton
            key={item}
            label="Block math ($$...$$)"
            disabled={disabled}
            onClick={() =>
              onApply((v, s, e) => {
                const selected = v.slice(s, e)
                const body = selected || "x"
                const snippet = `$$\n${body}\n$$`
                return insertBlock(v, s, e, snippet, 3, 3 + body.length)
              })
            }
          >
            <SquareFunctionIcon />
          </ToolbarButton>
        )
      case "math":
        return <MathInsertPopover key={item} disabled={disabled} onApply={onApply} />
      case "bulletList":
        return (
          <ToolbarButton
            key={item}
            label="Bullet list"
            disabled={disabled}
            onClick={() => onApply((v, s, e) => prefixLines(v, s, e, "- ", "List item"))}
          >
            <ListIcon />
          </ToolbarButton>
        )
      case "orderedList":
        return (
          <ToolbarButton
            key={item}
            label="Numbered list"
            disabled={disabled}
            onClick={() => onApply((v, s, e) => prefixLines(v, s, e, "1. ", "List item"))}
          >
            <ListOrderedIcon />
          </ToolbarButton>
        )
      case "checklist":
        return (
          <ToolbarButton
            key={item}
            label="Checklist"
            disabled={disabled}
            onClick={() => onApply((v, s, e) => prefixLines(v, s, e, "- [ ] ", "Task item"))}
          >
            <ListChecksIcon />
          </ToolbarButton>
        )
      case "quote":
        return (
          <ToolbarButton
            key={item}
            label="Blockquote"
            disabled={disabled}
            onClick={() => onApply((v, s, e) => prefixLines(v, s, e, "> ", "Quote"))}
          >
            <QuoteIcon />
          </ToolbarButton>
        )
      case "codeBlock":
        return <CodeBlockMenu key={item} disabled={disabled} onApply={onApply} />
      case "link":
        return <LinkInsertPopover key={item} disabled={disabled} onApply={onApply} />
      case "image":
        return onSelectImageFiles ? (
          <React.Fragment key={item}>
            <input
              ref={imageInputRef}
              type="file"
              accept="image/png,image/jpeg,image/gif,image/webp"
              multiple
              className="hidden"
              onChange={(event) => {
                const fileList = event.target.files
                if (fileList && fileList.length > 0) {
                  onSelectImageFiles(Array.from(fileList))
                }
                event.currentTarget.value = ""
              }}
            />
            <ToolbarButton
              label="Insert image"
              disabled={disabled}
              onClick={() => imageInputRef.current?.click()}
            >
              <ImagePlusIcon />
            </ToolbarButton>
          </React.Fragment>
        ) : null
      case "table":
        return <TableGridPopover key={item} disabled={disabled} onApply={onApply} />
      case "callout":
        return <CalloutMenu key={item} disabled={disabled} onApply={onApply} />
    }
  }

  return (
    <div
      data-slot="markdown-toolbar"
      className="flex flex-wrap items-center gap-1 border-b border-border/60 bg-muted/20 px-3 py-1.5"
    >
      {items.map((item, index) => renderItem(item, index))}
    </div>
  )
}

function ToolbarDivider() {
  return <span aria-hidden="true" className="mx-1 h-4 w-px shrink-0 bg-border/80" />
}

function ToolbarButton({
  label,
  disabled,
  onClick,
  children,
}: {
  label: string
  disabled: boolean
  onClick: () => void
  children: React.ReactNode
}) {
  return (
    <Tooltip>
      <TooltipTrigger
        render={
          <Button
            type="button"
            size="icon-xs"
            variant="ghost"
            disabled={disabled}
            aria-label={label}
            className="size-7 rounded-lg"
            onClick={onClick}
          />
        }
      >
        {children}
      </TooltipTrigger>
      <TooltipContent>{label}</TooltipContent>
    </Tooltip>
  )
}

function CodeBlockMenu({
  disabled,
  onApply,
}: {
  disabled: boolean
  onApply: (transform: MarkdownTransform) => void
}) {
  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        render={
          <Button
            type="button"
            size="xs"
            variant="ghost"
            disabled={disabled}
            className="h-7 gap-1 rounded-lg px-2 text-xs"
          />
        }
      >
        <Code2Icon className="size-3.5" />
        <span className="hidden sm:inline">Code</span>
        <ChevronDownIcon className="size-3 opacity-60" />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="start" className="min-w-40">
        {CODE_LANGUAGES.map((lang) => (
          <DropdownMenuItem
            key={lang.value}
            onClick={() =>
              onApply((v, s, e) => {
                const selected = v.slice(s, e)
                const body = selected || "// code"
                const snippet = `\`\`\`${lang.value}\n${body}\n\`\`\``
                const offset = 4 + lang.value.length
                return insertBlock(v, s, e, snippet, offset, offset + body.length)
              })
            }
          >
            <span>{lang.label}</span>
            <span className="ml-auto font-mono text-[10px] text-muted-foreground">
              {lang.value}
            </span>
          </DropdownMenuItem>
        ))}
      </DropdownMenuContent>
    </DropdownMenu>
  )
}

function MathInsertPopover({
  disabled,
  onApply,
}: {
  disabled: boolean
  onApply: (transform: MarkdownTransform) => void
}) {
  const [open, setOpen] = React.useState(false)
  const [expression, setExpression] = React.useState("E = mc^2")
  const [displayMode, setDisplayMode] = React.useState<"inline" | "block">("inline")

  const insertMath = (latex: string, mode: "inline" | "block") => {
    const trimmed = latex.trim() || "x"
    onApply((v, s, e) =>
      mode === "inline"
        ? {
            nextValue: `${v.slice(0, s)}$${trimmed}$${v.slice(e)}`,
            selectionStart: s + 1,
            selectionEnd: s + 1 + trimmed.length,
          }
        : insertBlock(v, s, e, `$$\n${trimmed}\n$$`, 3, 3 + trimmed.length),
    )
    setOpen(false)
  }

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger
        render={
          <Button
            type="button"
            size="xs"
            variant="ghost"
            disabled={disabled}
            className="h-7 gap-1 rounded-lg px-2 text-xs"
          />
        }
      >
        <SigmaIcon className="size-3.5" />
        <span className="hidden sm:inline">Math</span>
      </PopoverTrigger>
      <PopoverContent align="start" className="w-80 gap-3 rounded-2xl p-3.5">
        <div className="flex items-center justify-between">
          <span className="text-xs font-semibold">Insert LaTeX Math</span>
          <div className="inline-flex rounded-lg bg-muted p-0.5 text-[11px]">
            <button
              type="button"
              onClick={() => setDisplayMode("inline")}
              className={cn(
                "rounded-md px-2 py-0.5 font-medium transition-colors",
                displayMode === "inline"
                  ? "bg-background text-foreground shadow-2xs"
                  : "text-muted-foreground",
              )}
            >
              Inline $...$
            </button>
            <button
              type="button"
              onClick={() => setDisplayMode("block")}
              className={cn(
                "rounded-md px-2 py-0.5 font-medium transition-colors",
                displayMode === "block"
                  ? "bg-background text-foreground shadow-2xs"
                  : "text-muted-foreground",
              )}
            >
              Block $$...$$
            </button>
          </div>
        </div>

        <div className="flex flex-wrap gap-1.5">
          {MATH_SNIPPETS.map((snippet) => (
            <button
              key={snippet.label}
              type="button"
              onClick={() => setExpression(snippet.latex)}
              className="rounded-lg border border-border/80 bg-muted/40 px-2 py-1 text-[11px] font-medium hover:border-primary/40 hover:bg-muted"
            >
              {snippet.label}
            </button>
          ))}
        </div>

        <div className="space-y-1.5">
          <Label className="text-[11px] text-muted-foreground">LaTeX expression</Label>
          <Input
            value={expression}
            onChange={(event) => setExpression(event.target.value)}
            placeholder="\\frac{a}{b}"
            className="h-8 rounded-xl font-mono text-xs"
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                event.preventDefault()
                insertMath(expression, displayMode)
              }
            }}
          />
        </div>

        <Button
          type="button"
          size="xs"
          className="w-full rounded-xl"
          onClick={() => insertMath(expression, displayMode)}
        >
          Insert equation
        </Button>
      </PopoverContent>
    </Popover>
  )
}

function LinkInsertPopover({
  disabled,
  onApply,
}: {
  disabled: boolean
  onApply: (transform: MarkdownTransform) => void
}) {
  const [open, setOpen] = React.useState(false)
  const [label, setLabel] = React.useState("")
  const [url, setUrl] = React.useState("https://")

  const handleInsert = () => {
    const cleanUrl = url.trim() || "https://example.com"
    onApply((v, s, e) => {
      const selected = v.slice(s, e)
      const text = label.trim() || selected || "link text"
      const md = `[${text}](${cleanUrl})`
      return {
        nextValue: `${v.slice(0, s)}${md}${v.slice(e)}`,
        selectionStart: s + md.length,
        selectionEnd: s + md.length,
      }
    })
    setLabel("")
    setUrl("https://")
    setOpen(false)
  }

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger
        render={
          <Button
            type="button"
            size="icon-xs"
            variant="ghost"
            disabled={disabled}
            aria-label="Insert link"
            className="size-7 rounded-lg"
          />
        }
      >
        <LinkIcon />
      </PopoverTrigger>
      <PopoverContent align="start" className="w-72 gap-2.5 rounded-2xl p-3.5">
        <span className="text-xs font-semibold">Insert Link</span>
        <div className="space-y-1.5">
          <Label className="text-[11px] text-muted-foreground">Label (optional)</Label>
          <Input
            value={label}
            onChange={(event) => setLabel(event.target.value)}
            placeholder="Documentation"
            className="h-8 rounded-xl text-xs"
          />
        </div>
        <div className="space-y-1.5">
          <Label className="text-[11px] text-muted-foreground">URL</Label>
          <Input
            value={url}
            onChange={(event) => setUrl(event.target.value)}
            placeholder="https://example.com"
            className="h-8 rounded-xl text-xs"
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                event.preventDefault()
                handleInsert()
              }
            }}
          />
        </div>
        <Button type="button" size="xs" className="rounded-xl" onClick={handleInsert}>
          Insert link
        </Button>
      </PopoverContent>
    </Popover>
  )
}

function TableGridPopover({
  disabled,
  onApply,
}: {
  disabled: boolean
  onApply: (transform: MarkdownTransform) => void
}) {
  const [open, setOpen] = React.useState(false)
  const [hovered, setHovered] = React.useState<{ rows: number; cols: number }>({
    rows: 3,
    cols: 3,
  })

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger
        render={
          <Button
            type="button"
            size="icon-xs"
            variant="ghost"
            disabled={disabled}
            aria-label="Insert table"
            className="size-7 rounded-lg"
          />
        }
      >
        <TableIcon />
      </PopoverTrigger>
      <PopoverContent align="end" className="w-auto gap-2 rounded-2xl p-3">
        <div className="flex items-center justify-between text-xs font-medium">
          <span>Insert table</span>
          <span className="text-muted-foreground tabular-nums">
            {hovered.rows} × {hovered.cols}
          </span>
        </div>
        <div className="grid grid-cols-5 gap-1">
          {Array.from({ length: 25 }, (_, index) => {
            const row = Math.floor(index / 5) + 1
            const col = (index % 5) + 1
            const active = row <= hovered.rows && col <= hovered.cols
            return (
              <button
                key={index}
                type="button"
                aria-label={`Insert ${row} by ${col} table`}
                onMouseEnter={() => setHovered({ rows: row, cols: col })}
                onClick={() => {
                  const table = buildMarkdownTable(row, col)
                  onApply((v, s, e) => insertBlock(v, s, e, table))
                  setOpen(false)
                }}
                className={cn(
                  "size-5 rounded-md border transition-colors",
                  active
                    ? "border-primary bg-primary/20"
                    : "border-border/80 bg-muted/40 hover:border-primary/50",
                )}
              />
            )
          })}
        </div>
      </PopoverContent>
    </Popover>
  )
}

const CALLOUT_PRESETS = [
  { label: "Note", tag: "NOTE" },
  { label: "Tip", tag: "TIP" },
  { label: "Important", tag: "IMPORTANT" },
  { label: "Warning", tag: "WARNING" },
  { label: "Caution", tag: "CAUTION" },
] as const

function CalloutMenu({
  disabled,
  onApply,
}: {
  disabled: boolean
  onApply: (transform: MarkdownTransform) => void
}) {
  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        render={
          <Button
            type="button"
            size="xs"
            variant="ghost"
            disabled={disabled}
            aria-label="Insert callout"
            className="h-7 gap-1 rounded-lg px-2 text-xs"
          />
        }
      >
        <MessageSquareQuoteIcon className="size-3.5" />
        <span className="hidden sm:inline">Callout</span>
        <ChevronDownIcon className="size-3 opacity-60" />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="start" className="min-w-36">
        {CALLOUT_PRESETS.map((preset) => (
          <DropdownMenuItem
            key={preset.tag}
            onClick={() =>
              onApply((v, s, e) => {
                const selected = v.slice(s, e)
                const body = selected || `${preset.label} details...`
                const header = `> [!${preset.tag}]\n> `
                const snippet = `${header}${body.replace(/\n/g, "\n> ")}`
                return insertBlock(
                  v,
                  s,
                  e,
                  snippet,
                  header.length,
                  snippet.length,
                )
              })
            }
          >
            {preset.label}
          </DropdownMenuItem>
        ))}
      </DropdownMenuContent>
    </DropdownMenu>
  )
}
