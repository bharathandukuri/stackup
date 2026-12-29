"use client"

import * as React from "react"
import {
  AlertTriangle,
  CheckIcon,
  CopyIcon,
  Download,
  Maximize2,
} from "lucide-react"
import { cn } from "cn"
import { Button } from "@/components/ui/button"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogTitle,
} from "@/components/ui/dialog"
import { Spinner } from "@/components/ui/spinner"

let queue: Promise<unknown> = Promise.resolve()
let counter = 0

const INIT_DIRECTIVE_RE = /%%\{([\s\S]*?)\}%%/g
const SECURITY_LEVEL_KEY_RE =
  /(['"]?securityLevel['"]?\s*:\s*(?:'[^']*'|"[^"]*"|[^,}\s]+)\s*,?)/gi

/**
 * Removes any `securityLevel` overrides inside Mermaid `%%{init: ...}%%`
 * directives so diagram content can never downgrade `securityLevel: "strict"`.
 */
export function stripSecurityLevelDirective(source: string): string {
  return source.replace(INIT_DIRECTIVE_RE, (full, body: string) => {
    if (!/securityLevel/i.test(body)) return full
    const cleaned = body
      .replace(SECURITY_LEVEL_KEY_RE, "")
      .replace(/,\s*}/g, "}")
      .replace(/\{\s*,/g, "{")
    return `%%{${cleaned}}%%`
  })
}

function useDomDark(mode: "light" | "dark" | "auto" = "auto"): boolean {
  const [domDark, setDomDark] = React.useState(() =>
    typeof document !== "undefined"
      ? document.documentElement.classList.contains("dark")
      : false,
  )

  React.useEffect(() => {
    if (mode !== "auto" || typeof document === "undefined") return
    const el = document.documentElement
    const sync = () => setDomDark(el.classList.contains("dark"))
    sync()
    const observer = new MutationObserver(sync)
    observer.observe(el, { attributes: true, attributeFilter: ["class"] })
    return () => observer.disconnect()
  }, [mode])

  if (mode === "dark") return true
  if (mode === "light") return false
  return domDark
}

function renderMermaidDiagram(code: string, dark: boolean): Promise<string> {
  const safeCode = stripSecurityLevelDirective(code)
  const job = queue.then(async () => {
    const { default: mermaid } = await import("mermaid")
    mermaid.initialize({
      startOnLoad: false,
      securityLevel: "strict",
      suppressErrorRendering: true,
      theme: "base",
      fontFamily: "var(--font-sans, system-ui, sans-serif)",
      themeVariables: dark
        ? {
            background: "#161a1f",
            primaryColor: "#1f2937",
            primaryBorderColor: "#52525b",
            primaryTextColor: "#f4f4f5",
            secondaryColor: "#27272a",
            tertiaryColor: "#18181b",
            lineColor: "#a1a1aa",
            textColor: "#f4f4f5",
            noteBkgColor: "#27272a",
            noteTextColor: "#e4e4e7",
            edgeLabelBackground: "#161a1f",
            fontSize: "14px",
          }
        : {
            background: "#ffffff",
            primaryColor: "#f4f4f5",
            primaryBorderColor: "#d4d4d8",
            primaryTextColor: "#18181b",
            secondaryColor: "#fafafa",
            tertiaryColor: "#ffffff",
            lineColor: "#71717a",
            textColor: "#18181b",
            noteBkgColor: "#f4f4f5",
            noteTextColor: "#27272a",
            edgeLabelBackground: "#ffffff",
            fontSize: "14px",
          },
    })

    const id = `mmd-${++counter}`
    try {
      return (await mermaid.render(id, safeCode)).svg
    } finally {
      document.getElementById(id)?.remove()
      document.getElementById(`d${id}`)?.remove()
    }
  })

  queue = job.catch(() => undefined)
  return job
}

