import * as React from "react"
import Markdown, { defaultUrlTransform, type Components } from "react-markdown"
import rehypeKatex from "rehype-katex"
import rehypeRaw from "rehype-raw"
import rehypeSanitize, { defaultSchema } from "rehype-sanitize"
import rehypeSlug from "rehype-slug"
import remarkGfm from "remark-gfm"
import remarkMath from "remark-math"
import { cn } from "cn"
import { useTheme } from "@/components/theme-provider"
import {
  CodeBlock,
  CodeBlockActions,
  CodeBlockContent,
  CodeBlockCopyButton,
  CodeBlockHeader,
  CodeBlockLine,
  CodeBlockTitle,
} from "@/components/ui/code-block"
import { CalloutBlock } from "@/components/ui/markdown-callout"
import { ImageRenderer } from "@/components/ui/markdown-image"
import { rehypeAlerts, type AlertType } from "@/lib/markdown-plugins"

const LazyMermaidRenderer = React.lazy(() =>
  import("@/components/ui/mermaid-renderer").then((m) => ({
    default: m.MermaidRenderer,
  })),
)

type ShikiModule = typeof import("shiki/bundle/web")
type ThemedTokenLine = Awaited<ReturnType<ShikiModule["codeToTokens"]>>["tokens"]

let shikiModulePromise: Promise<ShikiModule> | null = null

function loadShiki(): Promise<ShikiModule> {
  if (!shikiModulePromise) {
    shikiModulePromise = import("shiki/bundle/web")
  }
  return shikiModulePromise
}

function useResolvedDarkMode(): boolean {
  const { theme } = useTheme()
  if (theme === "dark") {
    return true
  }
  if (theme === "light") {
    return false
  }
  return (
    typeof window !== "undefined" &&
    window.matchMedia("(prefers-color-scheme: dark)").matches
  )
}

function extractCodeText(node: React.ReactNode): string {
  if (typeof node === "string" || typeof node === "number") {
    return String(node)
  }
  if (Array.isArray(node)) {
    return node.map(extractCodeText).join("")
  }
  if (React.isValidElement<{ children?: React.ReactNode }>(node)) {
    return extractCodeText(node.props.children)
  }
  return ""
}

function MarkdownCodeBlock({
  code,
  language,
}: {
  code: string
  language?: string
}) {
  const isDark = useResolvedDarkMode()
  const [tokenState, setTokenState] = React.useState<{
    key: string
    lines: ThemedTokenLine
  } | null>(null)

  const trimmedCode = code.replace(/\n$/, "")
  const normalizedLang = language?.trim().toLowerCase() || "text"
  const shikiTheme = isDark ? "github-dark" : "github-light"
  const cacheKey = `${normalizedLang}:${shikiTheme}:${trimmedCode}`

  React.useEffect(() => {
    let cancelled = false

    loadShiki()
      .then(async (shiki) => {
        const lang =
          normalizedLang in shiki.bundledLanguages ? normalizedLang : "text"
        const result = await shiki.codeToTokens(trimmedCode, {
          lang: lang as keyof typeof shiki.bundledLanguages | "text",
          theme: shikiTheme,
        })
        if (!cancelled) {
          setTokenState({ key: cacheKey, lines: result.tokens })
        }
      })
      .catch(() => {
        // Keep plain monospace fallback on highlight failure.
      })

    return () => {
      cancelled = true
    }
  }, [cacheKey, normalizedLang, shikiTheme, trimmedCode])

  const activeLines = tokenState?.key === cacheKey ? tokenState.lines : null
  const hasMultipleLines = trimmedCode.includes("\n")

  return (
    <CodeBlock
      size="sm"
      className="not-typeset rounded-2xl border border-border/80 bg-muted/45 shadow-xs ring-0"
    >
      <CodeBlockHeader className="border-b border-border/60 bg-muted/40 px-3.5 py-2">
        <CodeBlockTitle className="font-mono text-[11px] font-medium tracking-wide text-muted-foreground uppercase">
          {normalizedLang}
        </CodeBlockTitle>
      </CodeBlockHeader>
      <CodeBlockActions className="top-1.5! end-2! opacity-75! transition-opacity group-hover/code-block:opacity-100!">
        <CodeBlockCopyButton value={trimmedCode} />
      </CodeBlockActions>
      <CodeBlockContent lineNumbers={hasMultipleLines} className="px-3.5 py-3">
        {activeLines
          ? activeLines.map((line, lineIndex) => (
              <CodeBlockLine key={lineIndex}>
                {line.length === 0
                  ? ""
                  : line.map((token, tokenIndex) => (
                      <span
                        key={tokenIndex}
                        style={token.color ? { color: token.color } : undefined}
                      >
                        {token.content}
                      </span>
                    ))}
              </CodeBlockLine>
            ))
          : trimmedCode}
      </CodeBlockContent>
    </CodeBlock>
  )
}