function downloadSvgString(svg: string, filename = "diagram") {
  const url = URL.createObjectURL(new Blob([svg], { type: "image/svg+xml" }))
  const link = Object.assign(document.createElement("a"), {
    href: url,
    download: `${filename}.svg`,
  })
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export interface MermaidRendererProps {
  code: string
  theme?: "auto" | "light" | "dark"
  debounceMs?: number
  className?: string
}

/**
 * Lazy-loaded, theme-aware Mermaid SVG renderer pinned to `securityLevel: "strict"`.
 */
export function MermaidRenderer({
  code,
  theme = "auto",
  debounceMs = 280,
  className,
}: MermaidRendererProps) {
  const isDark = useDomDark(theme)
  const [svg, setSvg] = React.useState<string | null>(null)
  const [error, setError] = React.useState<string | null>(null)
  const [open, setOpen] = React.useState(false)
  const [copied, setCopied] = React.useState(false)

  React.useEffect(() => {
    if (!copied) return
    const timer = setTimeout(() => setCopied(false), 1800)
    return () => clearTimeout(timer)
  }, [copied])

  React.useEffect(() => {
    if (!code.trim()) return
    let alive = true
    const timer = setTimeout(
      () => {
        renderMermaidDiagram(code, isDark)
          .then((rendered) => {
            if (!alive) return
            setSvg(rendered)
            setError(null)
          })
          .catch((err: unknown) => {
            if (!alive) return
            const e = err instanceof Error ? err : new Error(String(err))
            const msg = e.message.split("\n").slice(0, 4).join("\n")
            setError(msg)
          })
      },
      svg ? debounceMs : 0,
    )

    return () => {
      alive = false
      clearTimeout(timer)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [code, isDark, debounceMs])

  const handleCopy = () => {
    navigator.clipboard
      ?.writeText(code)
      .then(() => setCopied(true))
      .catch(() => {})
  }

  if (!code.trim()) {
    return (
      <div
        data-slot="mermaid-renderer"
        className={cn(
          "flex min-h-24 items-center justify-center text-xs text-muted-foreground",
          className,
        )}
      >
        No diagram source provided.
      </div>
    )
  }

  return (
    <div
      data-slot="mermaid-renderer"
      data-not-typeset
      className={cn("group", className)}
    >
      {svg && !error ? (
        <div
          data-slot="mermaid-diagram"
          className="w-full overflow-x-auto"
          dangerouslySetInnerHTML={{ __html: svg }}
        />
      ) : !error ? (
        <Spinner className="my-6 size-5 text-muted-foreground" />
      ) : null}

      {error && (
        <div
          data-slot="mermaid-error"
          role="alert"
          className="w-full space-y-2 rounded-md border border-destructive/40 bg-destructive/5 p-3 font-sans text-xs text-destructive"
        >
          <div className="flex items-center gap-1.5 font-semibold">
            <AlertTriangle className="size-3.5" />
            <span>Diagram syntax error</span>
          </div>
          <pre className="whitespace-pre-wrap font-mono text-[11px] opacity-90">
            {error}
          </pre>
          <pre
            data-slot="mermaid-error-source"
            className="overflow-x-auto rounded bg-muted/60 p-2 font-mono text-[11px] text-foreground"
          >
            <code>{code}</code>
          </pre>
        </div>
      )}

      <div data-slot="mermaid-tools">
        <Button
          type="button"
          variant="ghost"
          size="icon-xs"
          aria-label={copied ? "Copied Mermaid source" : "Copy Mermaid source"}
          onClick={handleCopy}
          className="bg-background/80 ring-1 ring-border/70"
        >
          {copied ? <CheckIcon /> : <CopyIcon />}
        </Button>
        {svg && !error && (
          <Button
            type="button"
            variant="ghost"
            size="icon-xs"
            aria-label="Expand diagram"
            onClick={() => setOpen(true)}
            className="bg-background/80 ring-1 ring-border/70"
          >
            <Maximize2 />
          </Button>
        )}
      </div>

      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-h-[92vh] overflow-auto sm:max-w-[min(94vw,1100px)]">
          <DialogTitle className="flex items-center gap-2 text-sm">
            <span>Diagram</span>
            {svg && (
              <Button
                type="button"
                variant="outline"
                size="xs"
                className="gap-1"
                onClick={() => downloadSvgString(svg)}
              >
                <Download className="size-3" />
                <span>SVG</span>
              </Button>
            )}
          </DialogTitle>
          <DialogDescription className="sr-only">
            Expanded Mermaid diagram preview
          </DialogDescription>
          {svg && (
            <div
              className="flex w-full justify-center overflow-auto py-2 [&_svg]:h-auto [&_svg]:max-w-full"
              dangerouslySetInnerHTML={{ __html: svg }}
            />
          )}
        </DialogContent>
      </Dialog>
    </div>
  )
}