const markdownComponents: Components = {
  pre({ children }) {
    const childArray = React.Children.toArray(children)
    const codeElement = childArray.find((child) =>
      React.isValidElement<{
        className?: string
        children?: React.ReactNode
      }>(child),
    )

    if (
      React.isValidElement<{
        className?: string
        children?: React.ReactNode
      }>(codeElement)
    ) {
      const className = codeElement.props.className ?? ""
      const langMatch = /language-([^\s]+)/.exec(className)
      const language = langMatch?.[1]
      const rawCode = extractCodeText(codeElement.props.children)

      if (language?.toLowerCase() === "mermaid") {
        return (
          <React.Suspense
            fallback={
              <div
                data-slot="mermaid-renderer"
                className="py-6 text-xs text-muted-foreground"
              >
                Loading diagram...
              </div>
            }
          >
            <LazyMermaidRenderer code={rawCode} />
          </React.Suspense>
        )
      }

      return <MarkdownCodeBlock code={rawCode} language={language} />
    }

    return <pre>{children}</pre>
  },
  div({ children, ...props }) {
    const calloutType = (
      props as Record<string, unknown>
    )["data-callout-type"] as AlertType | undefined
    if (calloutType) {
      const rest = { ...(props as Record<string, unknown>) }
      delete rest["data-callout-type"]
      return (
        <CalloutBlock
          type={calloutType}
          {...(rest as React.HTMLAttributes<HTMLDivElement>)}
        >
          {children}
        </CalloutBlock>
      )
    }
    return <div {...props}>{children}</div>
  },
  table({ children, ...props }) {
    return (
      <div className="typeset-scroll">
        <table {...props}>{children}</table>
      </div>
    )
  },
  a({ href, children, ...props }) {
    const isExternal =
      typeof href === "string" && /^https?:\/\//i.test(href.trim())
    return (
      <a
        href={href}
        target={isExternal ? "_blank" : undefined}
        rel={isExternal ? "noopener noreferrer" : undefined}
        {...props}
      >
        {children}
      </a>
    )
  },
  input({ type, ...props }) {
    if (type === "checkbox") {
      return <input type="checkbox" {...props} disabled />
    }
    return <input type={type} {...props} />
  },
  img(props) {
    return <ImageRenderer {...props} />
  },
}

const FORBIDDEN_TAGS = new Set([
  "script",
  "iframe",
  "object",
  "embed",
  "style",
  "source",
])

const SANITIZE_SCHEMA: Parameters<typeof rehypeSanitize>[0] = {
  ...defaultSchema,
  tagNames: (defaultSchema.tagNames ?? []).filter(
    (tag) => !FORBIDDEN_TAGS.has(tag),
  ),
  attributes: {
    ...defaultSchema.attributes,
    "*": (defaultSchema.attributes?.["*"] ?? []).filter(
      (attr) => attr !== "style",
    ),
    a: ["href", "title", "target", "rel"],
    img: ["src", "alt", "title", "width", "height"],
    code: [["className", /^language-./, "math", "math-inline", "math-display"]],
    span: [["className", "math", "math-inline", "math-display"]],
    div: [["className", "math", "math-inline", "math-display"]],
  },
  protocols: {
    ...defaultSchema.protocols,
    href: ["http", "https", "mailto"],
    src: ["https", "blob"],
  },
}

const PREVIEW_SANITIZE_SCHEMA: Parameters<typeof rehypeSanitize>[0] = {
  ...SANITIZE_SCHEMA,
  protocols: {
    ...SANITIZE_SCHEMA.protocols,
    src: ["https", "upload"],
  },
}

const REMARK_PLUGINS = [remarkGfm, remarkMath]

function createRehypePlugins(
  schema: typeof SANITIZE_SCHEMA,
  headingPrefix: string,
): React.ComponentProps<typeof Markdown>["rehypePlugins"] {
  return [
    rehypeRaw,
    [rehypeSanitize, schema],
    [rehypeSlug, { prefix: headingPrefix }],
    rehypeAlerts,
    [rehypeKatex, { strict: false, throwOnError: false }],
  ]
}

export interface MarkdownRendererProps {
  content: string
  variant?: "default" | "compact"
  emptyFallback?: React.ReactNode
  className?: string
  /**
   * Editor preview only: resolves staged `upload://<key>` image URLs into
   * temporary browser Object URLs. When omitted, `upload:` URLs are stripped.
   */
  resolveUploadUrl?: (uploadKey: string) => string | null
}

/**
 * Renders GFM Markdown, LaTeX math (KaTeX), Mermaid diagrams, callouts,
 * zoomable images, and syntax-highlighted code blocks (Shiki + `CodeBlock`)
 * inside shadcn's `.typeset` typography system.
 */
export function MarkdownRenderer({
  content,
  variant = "default",
  emptyFallback = null,
  className,
  resolveUploadUrl,
}: MarkdownRendererProps) {
  const reactId = React.useId()
  const headingPrefix = React.useMemo(
    () => `md-${reactId.replace(/[^a-zA-Z0-9_-]/g, "")}-`,
    [reactId],
  )
  const containerRef = React.useRef<HTMLDivElement>(null)

  const rehypePlugins = React.useMemo(
    () =>
      createRehypePlugins(
        resolveUploadUrl ? PREVIEW_SANITIZE_SCHEMA : SANITIZE_SCHEMA,
        headingPrefix,
      ),
    [resolveUploadUrl, headingPrefix],
  )

  const urlTransform = React.useMemo<
    React.ComponentProps<typeof Markdown>["urlTransform"] | undefined
  >(
    () =>
      resolveUploadUrl
        ? (url, key, node) => {
            if (key === "src" && node.tagName === "img") {
              const trimmed = url.trim()
              if (trimmed.startsWith("upload://")) {
                const uploadKey = trimmed.slice("upload://".length).trim()
                return (uploadKey ? resolveUploadUrl(uploadKey) : null) ?? ""
              }
            }
            return defaultUrlTransform(url)
          }
        : undefined,
    [resolveUploadUrl],
  )

  const handleClick = React.useCallback(
    (event: React.MouseEvent<HTMLDivElement>) => {
      const anchor = (event.target as HTMLElement | null)?.closest("a")
      const href = anchor?.getAttribute("href")
      if (!href || !href.startsWith("#") || href.length <= 1) return

      const slug = decodeURIComponent(href.slice(1))
      const scoped = containerRef.current?.querySelector(
        `#${CSS.escape(headingPrefix + slug)}`,
      )
      const target = scoped ?? document.getElementById(slug)
      if (!target) return

      event.preventDefault()
      target.scrollIntoView({ behavior: "smooth", block: "start" })
    },
    [headingPrefix],
  )

  if (!content.trim()) {
    return emptyFallback ? <>{emptyFallback}</> : null
  }

  return (
    <div
      ref={containerRef}
      onClick={handleClick}
      data-slot="markdown-renderer"
      className={cn(
        "typeset min-w-0",
        variant === "compact" && "typeset-compact",
        className,
      )}
    >
      <Markdown
        remarkPlugins={REMARK_PLUGINS}
        rehypePlugins={rehypePlugins}
        urlTransform={urlTransform}
        components={markdownComponents}
      >
        {content}
      </Markdown>
    </div>
  )
}
